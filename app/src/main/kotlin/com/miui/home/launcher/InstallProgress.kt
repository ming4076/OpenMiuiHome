package com.miui.home.launcher

import android.content.ComponentName
import android.content.Intent
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Process
import com.miui.home.HomeApplication
import com.miui.home.model.AppEntry
import com.miui.home.model.Item
import com.miui.home.model.HomeState
import com.miui.home.model.appKey
import org.json.JSONObject
import com.miui.home.model.ItemType
import com.miui.home.model.Workspace
import com.miui.home.model.packageName
import com.miui.home.model.parsedIntent
import kotlinx.coroutines.launch

data class InstallProgress(
    val status: Int,
    val percent: Int,
    val title: String?,
    val owner: String?,
) {
    companion object {
        fun next(previous: InstallProgress?, status: Int, title: String?, owner: String?): InstallProgress? {
            val value = when (status) {
                in 0..100 -> status
                -1, -2, -3 -> previous?.percent ?: 0
                -4 -> 100
                else -> return null
            }
            return InstallProgress(status, value, title?.takeIf(String::isNotBlank) ?: previous?.title,
                owner ?: previous?.owner)
        }
    }
}

const val PROGRESS_PACKAGE = "android.intent.extra.update_progress_key"
private const val OWNER = "com.miui.home.extra.server_name"
private const val STATUS = "android.intent.extra.update_progress_status"
private const val PERCENT = "com.miui.home.extra.download_percent"

private fun Item.withProgress(progress: InstallProgress, image: ByteArray?): Item {
    val prior = parsedIntent() ?: return this
    val intent = prior.putExtra(OWNER, progress.owner).putExtra(STATUS, progress.status)
        .putExtra(PERCENT, progress.percent)
    return copy(title = progress.title ?: title, intent = intent.toUri(0), icon = image ?: icon)
}

private fun HomeApplication.stockOwners(): Map<String, String> {
    val file = createDeviceProtectedStorageContext().getDatabasePath("download_install_info.txt")
    if (!file.isFile) return emptyMap()
    return runCatching {
        file.useLines { lines ->
            buildMap {
                for (line in lines) {
                    val record = runCatching { JSONObject(line) }.getOrNull() ?: continue
                    val pkg = record.optString("packageName")
                    val owner = record.optString("progressOwner")
                    if (pkg.isNotEmpty() && owner.isNotEmpty()) put(pkg, owner)
                }
            }
        }
    }.getOrDefault(emptyMap())
}

internal fun HomeApplication.restoreDownloads(state: HomeState) {
    val items = (listOf(state.workspace) + state.savedLayouts.values)
        .flatMap { it.items }.filter { it.type == ItemType.PROGRESS }
    if (items.isEmpty()) return
    val owners by lazy { stockOwners() }
    val restored = mutableMapOf<String, InstallProgress>()
    for (item in items) {
        val intent = item.parsedIntent() ?: continue
        val pkg = intent.component?.packageName ?: continue
        if (pkg in downloads.value || pkg in restored) continue
        val owner = intent.getStringExtra(OWNER) ?: owners[pkg]
        val status = intent.getIntExtra(STATUS, -1)
        val prior = InstallProgress(status, intent.getIntExtra(PERCENT, 0).coerceIn(0, 100), item.title, owner)
        restored[pkg] = InstallProgress.next(prior, status, null, null) ?: continue
    }
    downloads.value += restored
    val market = restored.filterValues { it.owner == "com.xiaomi.market" }.keys
    if (market.isNotEmpty()) {
        val query = Intent("miui.intent.action.APPLICATION_PROGRESS_QUERY").setPackage("com.xiaomi.market")
            .putExtra("android.intent.extra.is_query_all", false)
            .putExtra(PROGRESS_PACKAGE, market.toTypedArray())
            .putExtra("android.intent.extra.update_progress_check_code", android.os.SystemClock.elapsedRealtimeNanos())
        runCatching { sendBroadcast(query) }.onFailure { android.util.Log.d("HomePackages", "Store query unavailable") }
    }
}

fun HomeApplication.updateProgress(
    updates: Map<String, Int>, owner: String? = null,
    titles: Map<String, String> = emptyMap(), icons: Map<String, String> = emptyMap()
) {
    if (updates.isEmpty()) return
    // All incoming sources share the application's serial model dispatcher.
    scope.launch {
        runCatching { applyProgress(updates, owner, titles, icons) }.onFailure {
            android.util.Log.w("HomePackages", "Cannot persist installation progress", it)
        }
    }
}

private fun HomeApplication.applyProgress(
    updates: Map<String, Int>, owner: String?, titles: Map<String, String>, icons: Map<String, String>,
) {
    val current = downloads.value.toMutableMap()
    val accepted = mutableSetOf<String>()
    val removed = mutableSetOf<String>()
    for ((pkg, status) in updates) {
        if (pkg.isBlank() || pkg == packageName) continue
        val old = current[pkg]
        if (old?.owner != null && owner != null && old.owner != owner && status != -100) continue
        if (status == -5 || status == -100) {
            current.remove(pkg)
            removed += pkg
        } else {
            val next = InstallProgress.next(old, status, titles[pkg], owner) ?: continue
            current[pkg] = next
            accepted += pkg
        }
    }
    if (accepted.isEmpty() && removed.isEmpty()) return
    val profile = apps.serial(Process.myUserHandle())
    val images = icons.filterKeys { it in accepted }.mapValues { progressIcon(Uri.parse(it.value)) }
    val installed = catalog.value.entries
    change { state ->
        val updatedState = state.updateLayouts { _, space ->
            val placeholders = space.items.filter { it.type == ItemType.PROGRESS && it.profile == profile }
            if (placeholders.isEmpty()) return@updateLayouts space
            val changes = mutableMapOf<Long, Item>()
            for (item in placeholders) {
                val pkg = item.packageName() ?: continue
                if (pkg in accepted) changes[item.id] = item.withProgress(current.getValue(pkg), images[pkg])
            }
            val updated = if (changes.isEmpty()) space else space.copy(items = space.items.map { changes[it.id] ?: it })
            if (removed.isEmpty()) return@updateLayouts updated
            val resolved = updated.resolveInstallations(installed.filter { it.packageName in removed })
            val obsolete = resolved.items.filter {
                it.type == ItemType.PROGRESS && it.profile == profile && it.packageName() in removed
            }.mapTo(mutableSetOf()) { it.id }
            resolved.remove(obsolete, false)
        }
        if (state.locked || !state.addsNewApps()) return@change updatedState
        var workspace = updatedState.workspace
        for (pkg in accepted) {
            if (pkg !in titles && pkg !in icons) continue
            if (installed.any { it.packageName == pkg && it.key.profile == profile }) continue
            if (workspace.items.any { it.type == ItemType.PROGRESS && it.profile == profile && it.packageName() == pkg }) continue
            val progress = current.getValue(pkg)
            if (progress.status == -4) continue
            val target = Intent().setComponent(ComponentName(pkg, "invalidClassName"))
            val entry = Item(0, progress.title ?: pkg, target.toUri(0), ItemType.PROGRESS, profile = profile)
                .withProgress(progress, images[pkg])
            workspace = workspace.add(entry, workspace.screens.last())
        }
        updatedState.copy(workspace = workspace)
    }
    downloads.value = current
}

private fun HomeApplication.progressIcon(uri: Uri): ByteArray? {
    if (uri.scheme != "content") return null
    return runCatching {
        val source = ImageDecoder.createSource(contentResolver, uri)
        ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            val size = maxOf(info.size.width, info.size.height)
            if (size > 256) decoder.setTargetSampleSize((size + 255) / 256)
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }.compressed()
    }.getOrNull()
}

fun Workspace.resolveInstallations(entries: List<AppEntry>): Workspace {
    if (items.none { it.type == ItemType.PROGRESS }) return this
    val seen = items.filter { it.type == ItemType.APP }.mapNotNullTo(mutableSetOf()) { it.appKey() }
    val duplicates = mutableSetOf<Long>()
    val replacements = items.map { item ->
        if (item.type != ItemType.PROGRESS) return@map item
        val pkg = item.packageName()
        val entry = entries.firstOrNull { it.packageName == pkg && it.key.profile == item.profile } ?: return@map item
        if (!seen.add(entry.key)) duplicates += item.id
        entry.item(item.id).copy(flags = 4, cell = item.cell)
    }
    return copy(items = replacements).remove(duplicates, false)
}

fun HomeApplication.installAction(item: Item, remove: Boolean) {
    val request = item.parsedIntent() ?: return
    val pkg = item.packageName() ?: return
    val owner = downloads.value[pkg]?.owner ?: request.getStringExtra(OWNER)
    if (owner == "com.xiaomi.market" || owner == "com.android.vending") {
        val action = if (remove) "on_delete" else "on_click"
        sendBroadcast(Intent("$packageName.action.$action").setPackage(owner).putExtra(PROGRESS_PACKAGE, pkg))
    }
    if (remove) updateProgress(mapOf(pkg to -100))
}
