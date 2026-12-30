package com.miui.home.launcher

import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.database.ContentObserver
import android.net.Uri
import android.os.Bundle
import android.os.IBinder
import android.provider.Settings
import android.util.Log
import com.miui.home.BuildConfig
import com.miui.home.HomeApplication
import com.miui.home.R
import com.miui.home.model.HomeState
import com.miui.home.model.Item
import com.miui.home.model.ItemType
import com.miui.home.model.LAPTOP
import com.miui.home.model.Preference
import com.miui.home.model.isLauncherTablet
import com.miui.home.model.parsedIntent
import com.xiaomi.mirror.MirrorDesktopInfo
import com.xiaomi.mirror.RemoteDeviceInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal const val MIRROR = "com.xiaomi.mirror.callprovider"
private const val PACKAGE = "com.xiaomi.mirror"
private const val PIN_CHANGED = "miui.intent.action.PIN_APP_CHANGED"
private const val DEVICE_CHANGED = "miui.intent.action.MIRROR_DEVICE_CHANGED"
private const val SEAT = "pref_key_mirror_seat"

internal fun relayUri(key: String) = Uri.parse("content://$MIRROR/mirror_$key")

internal data class PhonePin(val deviceId: String, val pkg: String, val title: String, val iconUri: String) {
    val key get() = deviceId to pkg
    val marker get() = "PinMark$deviceId$pkg"

    fun item() = Item(
        0, title, Intent().apply {
            component = ComponentName(pkg, marker)
            putExtra("deviceId", deviceId)
            putExtra("package", pkg)
            putExtra("title", title)
            putExtra("icon_uri", iconUri)
        }.toUri(0), ItemType.PIN_APP,
    )

    fun arguments() = Bundle().apply {
        putString("deviceId", deviceId)
        putString("package", pkg)
        putString("appName", title)
        putString("uri", iconUri)
    }

    companion object {
        fun parse(encoded: String): PhonePin? {
            val fields = encoded.split("_&mirror&_", limit = 4)
            if (fields.size != 4 || fields.any { it.isBlank() }) return null
            return PhonePin(fields[0], fields[1], fields[2], fields[3])
        }
    }
}

internal fun Item.phonePin(): PhonePin? {
    if (type != ItemType.PIN_APP) return null
    val link = parsedIntent() ?: return null
    val id = link.getStringExtra("deviceId")?.takeIf { it.isNotBlank() } ?: return null
    val pkg = link.getStringExtra("package") ?: link.component?.packageName ?: return null
    return PhonePin(id, pkg, link.getStringExtra("title") ?: title, link.getStringExtra("icon_uri").orEmpty())
}

internal data class MirrorDevice(val id: String, val name: String, val inCar: Boolean)

internal data class MirrorDesktop(
    val devices: List<MirrorDevice> = emptyList(),
    val seat: Int = 0,
    val open: Boolean = false,
    val blocked: Boolean = false,
) {
    val showIcon get() = devices.isNotEmpty()
    fun canLaunch(id: String) = !blocked && devices.any { it.id == id && !it.inCar }
}

internal class MirrorApps(private val home: HomeApplication) {
    private val worker = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1) +
        CoroutineExceptionHandler { _, error -> Log.w("HomeMirror", "Mirror request failed: ${error.javaClass.simpleName}") })
    private val provider = home.contentResolver
    private val present by lazy {
        if (BuildConfig.FLAVOR != "system") false else runCatching {
            val info = home.packageManager.resolveContentProvider(MIRROR, 0)
            info?.packageName == PACKAGE && info.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM != 0
        }.getOrDefault(false)
    }
    private val mutablePins = MutableStateFlow(emptyList<PhonePin>())
    val pins = mutablePins.asStateFlow()
    private val mutableDesktop = MutableStateFlow(MirrorDesktop())
    val desktop = mutableDesktop.asStateFlow()
    private var binder: IBinder? = null
    private var observing = false
    private val observer = object : ContentObserver(null) {
        override fun onChange(selfChange: Boolean) = refresh()
    }
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == PIN_CHANGED || intent.action == DEVICE_CHANGED) refresh()
        }
    }

    fun start() {
        if (!home.isLauncherTablet()) return
        worker.launch {
            if (!present || observing) return@launch
            observing = true
            runCatching {
                home.registerReceiver(receiver, IntentFilter(PIN_CHANGED).apply { addAction(DEVICE_CHANGED) },
                    Context.RECEIVER_EXPORTED)
                for (key in listOf("desktop_device_visibility", "open_or_close", "device_update",
                    "configuration", "desktop_icon")) {
                    provider.registerContentObserver(relayUri(key), false, observer)
                }
                provider.registerContentObserver(Settings.Secure.getUriFor(SEAT), false, observer)
            }.onFailure { Log.d("HomeMirror", "Mirror callbacks unavailable") }
            refresh()
        }
    }

    private fun call(method: String, extras: Bundle = Bundle()): Bundle? {
        if (!present) return null
        return runCatching {
            provider.call(MIRROR, method, null, extras)?.apply { classLoader = RemoteDeviceInfo::class.java.classLoader }
        }.getOrNull()
    }

    private fun readFlag(key: String): Boolean? =
        call("get", Bundle().apply { putParcelable("uri", relayUri(key)) })
            ?.getString("value")?.toIntOrNull()?.let { it == 1 }

    private fun alive(): Boolean {
        if (!present) return false
        if (binder?.isBinderAlive == true) return true
        val running = runCatching { home.getSystemService(ActivityManager::class.java).runningAppProcesses }.getOrNull()
        if (running?.none { it.processName == PACKAGE } != false) return false
        val remote = call("getAliveBinder")?.getBinder("binder") ?: return false
        return runCatching {
            remote.linkToDeath({
                worker.launch {
                    if (binder === remote) {
                        binder = null
                        mutableDesktop.value = MirrorDesktop()
                    }
                }
            }, 0)
            binder = remote
            true
        }.getOrDefault(false)
    }

    fun refresh() {
        worker.launch {
            if (!present || !observing) return@launch
            runCatching {
                refreshDesktop()
                refreshPins()
                alive()
            }.onFailure { Log.w("HomeMirror", "Unable to read Mirror state") }
        }
    }

    private fun refreshDesktop() {
        val devices = call("queryMirrorDeviceList")
            ?.getParcelableArrayList("mirrorDevice", RemoteDeviceInfo::class.java).orEmpty()
            .mapNotNull {
                val data = it.data
                val id = (data.getString("device_id") ?: data.getString("id"))?.takeIf(String::isNotEmpty)
                    ?: return@mapNotNull null
                val car = data.getInt("is_mirror_enabled") in -6..-3
                MirrorDevice(id, data.getString("display_name").orEmpty(), car)
            }.distinctBy { it.id }
        if (devices.isEmpty()) {
            mutableDesktop.value = MirrorDesktop()
            return
        }
        val info = call("queryMirrorDesktopInfo")
            ?.getParcelable("mirrorDesktopInfo", MirrorDesktopInfo::class.java)?.data
        val seat = Settings.Secure.getInt(provider, SEAT, info?.getInt("desktop_seat") ?: 0)
        val open = readFlag("open_or_close") ?: (info?.getBoolean("desktop_is_show") == true)
        mutableDesktop.value = MirrorDesktop(devices, seat, open, readFlag("desktop_icon") == true)
    }

    // A missing provider response is different from a successful query containing no pins.
    private fun refreshPins() {
        val result = call("getAllPinApp") ?: return
        if (result.getInt("result", -1) != 0) return
        val rows = result.getStringArrayList("argPinAppList") ?: return
        val entries = rows.map { PhonePin.parse(it) ?: return }.distinctBy { it.key }
        val initialized = Settings.Secure.getLong(provider, "mirror_pin_data_initialization_completed_time", 0L) > 0L
        val added = entries.filter { next -> mutablePins.value.none { it.key == next.key } }
        if (!initialized && entries.isEmpty()) return
        home.change { state -> state.syncPins(entries, added, initialized) }
        mutablePins.value = entries
    }

    private fun HomeState.syncPins(pins: List<PhonePin>, added: List<PhonePin>, initialized: Boolean): HomeState {
        val available = pins.associateBy { it.key }
        return updateLayouts { mode, space ->
            val held = space.items.mapNotNull { item -> item.phonePin()?.let { item.id to it } }.toMap()
            val removed = if (initialized) held.filterValues { it.key !in available }.keys else emptySet()
            var layout = if (removed.isEmpty()) space else space.remove(removed, enabled(Preference.FILL))
            if (held.isNotEmpty()) layout = layout.copy(items = layout.items.map { item ->
                val pin = held[item.id] ?: return@map item
                val updated = available[pin.key] ?: return@map item
                if (updated == pin) item else item.copy(title = updated.title, intent = updated.item().intent)
            })
            val candidates = when {
                mode == "elderlyMan" || mode == LAPTOP -> emptyList()
                mode != "drawer" && mode !in Preference.appearanceLayouts -> pins
                addsNewApps(mode) -> added
                else -> emptyList()
            }
            for (pin in candidates) {
                if (held.values.none { it.key == pin.key }) layout = layout.add(pin.item(), layout.screens.last())
            }
            layout
        }
    }

    fun pin(task: RelayTask, page: Long) {
        if (!task.supportsPin || task.deviceId.isBlank()) return
        val pin = PhonePin(task.deviceId, task.packageName, task.title, task.iconUri.orEmpty())
        worker.launch {
            if (home.load().workspace.items.any { it.phonePin()?.key == pin.key }) {
                home.toast(R.string.phone_pin_exists)
                return@launch
            }
            val registered = mutablePins.value.any { it.key == pin.key }
            if (!registered && call("addPinApp", pin.arguments())?.getInt("result", -1) != 0) {
                home.toast(R.string.not_available)
                return@launch
            }
            home.layout { layout ->
                if (layout.items.any { it.phonePin()?.key == pin.key }) layout else layout.add(pin.item(), page)
            }
            refresh()
        }
    }

    fun remove(pins: List<PhonePin>, selection: Set<Long> = emptySet()) {
        worker.launch {
            if (home.load().locked) return@launch
            val removed = pins.distinctBy { it.key }.filter { pin ->
                call("removePinApp", pin.arguments())?.getInt("result", -1) == 0
            }.mapTo(mutableSetOf()) { it.key }
            if (pins.any { it.key !in removed }) home.toast(R.string.phone_unavailable)
            home.change { state ->
                state.updateLayouts { mode, layout ->
                    val ids = layout.items.filter {
                        if (it.type == ItemType.PIN_APP) it.phonePin()?.key in removed
                        else mode == state.layoutKey && it.id in selection
                    }.mapTo(mutableSetOf()) { it.id }
                    if (ids.isEmpty()) layout else layout.remove(ids, false)
                }
            }
            refresh()
        }
    }

    fun launch(pin: PhonePin?) {
        if (pin == null || !desktop.value.canLaunch(pin.deviceId)) {
            home.toast(R.string.phone_unavailable)
            return
        }
        worker.launch {
            val result = call("performPinIconClick", Bundle().apply {
                putString("package", pin.pkg)
                putString("remoteDeviceId", pin.deviceId)
            })
            if (result == null) home.toast(R.string.phone_unavailable)
        }
    }

    fun select(device: MirrorDevice?) {
        if (device?.inCar == true || desktop.value.blocked) {
            home.toast(R.string.phone_unavailable)
            return
        }
        worker.launch {
            call("performMirrorDeviceIconClick", Bundle().apply { putString("extra", device?.id) })
        }
    }

    fun exit() {
        worker.launch { call("performExitMirrorClick") }
    }

    fun notifyActivity(intent: Intent) {
        worker.launch {
            if (alive()) call("notifyStartActivity", Bundle().apply { putParcelable("intent", intent) })
        }
    }

    fun notifyRecent(id: Int, options: Bundle?) {
        worker.launch {
            if (alive()) call("notifyStartActivityFromRecents", Bundle().apply {
                putInt("taskId", id)
                putBundle("options", options ?: Bundle())
            })
        }
    }
}
