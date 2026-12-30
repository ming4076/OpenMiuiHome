package com.miui.home.launcher

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.ActivityManager
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import android.view.Display
import android.view.View
import android.view.animation.LinearInterpolator
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.GraphicsLayerScope
import com.miui.home.BuildConfig
import com.miui.home.home
import com.miui.home.model.Preference
import com.miui.home.model.appKey
import com.miui.home.theme.ios.IosUnlockProjection
import com.miui.home.ui.Geometry
import com.miui.home.ui.UnlockProjection
import java.lang.ref.WeakReference
import kotlin.math.PI
import kotlin.math.cos

/** A paused launcher can be covered by another activity or by the lock screen.
 * Only a screen-off/locked event close to onPause arms the next entry. */
internal class UserPresentAnimation(private val launcher: Launcher) : DisplayManager.DisplayListener {
    private enum class State { IDLE, PAUSE_WAIT, PREPARED, RESUME_WAIT }

    private val app = launcher.home
    private val main = Handler(Looper.getMainLooper())
    private val displayManager = launcher.getSystemService(DisplayManager::class.java)!!
    private val keyguard = launcher.getSystemService(KeyguardManager::class.java)!!
    private val power = launcher.getSystemService(PowerManager::class.java)!!
    private val reduced = launcher.getSystemService(ActivityManager::class.java)!!.isLowRamDevice ||
        runCatching { Class.forName("miui.os.Build").getField("IS_MIUI_LITE_VERSION").getBoolean(null) }.getOrDefault(false)
    private var state = State.IDLE
    private var geometry: Geometry? = null
    private var page = -1L
    @Volatile private var normal = false
    @Volatile private var enabled = systemAnimationEnabled()
    private var projection by mutableStateOf<UnlockProjection?>(null)
    private var flyIn by mutableStateOf<IosUnlockProjection?>(null)
    private var remaining by mutableFloatStateOf(0f)
    private var animator: ValueAnimator? = null
    private val expirePause = Runnable { if (state == State.PAUSE_WAIT) state = State.IDLE }
    private val expireResume = Runnable { if (state == State.RESUME_WAIT) reset() }

    private fun systemAnimationEnabled() =
        Settings.System.getInt(launcher.contentResolver, "animate_settings_status", 0) == 0

    private val settings = object : ContentObserver(main) {
        override fun onChange(selfChange: Boolean) {
            enabled = systemAnimationEnabled()
            if (!enabled) reset()
        }
    }

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> prepare()
                Intent.ACTION_USER_PRESENT -> if (app.visible.value) show() else reset()
            }
        }
    }

    init {
        app.userPresent = WeakReference(this)
        launcher.registerReceiver(screen, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }, Context.RECEIVER_NOT_EXPORTED)
        displayManager.registerDisplayListener(this, main)
        launcher.contentResolver.registerContentObserver(Settings.System.getUriFor("animate_settings_status"), false, settings)
    }

    val shouldShow: Boolean
        get() = normal && enabled && !reduced &&
            (app.state.value?.iosHome == true || app.state.value?.get(Preference.SPEED) != "2")

    fun workspace(metrics: Geometry, screenId: Long, available: Boolean) {
        normal = available && !launcher.isInMultiWindowMode
        val changed = geometry?.size != metrics.size || page != screenId || geometry?.grid != metrics.grid ||
            geometry?.ios != metrics.ios
        geometry = metrics
        page = screenId
        if ((!normal || changed) && (state != State.IDLE || animator != null)) reset()
    }

    fun onPause() {
        if (state == State.RESUME_WAIT) {
            main.removeCallbacks(expireResume)
            state = State.PREPARED
        } else if (state == State.IDLE) {
            reset()
            state = State.PAUSE_WAIT
            main.postDelayed(expirePause, 400)
        }
    }

    fun onStop() {
        if (state == State.PAUSE_WAIT && (!power.isInteractive || keyguard.isKeyguardLocked ||
                launcher.display?.state == Display.STATE_OFF)) prepare()
    }

    override fun onDisplayChanged(displayId: Int) {
        if (displayId != Display.DEFAULT_DISPLAY) return
        when (launcher.display?.state) {
            Display.STATE_OFF -> prepare()
            Display.STATE_ON -> if (state == State.RESUME_WAIT) show()
        }
    }

    override fun onDisplayAdded(displayId: Int) = Unit
    override fun onDisplayRemoved(displayId: Int) = Unit

    private fun prepare() {
        if (state != State.PAUSE_WAIT || !normal || app.overview.value || !ValueAnimator.areAnimatorsEnabled()) return
        val metrics = geometry ?: return
        val home = app.state.value ?: return
        val speed = home.get(Preference.SPEED)
        if (metrics.ios || speed != "2") {
            if (!shouldShow) return
            val hidden = app.catalog.value.hidden(home)
            val items = home.workspace.items.filter {
                (it.inDock || it.onDesktop && it.cell.screen == page) && it.appKey()?.key !in hidden
            }
            val rtl = launcher.window.decorView.layoutDirection == View.LAYOUT_DIRECTION_RTL
            if (metrics.ios) flyIn = IosUnlockProjection(metrics, items, rtl)
            else projection = UnlockProjection(metrics, items, speed == "1", launcher.assistant.overlap, rtl)
        }
        main.removeCallbacks(expirePause)
        state = State.PREPARED
        remaining = 1f
    }

    fun onResume() {
        main.removeCallbacks(expirePause)
        when (state) {
            State.PAUSE_WAIT -> reset()
            State.PREPARED -> {
                state = State.RESUME_WAIT
                main.postDelayed(expireResume, 400)
                show()
            }
            else -> Unit
        }
    }

    fun show() {
        if (state != State.RESUME_WAIT || !app.resumed || app.systemUiFlags.value and KEYGUARD_OCCLUDED != 0L) return
        if (!normal || app.overview.value || launcher.isInMultiWindowMode) {
            reset()
            return
        }
        main.removeCallbacks(expireResume)
        state = State.IDLE
        val camera = projection
        val flight = flyIn
        if (BuildConfig.DEBUG) Log.d(TAG, "play count=${camera?.size} pivot=${camera?.pivot} minDis=${camera?.minimum}")
        val animation = ValueAnimator.ofFloat(0f, 1f)
        animator = animation
        animation.duration = flight?.durationMillis ?: camera?.durationMillis ?: 250L
        animation.interpolator = LinearInterpolator()
        animation.addUpdateListener {
            val seconds = it.currentPlayTime / 1000f
            if (flight != null) flight.update(seconds)
            else remaining = camera?.remaining(seconds)
                ?: (.5 + .5 * cos(PI * it.animatedFraction)).toFloat()
        }
        animation.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                if (animator === animation) {
                    animator = null
                    reset()
                    if (BuildConfig.DEBUG) Log.d(TAG, "end")
                }
            }
        })
        animation.start()
    }

    val opacity get() = if (projection == null && flyIn == null) 1f - remaining else 1f
    val iconBlur get() = flyIn?.blur ?: 0f
    val dockOffset get() = flyIn?.dockOffset ?: 0f

    fun project(layer: GraphicsLayerScope, id: Long, offsetY: Float = 0f) {
        flyIn?.let { return it.project(layer, id, offsetY) }
        val camera = projection ?: return
        camera.project(layer, id, remaining, offsetY)
    }

    fun interrupt() {
        if (animator != null || state != State.IDLE) reset()
    }

    private fun reset() {
        main.removeCallbacks(expirePause)
        main.removeCallbacks(expireResume)
        state = State.IDLE
        val previous = animator
        animator = null
        previous?.cancel()
        projection = null
        flyIn = null
        remaining = 0f
    }

    fun destroy() {
        reset()
        if (app.userPresent?.get() === this) app.userPresent = null
        launcher.unregisterReceiver(screen)
        displayManager.unregisterDisplayListener(this)
        launcher.contentResolver.unregisterContentObserver(settings)
    }

    private companion object {
        const val TAG = "HomePresent"
        const val KEYGUARD_OCCLUDED = 512L
    }
}
