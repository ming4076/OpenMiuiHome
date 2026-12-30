package com.miui.home.launcher.bigicon

import android.os.Bundle
import com.miui.home.model.Item
import com.miui.home.model.ItemType
import com.miui.home.model.ThemeIcons
import com.miui.home.model.Workspace
import org.json.JSONArray
import org.json.JSONObject
import com.miui.home.model.appKey
import com.miui.home.provider.HomeProvider

class IconSizeProvider : HomeProvider() {
    private fun matches(name: String, item: Item): Boolean {
        if (item.type != ItemType.APP) return false
        val key = item.appKey() ?: return false
        val component = key.component
        return name == key.packageName || name == component.flattenToShortString() || name == component.flattenToString() ||
            name == "${key.packageName}-${component.className}"
    }

    private fun resources(layout: Workspace?): JSONArray {
        val result = JSONArray()
        for (item in layout?.items.orEmpty()) {
            if (!item.isLargeIcon) continue
            val component = item.appKey()?.component ?: continue
            result.put(JSONObject().apply {
                put("packageName", component.packageName)
                put("activityName", component.className)
                put("iconSize", "${item.spanX}x${item.spanY}")
                put("productId", item.attributes["product_id"].orEmpty())
            })
        }
        return result
    }

    private fun convert(packages: List<String>, extras: Bundle): Boolean {
        val restore = extras.getBoolean("isDefault")
        val size = if (restore) "1x1" else extras.getString("iconSize") ?: return false
        if (size !in setOf("1x1", "1x2", "2x1", "2x2")) return false
        val product = extras.getString("productId")
        val before = app.load()
        if (before.simple || before.locked || before.iosHome || packages.isEmpty()) return false
        val eligible = packages.flatMap { name ->
            val items = before.workspace.items.filter { matches(name, it) }
            if (items.all { it.onDesktop }) items else emptyList()
        }.distinctBy { it.id }
        if (eligible.isEmpty()) return false
        if (restore && eligible.none { it.isLargeIcon }) return true

        val targets = if (restore) eligible.filter { it.isLargeIcon } else {
            val catalog = app.catalog.value
            eligible.groupBy { it.appKey()?.component }.values.flatMap { items ->
                val entry = catalog.resolve(items.first()) ?: return@flatMap emptyList()
                val artwork = runCatching { ThemeIcons.largeIcon(app, entry, before.mode, size) }.getOrNull()
                if (artwork != null) items else emptyList()
            }
        }
        if (targets.isEmpty()) return false
        val ids = targets.mapTo(linkedSetOf()) { it.id }
        val rtl = app.resources.configuration.layoutDirection == android.view.View.LAYOUT_DIRECTION_RTL
        val updated = app.change { state ->
            if (state.mode != before.mode || state.locked || state.workspace != before.workspace) return@change state
            state.copy(workspace = state.workspace.convertIconSize(ids, size, restore, product, rtl))
        }
        if (updated.mode != before.mode || updated.locked) return false
        val placed = updated.workspace.items.filter { it.id in ids }
        if (placed.size != ids.size || placed.any {
                it.isLargeIcon == restore || "${it.spanX}x${it.spanY}" != size
            }) return false
        ThemeIcons.refreshLargeIcons()
        app.openPage.value = placed.first().cell.screen
        return true
    }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        val result = Bundle()
        val state = app.load()
        val packages = extras?.getStringArrayList("relativePackageList").orEmpty()
        when (method) {
            "supportLargeIcon" -> {
                result.putBoolean("supportLargeIcon", true)
                result.putString("launcherMode", state.mode)
            }
            "getIconLocation" -> {
                if (!trustedCaller()) return null
                val primary = state.primaryLayout()
                val locations = hashMapOf<String, Int>()
                packages.forEach { name ->
                    val items = primary.workspace.items.filter { matches(name, it) }
                    locations[name] = when {
                        state.simple -> 2
                        items.isEmpty() -> 4
                        else -> items.fold(0) { mask, item ->
                            mask or when {
                                item.onDesktop -> 1
                                item.inDock -> 16
                                item.cell.container > 0 -> 8
                                else -> 0
                            }
                        }
                    }
                }
                result.putSerializable("allIconLocation", locations)
            }
            "convertIconSize" -> {
                if (!trustedCaller()) return null
                val converted = extras != null && runCatching { convert(packages, extras) }.getOrDefault(false)
                result.putBoolean("conversionSucceeded", converted)
            }
            "getResourceInUse" -> {
                if (!trustedCaller()) return null
                val layouts = state.savedLayouts + (state.layoutKey to state.workspace)
                val data = JSONObject().apply {
                    put("mode", state.mode)
                    put("desktop", resources(layouts["desktop"]))
                    put("drawer", resources(layouts["drawer"]))
                }
                result.putString("result", data.toString())
            }
            else -> return null
        }
        return result
    }
}
