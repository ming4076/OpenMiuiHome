package com.miui.home.launcher.backup

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Base64
import android.util.Xml
import com.miui.home.HomeApplication
import com.miui.home.model.DrawerCategories
import com.miui.home.model.Grid
import com.miui.home.model.HomeDatabase
import com.miui.home.model.HomeState
import com.miui.home.model.Item
import com.miui.home.model.ItemType
import com.miui.home.model.Preference
import com.miui.home.model.Workspace
import com.miui.home.model.parsedIntent
import com.miui.home.model.packageName
import java.io.File
import java.util.zip.ZipFile
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser

/** Shared workspace format for BackupAgent and the MIUI home restore service. */
internal class HomeArchive(private val context: Context) : AutoCloseable {
    // Android may create a plain Application in restricted backup mode.
    private val app = context.applicationContext as? HomeApplication
    private val storage = context.createDeviceProtectedStorageContext()
    private val database = app?.database ?: HomeDatabase(storage)
    private val categories = app?.categories ?: DrawerCategories(storage)
    private val themeDirectory = File(storage.filesDir, "open_maml")

    fun write(directory: File, cloud: Boolean) {
        check(directory.isDirectory || directory.mkdirs())
        val state = app?.load()?.primaryLayout() ?: database.load() ?: return
        val layouts = state.savedLayouts + (state.mode to state.workspace)
        if (cloud) {
            layouts.forEach { (mode, layout) ->
                if (mode !in Preference.choices.getValue(Preference.MODE)) return@forEach
                val suffix = if (mode == "desktop") "" else ".$mode"
                val file = File(directory, "launcher${layout.grid}.db$suffix")
                val preferences = state.preferences + (Preference.MODE to mode)
                database.exportSnapshot(file, HomeState(layout, preferences))
            }
            writePreferences(state, File(directory, PREFERENCES))
        } else {
            database.exportSnapshot(File(directory, SNAPSHOT), state)
        }
        categories.backup(File(directory, CATEGORIES))
        for (layout in layouts.values) {
            for (item in layout.items) {
                if (item.type != ItemType.MAML) continue
                val path = item.parsedIntent()?.getStringExtra("mamlUri")?.let(Uri::parse)?.path ?: continue
                val file = File(path).canonicalFile
                if (!file.isFile || file.length() !in 1..MAX_FILE_BYTES) continue
                val privateRoot = File(storage.filesDir, "maml/res").canonicalPath + "/"
                if (file.parentFile != themeDirectory.canonicalFile && !file.path.startsWith(privateRoot)) continue
                val key = themeKey(item)
                val metadata = JSONObject().put("name", key.first).put("ver", key.second.toString())
                val name = Base64.encodeToString(metadata.toString().toByteArray(), BASE64_FLAGS) + THEME_SUFFIX
                val output = File(directory, name)
                if (!output.exists()) file.copyTo(output)
            }
        }
    }

    private fun writePreferences(state: HomeState, file: File) {
        file.outputStream().buffered().use { output ->
            val xml = Xml.newSerializer()
            xml.setOutput(output, "utf-8")
            xml.startDocument("utf-8", true)
            xml.startTag(null, "map")
            fun entry(type: String, name: String, value: String) {
                xml.startTag(null, type)
                xml.attribute(null, "name", name)
                if (type == "string") xml.text(value) else xml.attribute(null, "value", value)
                xml.endTag(null, type)
            }
            entry("string", "desktop_cell_count_in_db", state.workspace.grid.toString())
            entry("long", HomeDatabase.DEFAULT_SCREEN, state.workspace.defaultScreen.toString())
            entry("boolean", "is_all_apps_drawer_mode_enable", state.drawer.toString())
            entry("boolean", "lock_screen_mode_sp_mirror", state.get(Preference.DOUBLE_TAP))
            entry("string", "home_screen_search_bar_sp_mirror", state.get(Preference.SEARCH))
            entry("string", Preference.MODE, state.mode)
            entry("float", "icon_size_scale", state.iconScale.toString())
            entry("float", Preference.SCALE, state.iconScale.toString())
            xml.endTag(null, "map")
            xml.endDocument()
        }
    }

    private fun preferences(file: File): Map<String, String> = buildMap {
        if (!file.isFile || file.length() > 4L * 1024 * 1024) return@buildMap
        val data = file.readText()
        require("<!DOCTYPE" !in data)
        val xml = Xml.newPullParser().apply { setInput(data.reader()) }
        while (xml.next() != XmlPullParser.END_DOCUMENT) {
            if (xml.eventType != XmlPullParser.START_TAG || xml.depth != 2) continue
            val name = xml.getAttributeValue(null, "name") ?: continue
            val value = if (xml.name == "string") xml.nextText() else xml.getAttributeValue(null, "value")
            if (value != null) put(name, value)
        }
    }

    fun accept(directory: File, uri: Uri, single: Boolean, icon: Boolean = false) {
        if (uri.scheme != "content") return
        val name = uri.lastPathSegment?.substringAfterLast('/') ?: return
        val fileName = when {
            icon -> if (ICON.matches(name)) name else return
            supported(name) -> name
            single && name != CATEGORIES && name != PREFERENCES -> SNAPSHOT
            else -> return
        }
        val file = File(directory, fileName)
        require(!file.exists())
        requireNotNull(context.contentResolver.openInputStream(uri)).use { input ->
            file.outputStream().buffered().use { output ->
                val buffer = ByteArray(32768)
                var total = 0L
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    total += read
                    require(total <= if (icon) 1024 * 1024L else MAX_FILE_BYTES)
                    output.write(buffer, 0, read)
                }
            }
        }
    }

    private fun readState(directory: File): HomeState? {
        val snapshot = File(directory, SNAPSHOT)
        if (snapshot.isFile) return database.readBackup(snapshot)
        val prefs = preferences(File(directory, PREFERENCES))
        val requested = prefs[Preference.MODE] ?: if (prefs["is_all_apps_drawer_mode_enable"] == "true") "drawer" else "desktop"
        val layouts = linkedMapOf<String, HomeState>()
        val preferred = prefs["desktop_cell_count_in_db"]?.let(Grid::parse)
        for (file in directory.listFiles().orEmpty().sortedBy { it.name }) {
            val match = DATABASE.matchEntire(file.name) ?: continue
            val mode = match.groupValues[2].ifEmpty { "desktop" }
            val dimensions = Grid.parse(match.groupValues[1])
            if (mode in layouts && dimensions != preferred) continue
            val defaultScreen = prefs[HomeDatabase.DEFAULT_SCREEN]?.toLongOrNull()
            val restored = database.readBackup(file, dimensions, defaultScreen)
            if (restored.savedLayouts.isNotEmpty()) return restored
            layouts[mode] = restored
        }
        val mode = requested.takeIf { it in layouts } ?: layouts.keys.firstOrNull() ?: return null
        val primary = layouts.getValue(mode)
        val extras = primary.preferences.toMutableMap()
        extras[Preference.MODE] = mode
        prefs["lock_screen_mode_sp_mirror"]?.toBooleanStrictOrNull()?.let { extras.putIfAbsent(Preference.DOUBLE_TAP, it.toString()) }
        prefs["home_screen_search_bar_sp_mirror"]?.takeIf { it in Preference.choices.getValue(Preference.SEARCH) }
            ?.let { extras.putIfAbsent(Preference.SEARCH, it) }
        (prefs["icon_size_scale"] ?: prefs[Preference.SCALE])?.toFloatOrNull()?.takeIf { it in .52f..primary.maximumScale }
            ?.let { extras.putIfAbsent(Preference.SCALE, it.toString()) }
        return HomeState(primary.workspace, extras, (layouts - mode).mapValues { it.value.workspace })
    }

    fun restore(directory: File): Boolean {
        val incoming = readState(directory) ?: return false
        val sources = mutableMapOf<Pair<String, Int>, File>()
        for (file in directory.listFiles().orEmpty()) {
            if (!file.name.endsWith(THEME_SUFFIX)) continue
            val header = Base64.decode(file.name.removeSuffix(THEME_SUFFIX), BASE64_FLAGS)
            val metadata = JSONObject(header.decodeToString())
            sources[metadata.getString("name") to metadata.getInt("ver")] = file
        }
        val imported = mutableMapOf<File, File>()
        try {
            val restored = incoming.updateLayouts { _, layout -> restoreThemes(layout, sources, imported) }
            val categoryFile = File(directory, CATEGORIES)
            fun applyWorkspace() {
                if (app != null) app.change { restored } else database.save(database.load(), restored)
            }
            if (categoryFile.isFile) categories.restore(categoryFile, ::applyWorkspace) else applyWorkspace()
            val packages = (restored.savedLayouts.values + restored.workspace).flatMap { it.items }
                .mapNotNull { it.packageName() }.toSet()
            for (file in directory.listFiles().orEmpty()) {
                if (!ICON.matches(file.name) || file.nameWithoutExtension !in packages) continue
                val icons = File(storage.cacheDir, "restore_icons")
                runCatching {
                    icons.mkdirs()
                    file.copyTo(File(icons, file.name), overwrite = true)
                }.onFailure { android.util.Log.d("HomeArchive", "Optional icon unavailable") }
            }
            app?.openPage?.value = restored.workspace.defaultScreen
            return true
        } finally {
            val active = app?.load() ?: database.load() ?: incoming
            val used = (active.savedLayouts.values + active.workspace).flatMap { it.items }
                .filter { it.type == ItemType.MAML }
                .mapNotNull { it.parsedIntent()?.getStringExtra("mamlUri") }.toSet()
            imported.values.filterNot { Uri.fromFile(it).toString() in used }.forEach { it.delete() }
        }
    }

    private fun restoreThemes(
        layout: Workspace, sources: Map<Pair<String, Int>, File>, imported: MutableMap<File, File>
    ): Workspace {
        if (sources.isEmpty()) return layout
        return layout.copy(items = layout.items.map { item ->
            if (item.type != ItemType.MAML) return@map item
            val source = sources[themeKey(item)] ?: return@map item
            val file = imported.getOrPut(source) {
                require(source.length() in 1..MAX_FILE_BYTES)
                ZipFile(source).use { zip -> require(zip.entries().asSequence().any { it.name.startsWith("widget_") }) }
                check(themeDirectory.isDirectory || themeDirectory.mkdirs())
                val destination = File.createTempFile("widget-", ".mtz", themeDirectory)
                try {
                    source.copyTo(destination, overwrite = true)
                } catch (failure: Exception) {
                    destination.delete()
                    throw failure
                }
            }
            val intent = (item.parsedIntent() ?: Intent()).putExtra("mamlUri", Uri.fromFile(file).toString())
            item.copy(intent = intent.toUri(0))
        })
    }

    private fun themeKey(item: Item): Pair<String, Int> {
        val product = item.attributes["product_id"]?.takeIf { it.isNotBlank() } ?: "widget-${item.widgetId}"
        return product to (item.parsedIntent()?.getIntExtra("mamlVer", 0) ?: 0)
    }

    override fun close() {
        if (app == null) {
            categories.close()
            database.close()
        }
    }

    companion object {
        const val MAX_FILE_BYTES = 64L * 1024 * 1024
        const val SNAPSHOT = "workspace-backup.db"
        private const val CATEGORIES = "app_category_new.db"
        private const val PREFERENCES = "launcher_sharedpreference.xml"
        private const val THEME_SUFFIX = ".maml.zip"
        private const val BASE64_FLAGS = Base64.NO_WRAP or Base64.NO_PADDING or Base64.URL_SAFE
        private val DATABASE = Regex("""launcher(\d{1,2}x\d{1,2})?\.db(?:\.(desktop|drawer|elderlyMan))?""")
        private val ICON = Regex("""[A-Za-z0-9_]+(?:[.][A-Za-z0-9_]+)+[.]png""")
        private val THEME = Regex("""[A-Za-z0-9_-]+\.maml\.zip""")

        fun supported(name: String) = name in setOf(SNAPSHOT, CATEGORIES, PREFERENCES) ||
            DATABASE.matches(name) || THEME.matches(name)
    }
}
