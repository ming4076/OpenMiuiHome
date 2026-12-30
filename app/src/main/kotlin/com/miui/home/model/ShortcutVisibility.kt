package com.miui.home.model

import android.content.ComponentName
import android.os.Process
import org.json.JSONArray
import org.json.JSONObject

object ShortcutVisibility {
    const val KEY = "miui_home_hide_app_list"

    private fun key(row: JSONObject): AppKey? {
        val pkg = row.optString("packageName")
        val activity = row.optString("activityName")
        val serial = row.optString("serialNumber").toLongOrNull() ?: return null
        if (pkg.isBlank() || activity.isBlank()) return null
        return AppKey(ComponentName.createRelative(pkg, activity), serial)
    }

    fun parse(text: String): Set<String>? = runCatching {
        val list = JSONArray(text)
        buildSet {
            for (index in 0 until list.length()) {
                val entry = list.optJSONObject(index) ?: continue
                key(entry)?.let { add(it.key) }
            }
        }
    }.getOrNull()

    fun encode(hidden: Set<String>, existing: String? = null): String {
        val output = JSONArray()
        val missing = hidden.toMutableSet()
        val previous = existing?.let { runCatching { JSONArray(it) }.getOrNull() }
        if (previous != null) {
            for (index in 0 until previous.length()) {
                val row = previous.optJSONObject(index) ?: continue
                val id = key(row)
                if (id == null || missing.remove(id.key)) output.put(row)
            }
        }
        for (name in missing) {
            val component = ComponentName.unflattenFromString(name.substringBeforeLast('@')) ?: continue
            val user = name.substringAfterLast('@')
            output.put(JSONObject().apply {
                put("packageName", component.packageName)
                put("activityName", component.className)
                put("serialNumber", user)
                put("mHashCode", arrayOf(component.packageName, component.className, user).contentHashCode())
            })
        }
        return output.toString()
    }

    fun managedApps(catalog: Catalog, state: HomeState, apps: AppCatalog): List<AppEntry> {
        val hidden = state.hidden
        return catalog.entries.filter { entry ->
            entry.user == Process.myUserHandle() && (entry.key.key in hidden || apps.canManageIcon(entry))
        }.sortedBy { it.launcherOrder }
    }
}

fun HomeState.withHiddenIcons(values: Set<String>, catalog: Catalog): HomeState {
    val old = hidden
    if (old == values) return this
    // The shortcut setting is shared. Only the active launcher database
    // participates in the remove / restore operation.
    val hiding = values - old
    val removed = workspace.items.filter { item ->
        item.type == ItemType.APP && item.appKey()?.key in hiding
    }.mapTo(mutableSetOf()) { it.id }
    var layout = workspace.remove(removed, enabled(Preference.FILL))
    val restored = old - values
    if (restored.isNotEmpty() && addsNewApps()) {
        val present = layout.items.mapNotNullTo(mutableSetOf()) { it.appKey() }
        for (entry in catalog.entries) {
            if (entry.key.key in restored && present.add(entry.key)) {
                layout = layout.appendItem(entry.item())
            }
        }
    }
    return copy(workspace = layout, preferences = preferences + (Preference.HIDDEN to values.joinToString("\n")))
}

private const val GAME_SPACE_ALIAS = "com.miui.gamebooster.GameBoosterLauncherAlias"
private const val GAME_SPACE_WIDGET = "com.miui.gamebooster.appwidget.GameSpaceWidgetProvider"

/** Game Space disables its launcher alias in folder mode and returns it in both other modes. */
internal fun HomeState.syncGameSpace(catalog: Catalog): HomeState {
    if (catalog.storedGames.isEmpty()) return this
    var next = workspace
    var prefs = preferences
    for ((profile, games) in catalog.storedGames) {
        val key = "stored_games_${layoutKey}_$profile"
        val prior = entries(key)
        val visible = catalog.entries.filter { it.key.profile == profile && it.key.key !in hidden }
        val alias = visible.firstOrNull { it.key.component.className == GAME_SPACE_ALIAS }
        // Security Center may enable the alias before removeOwnWidgets arrives.
        // Let the removal transaction make its slot available first.
        if (alias != null && next.items.any {
                it.profile == profile && it.provider?.let(ComponentName::unflattenFromString)?.className == GAME_SPACE_WIDGET
            }) continue
        val removed = next.items.filter { item ->
            if (item.profile != profile || item.type != ItemType.APP) return@filter false
            val component = item.appKey()?.component ?: return@filter false
            component.packageName in games || component.className == GAME_SPACE_ALIAS && alias == null
        }.mapTo(mutableSetOf()) { it.id }
        next = next.remove(removed, enabled(Preference.FILL))
        if (addsNewApps()) {
            val present = next.items.mapNotNullTo(mutableSetOf()) { it.appKey() }
            val restored = visible.filter { it.packageName in prior && it.packageName !in games }
                .sortedBy { it.launcherOrder }
            for (entry in listOfNotNull(alias) + restored) {
                if (present.add(entry.key)) next = next.appendItem(entry.item())
            }
        }
        if (games != prior) {
            prefs = if (games.isEmpty()) prefs - key else prefs + (key to games.joinToString("\n"))
        }
    }
    return if (next === workspace && prefs === preferences) this else copy(workspace = next, preferences = prefs)
}
