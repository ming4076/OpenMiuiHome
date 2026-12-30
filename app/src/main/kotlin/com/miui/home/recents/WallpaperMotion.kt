package com.miui.home.recents

import android.app.WallpaperManager
import android.database.ContentObserver
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.Choreographer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.miui.home.BuildConfig
import com.miui.home.HomeApplication
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class WallpaperMotion(private val app: HomeApplication) {
    private data class Frame(val zoom: Float = HOME, val scroll: Boolean = false, val x: Float = 0f, val step: Float = 0f)
    private val manager = app.getSystemService(WallpaperManager::class.java)
    private val zoomMethod by lazy {
        runCatching {
            WallpaperManager::class.java.getMethod("setWallpaperZoomOut", IBinder::class.java, java.lang.Float.TYPE)
        }.getOrNull()
    }
    private val state = MutableStateFlow(Frame())
    private val thread = Dispatchers.IO.limitedParallelism(1)
    private var updates: Job? = null
    private val spring = WallpaperSpring { app.state.value?.iosHome == true }
    private val choreographer by lazy { Choreographer.getInstance() }
    private var frameTime = 0L
    var scale by mutableFloatStateOf(1f)
        private set
    var scrolling by mutableStateOf(false)
        private set
    private var moving by mutableStateOf(false)
    @Volatile private var zoomApplied = false
    private val tick = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (token == null) return
            val durationScale = app.state.value?.durationScale ?: 1f
            val seconds = (frameTimeNanos - frameTime).coerceAtLeast(0) / 1_000_000_000f
            spring.advance(seconds / durationScale)
            frameTime = maxOf(frameTime, frameTimeNanos)
            // Keep integrating the spring at display cadence, including its
            // velocity on reversal. Publish when the outermost pixel has
            // moved by a quarter pixel, and always publish the endpoint.
            val next = 1f + (1f - spring.position) * .2f
            val display = app.resources.displayMetrics
            val edge = maxOf(display.widthPixels, display.heightPixels) * .5f
            if (spring.settled || kotlin.math.abs(next - scale) * edge >= .25f) {
                scale = next
                state.update { it.copy(zoom = spring.position) }
            }
            moving = !spring.settled
            if (moving) choreographer.postFrameCallback(this)
        }
    }
    private var token: IBinder? = null
    // Once zoom is synchronized with the window, the compositor can finish
    // the slow tail without redrawing the entire workspace for every frame.
    internal val needsCover get() = moving && (scale > 1.01f || !zoomApplied)
    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            val enabled = Settings.Secure.getInt(app.contentResolver, SCROLL, -1) == 1
            scrolling = enabled
            state.update { it.copy(scroll = enabled) }
        }
    }

    fun attach(window: IBinder) {
        if (BuildConfig.FLAVOR != "system" || window == token) return
        detach()
        token = window
        startFrames()
        app.contentResolver.registerContentObserver(Settings.Secure.getUriFor(SCROLL), false, observer)
        observer.onChange(false)
        updates = app.scope.launch(thread) {
            var last: Frame? = null
            state.collect { frame ->
                val previous = last
                runCatching {
                    if (frame.zoom != previous?.zoom) {
                        val setter = zoomMethod
                        if (setter != null) {
                            setter.invoke(manager, window, frame.zoom)
                            zoomApplied = true
                        }
                    }
                    if (frame.scroll && (previous?.scroll != true || frame.x != previous.x || frame.step != previous.step)) {
                        manager.setWallpaperOffsetSteps(frame.step, 0f)
                        manager.setWallpaperOffsets(window, frame.x, 0f)
                    }
                    if (frame.scroll.not() && previous?.scroll == true) manager.clearWallpaperOffsets(window)
                }.onFailure {
                    zoomApplied = false
                    Log.d("HomeWallpaper", "Wallpaper window detached")
                }
                last = frame
            }
        }
    }

    fun detach(window: IBinder? = token) {
        if (token == null || token != window) return
        choreographer.removeFrameCallback(tick)
        moving = false
        updates?.cancel()
        updates = null
        zoomApplied = false
        app.contentResolver.unregisterContentObserver(observer)
        token = null
    }

    fun scroll(position: Float, pages: Int) {
        val step = if (pages > 1) 1f / (pages - 1) else 0f
        state.update { it.copy(step = step, x = (position * step).coerceIn(0f, 1f)) }
    }

    fun animateTo(target: Float, following: Boolean = false) {
        spring.aim(target, following)
        startFrames()
    }

    private fun startFrames() {
        if (moving || token == null || spring.settled) return
        moving = true
        frameTime = System.nanoTime()
        choreographer.postFrameCallback(tick)
    }

    companion object {
        private const val SCROLL = "pref_key_wallpaper_screen_scrolled_span"
        // HyperOS maps a wallpaper scale to the platform's [0, 1] range as 6 - 5 * scale.
        const val HOME = 1f
        const val APP = .30f
        const val OVERVIEW = .70f
    }
}
