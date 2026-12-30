package com.miui.home.model.core

import android.content.ContentProvider
import android.content.ContentProviderOperation
import android.content.ContentProviderResult
import android.content.ComponentName
import android.content.Intent
import android.content.ContentUris
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.Process
import android.os.ResultReceiver
import kotlinx.coroutines.launch
import com.miui.home.home
import com.miui.home.model.ItemType
import com.miui.home.model.Preference
import com.miui.home.model.packageName
import com.miui.home.model.appKey
import kotlin.math.abs

class LauncherProvider : ContentProvider() {
    private val app get() = requireContext().home
    private val batch = ThreadLocal<SQLiteDatabase>()

    override fun onCreate() = true

    private class Target(uri: Uri, selection: String? = null, args: Array<out String>? = null) {
        val table = requireNotNull(uri.pathSegments.firstOrNull())
        val single = uri.pathSegments.size == 2
        val where: String?
        val arguments: Array<out String>?

        init {
            require(table in setOf("favorites", "screens", "packages") && uri.pathSegments.size in 1..2)
            if (single) {
                require(selection.isNullOrBlank())
                where = "_id=?"
                arguments = arrayOf(ContentUris.parseId(uri).toString())
            } else {
                where = selection
                arguments = args
            }
        }
    }

    private fun <T> write(action: (SQLiteDatabase) -> T): T {
        val db = batch.get()
        return if (db != null) action(db) else app.updateTables(action)
    }

    override fun getType(uri: Uri): String {
        val target = Target(uri)
        return "vnd.android.cursor.${if (target.single) "item" else "dir"}/${target.table}"
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?,
        selectionArgs: Array<out String>?, sortOrder: String?): Cursor {
        val target = Target(uri, selection, selectionArgs)
        val current = app.load()
        if (target.table == "packages") {
            val rows = MatrixCursor(arrayOf("packageName", "profileId"))
            current.primaryLayout().workspace.items.mapNotNull { item -> item.packageName()?.let { it to item.profile } }
                .distinct().forEach { rows.addRow(arrayOf<Any>(it.first, it.second)) }
            return rows
        }
        return app.database.readableDatabase.query(target.table, projection, target.where, target.arguments,
            null, null, sortOrder).apply { setNotificationUri(requireContext().contentResolver, uri) }
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri {
        val target = Target(uri)
        require(!target.single && target.table != "packages")
        val id = write { it.insertOrThrow(target.table, null, requireNotNull(values)) }
        return ContentUris.withAppendedId(uri, id)
    }

    override fun bulkInsert(uri: Uri, values: Array<out ContentValues>): Int {
        val target = Target(uri)
        require(!target.single && target.table != "packages")
        return write { db ->
            values.forEach { db.insertOrThrow(target.table, null, it) }
            values.size
        }
    }

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int {
        val target = Target(uri, selection, selectionArgs)
        require(target.table != "packages")
        return write { it.delete(target.table, target.where, target.arguments) }
    }

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int {
        val target = Target(uri, selection, selectionArgs)
        val changes = requireNotNull(values)
        if (target.table == "packages") {
            val pkg = changes.getAsString("packageName") ?: changes.getAsString("name") ?: return 0
            val profile = changes.getAsLong("profileId") ?: 0L
            if (changes.getAsBoolean("delete") != true) return 0
            var count = 0
            write { db ->
                val state = app.database.providerState(db)
                val ids = state.workspace.items.filter { it.profile == profile && it.packageName() == pkg }
                    .mapTo(mutableSetOf()) { it.id }
                count = ids.size
                if (ids.isNotEmpty()) {
                    val updated = state.workspace.remove(ids, state.enabled(Preference.FILL))
                    app.database.save(state, state.copy(workspace = updated))
                }
            }
            return count
        }
        return write { it.update(target.table, changes, target.where, target.arguments) }
    }

    override fun applyBatch(operations: ArrayList<ContentProviderOperation>): Array<ContentProviderResult> {
        return app.updateTables { db ->
            batch.set(db)
            try {
                super.applyBatch(operations)
            } finally {
                batch.remove()
            }
        }
    }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        if (method == "getShouldShowUserpresent") return Bundle().apply {
            putBoolean("result_boolean", app.userPresent?.get()?.shouldShow == true)
        }
        if (method != "removeOwnWidgets" && Binder.getCallingUid() != Process.myUid() &&
            app.checkCallingPermission("com.android.launcher.permission.READ_SETTINGS") != PackageManager.PERMISSION_GRANTED
        ) return null
        val state = app.load()
        val grid = state.workspace.grid
        val result = Bundle()
        when (method) {
            "getHomePreview", "getLockScreenPreview" -> {
                val identity = Binder.clearCallingIdentity()
                try {
                    val preview = DesktopPreview(app).bytes(state, extras, method == "getLockScreenPreview")
                    result.putByteArray("result_bitmap", preview)
                } finally {
                    Binder.restoreCallingIdentity(identity)
                }
            }
            "setLockWallpaperAuthority" -> {
                requireWrite()
                val written = Settings.System.putString(app.contentResolver, "lock_wallpaper_provider_authority", arg)
                result.putBoolean("result_boolean", written)
            }
            "setLockWallpaperUpdateMinute" -> {
                requireWrite()
                val minutes = arg?.toIntOrNull() ?: return null
                stockPreferences().edit().putInt("pref_key_lock_wallpaper_update_minute", minutes).apply()
                result.putBoolean("result_boolean", true)
            }
            "getLockScreenPath" -> result.putString("result_string", stockPreferences().getString("pref_key_lock_wallpaper_path", ""))
            "getLockWallpaperInfo" -> result.putString("result_json", stockPreferences().getString("currentWallpaperInfo", null))
            "get_header_image", "delete_header_image" -> {
                val file = File(app.filesDir, "images/assistant/croped_header_background.png")
                if (method == "delete_header_image") {
                    requireWrite()
                    file.delete()
                } else if (file.isFile) {
                    val uri = FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", file)
                    app.grantUriPermission("com.miui.personalassistant", uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    result.putParcelable("pa_header_image", uri)
                }
            }
            "dumpDefaultWorkspace" -> {
                result.putInt("screenCount", state.workspace.screens.size)
                result.putLong("defaultScreen", state.workspace.defaultScreen)
                result.putInt("itemCount", state.workspace.items.size)
            }
            "getRowColumnNums" -> {
                result.putInt("ROW_NUMS", grid.rows)
                result.putInt("COLUMN_NUMS", grid.columns)
                if (app.resources.configuration.smallestScreenWidthDp >= 600) {
                    result.putInt("FOLD_INNER_ROW_NUMS", grid.rows)
                    result.putInt("FOLD_INNER_COLUMN_NUMS", grid.columns * 2)
                }
            }
            "getIconScaleInfo" -> {
                val width = app.resources.displayMetrics.widthPixels
                result.putFloat("iconMaxScale", state.maximumScale)
                result.putFloat("iconMinScale", .52f)
                result.putFloat("iconDefaultScale", state.defaultScale)
                result.putFloat("iconCurrentScale", state.iconScale)
                result.putInt("cellWidth", (width - (width * .06f).toInt()) / grid.columns)
            }
            "setIconScale" -> {
                requireWrite()
                val scale = extras?.getFloat("iconNewScale", Float.NaN) ?: Float.NaN
                val upper = state.maximumScale
                val valid = scale in .52f..upper && abs(scale - state.iconScale) > .01f
                if (valid) app.change { it.setting(Preference.SCALE, scale.toString()) ?: it }
                result.putBoolean("isIconNewScaleApplied", valid)
            }
            "getRecentsLayoutStyleNums" -> result.putInt("recentsLayoutStyleNums", 3)
            "isInRecommendFolder", "isInSysToolFolder" -> {
                val titles = state.workspace.items.filter { it.isFolder }.associate { it.id to it.title }
                val name = if (method == "isInSysToolFolder") "default_folder_title_tools" else "recommend"
                val requested = extras?.getString("componentName")?.let(ComponentName::unflattenFromString)
                val found = state.workspace.items.any { entry ->
                    val matches = if (requested != null) entry.appKey()?.component == requested
                        else arg != null && entry.packageName() == arg
                    matches && titles[entry.cell.container]?.contains(name) == true
                }
                result.putBoolean("result_boolean", found)
            }
            "getUsedClockGadgetTypeList" -> {
                val clocks = state.workspace.items.mapNotNull { it.gadget?.clockSize }.distinct()
                result.putStringArrayList("result_string_arraylist", ArrayList(clocks))
            }
            "removeOwnWidgets" -> {
                result.putBoolean("result_boolean", false)
                val component = extras?.getString("providerComponent")?.let(ComponentName::unflattenFromString)
                    ?: return result
                if (callingPackage != component.packageName) return result
                val user = Binder.getCallingUserHandle()
                val receiver = runCatching { extras.getParcelable("resultReceiver", ResultReceiver::class.java) }.getOrNull()
                app.scope.launch {
                    val removed = runCatching { app.removeWidgets(component, app.apps.serial(user)) }
                    val code = if (removed.isSuccess) 0 else -1
                    receiver?.send(code, Bundle().apply {
                        putInt("resultCode", code)
                        putInt("removedCount", removed.getOrDefault(0))
                    })
                }
                result.putBoolean("result_boolean", true)
            }
            "android.provider.Settings.System.putString" -> {
                requireWrite()
                val values = extras ?: return null
                val allowed = setOf(Preference.SEARCH, "key_home_screen_search_bar_source",
                    "key_home_screen_search_bar_long_press_action", "key_home_screen_search_bar_show_xiaoai_icon")
                for (key in values.keySet().intersect(allowed)) {
                    val value = values.getString(key) ?: continue
                    Settings.System.putString(app.contentResolver, key, value)
                    if (key == Preference.SEARCH) app.change { it.setting(key, value) ?: it }
                }
            }
            else -> return null
        }
        return result
    }

    private fun stockPreferences() = app.createDeviceProtectedStorageContext()
        .getSharedPreferences("launcher_sharedpreference", android.content.Context.MODE_PRIVATE)

    private fun requireWrite() {
        if (Binder.getCallingUid() == Process.myUid()) return
        requireContext().enforceCallingPermission("com.android.launcher.permission.WRITE_SETTINGS", "Launcher settings")
    }
}
