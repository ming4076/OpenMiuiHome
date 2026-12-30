package com.miui.home.launcher

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.sqlite.SQLiteDatabase
import android.util.Log
import android.view.View
import com.miui.home.HomeApplication
import com.miui.home.R
import com.miui.home.home
import com.miui.home.model.HomeState
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val FILL_CURRENT = "AUTO_FILL_CURRENT"
private const val FILL_ALL = "AUTO_FILL_ALL"
private const val CATEGORIZE = "AUTO_FOLDER_ALL"
private const val RESET = "RESET_HOME"
private const val CLEAR = "CLEAR_BACKUP"
private const val WINDOW_HOURS = 2
private const val WINDOW_MILLIS = WINDOW_HOURS * 3_600_000L
private const val CHANNEL = "HOME_REORGANIZE_CHANNEL"
private const val NOTIFICATION = 2000

class IconReorganizeMonitor : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.home
        val action = intent.action?.removePrefix("${app.packageName}.action.") ?: return
        if (action !in setOf(FILL_CURRENT, FILL_ALL, CATEGORIZE, RESET, CLEAR)) return
        val page = app.activeScreen.value
        val pending = goAsync()
        app.scope.launch {
            try {
                app.organizer.handle(action, page)
            } catch (error: Exception) {
                Log.w("HomeReorganize", "Cannot complete $action", error)
                if (action != CLEAR) app.toast(if (action == RESET) R.string.reset_fail else R.string.backup_fail)
            } finally {
                pending.finish()
            }
        }
    }
}

internal class DesktopOrganizer(private val app: HomeApplication) {
    val preparing = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private val mutex = Mutex()
    private val file = File(app.createDeviceProtectedStorageContext().filesDir, "reorganize.db")
    private val alarms = app.getSystemService(AlarmManager::class.java)
    private val notifications = app.getSystemService(NotificationManager::class.java)

    private fun intent(action: String): PendingIntent {
        val intent = Intent(app, IconReorganizeMonitor::class.java).setAction("${app.packageName}.action.$action")
        return PendingIntent.getBroadcast(app, 0, intent, PendingIntent.FLAG_IMMUTABLE)
    }

    private fun valid() = file.isFile && (System.currentTimeMillis() - file.lastModified()) in 0 until WINDOW_MILLIS

    private fun scheduleClear() {
        val whenMillis = file.lastModified() + WINDOW_MILLIS
        val pending = intent(CLEAR)
        if (alarms.canScheduleExactAlarms()) alarms.setExact(AlarmManager.RTC_WAKEUP, whenMillis, pending)
        else alarms.set(AlarmManager.RTC_WAKEUP, whenMillis, pending)
    }

    suspend fun resumeBackup() = mutex.withLock {
        if (file.exists()) {
            val snapshot = runCatching { app.database.readBackup(file) }.getOrElse {
                Log.w("HomeReorganize", "Cannot read the organizer snapshot", it)
                clear()
                return@withLock
            }
            app.retainOrganizerWidgets(snapshot)
            if (valid()) scheduleClear() else clear()
        }
    }

    private fun clear() {
        SQLiteDatabase.deleteDatabase(file)
        app.retainOrganizerWidgets(null)
        alarms.cancel(intent(CLEAR))
        notifications.cancel(NOTIFICATION)
    }

    private fun saveSnapshot(state: HomeState): Boolean {
        if (valid()) {
            val saved = app.database.readBackup(file)
            val target = if (state.layoutOverride != null) saved.savedLayouts[state.layoutOverride] else saved.workspace
            if (state.mode == saved.mode && target != null && state.workspace.grid == target.grid) {
                app.retainOrganizerWidgets(saved)
                return false
            }
        }
        val staged = File(file.parentFile, "reorganize.tmp")
        SQLiteDatabase.deleteDatabase(staged)
        try {
            app.database.backup(staged)
            check(staged.renameTo(file))
            app.retainOrganizerWidgets(state)
        } finally {
            SQLiteDatabase.deleteDatabase(staged)
        }
        scheduleClear()
        return true
    }

    private fun restore() {
        if (!valid()) {
            clear()
            app.toast(R.string.reset_fail)
            return
        }
        val saved = app.database.readBackup(file)
        val restored = app.change { state ->
            // Only the active layout and its card selections belong to this snapshot.
            state.restoreOrganization(saved)
        }
        app.openPage.value = restored.workspace.defaultScreen
        clear()
    }

    suspend fun handle(action: String, page: Long) = mutex.withLock {
        if (action == CLEAR) {
            clear()
            return@withLock
        }
        val initial = app.load()
        if (action != RESET && initial.locked) {
            app.toast(R.string.locked)
            return@withLock
        }
        preparing.emit(Unit)
        if (action == RESET) {
            restore()
            return@withLock
        }
        val categories = if (action == CATEGORIZE) app.folderNames(initial.workspace) else null
        val rtl = app.resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL
        var first = false
        var applied = false
        val updated = app.change { state ->
            if (state.locked || state.mode != initial.mode || state.workspace != initial.workspace) return@change state
            val old = state.workspace
            val workspace = if (action == FILL_CURRENT) {
                old.alignScreen(page.takeIf { it in old.screens } ?: old.defaultScreen, rtl)
            } else old.organizeAll(categories, rtl)
            first = saveSnapshot(state)
            applied = true
            state.copy(workspace = workspace)
        }
        if (!applied) return@withLock
        if (action != FILL_CURRENT) app.openPage.value = updated.workspace.defaultScreen
        runCatching { notifyUndo(first) }
            .onFailure { Log.w("HomeReorganize", "Unable to display undo action", it) }
    }

    private fun notifyUndo(first: Boolean) {
        if (app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val title = app.getString(R.string.icon_reorganize_channel)
        notifications.createNotificationChannel(NotificationChannel(CHANNEL, title, NotificationManager.IMPORTANCE_HIGH))
        val home = PendingIntent.getActivity(app, 0, Intent(app, Launcher::class.java), PendingIntent.FLAG_IMMUTABLE)
        val saved = file.lastModified()
        val time = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(saved))
        val message = if (first) app.getString(R.string.reset_description_first_time, WINDOW_HOURS, time)
            else app.getString(R.string.reset_description_others, time)
        val notification = Notification.Builder(app, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle(app.getString(R.string.notification_reset_title))
            .setContentText(message)
            .setContentIntent(home)
            .setAutoCancel(true)
            .setTimeoutAfter((saved + WINDOW_MILLIS - System.currentTimeMillis()).coerceAtLeast(1L))
            .setExtras(android.os.Bundle().apply { putBoolean("miui.showAction", true) })
            .addAction(Notification.Action.Builder(null, app.getString(R.string.reset_title), intent(RESET)).build())
            .build()
        notifications.notify(NOTIFICATION, notification)
    }
}

class MiShowReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != "com.xiaomi.mihomemanager.clearMiuiHome") return
        val manager = context.packageManager
        if (sentFromUid != android.os.Process.SYSTEM_UID &&
            manager.getPackagesForUid(sentFromUid)?.contains("com.xiaomi.mihomemanager") != true) return
        if (manager.checkSignatures(sentFromUid, android.os.Process.SYSTEM_UID) != PackageManager.SIGNATURE_MATCH) return
        val app = context.home
        val pending = goAsync()
        app.scope.launch {
            try {
                val catalog = app.apps.scan()
                val layout = app.database.defaultLayout(catalog)
                if (layout.items.none { it.type == com.miui.home.model.ItemType.APP }) return@launch
                app.change { HomeState(layout) }
                app.openPage.value = layout.defaultScreen
                app.initialize()
            } catch (error: Exception) {
                Log.w("HomeMiShow", "Cannot restore the display layout", error)
            } finally {
                pending.finish()
            }
        }
    }
}
