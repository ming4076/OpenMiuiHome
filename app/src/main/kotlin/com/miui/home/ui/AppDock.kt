package com.miui.home.ui

import android.content.Intent
import android.view.Choreographer
import android.view.DragEvent
import android.view.MotionEvent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.miui.home.model.HOTSEAT
import com.miui.home.model.AppEntry
import com.miui.home.model.AppKey
import com.miui.home.model.Item
import com.miui.home.recents.PadDockPull
import com.miui.home.recents.SpringMotion
import com.miui.home.theme.ios.IosAppDockHost
import com.miui.home.theme.ios.IosAppLibraryPage
import com.miui.home.theme.ios.LocalDockLibraryMotion
import com.miui.home.theme.ios.WithDockLibrary
import kotlin.math.abs
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.darkColorScheme
import top.yukonga.miuix.kmp.theme.lightColorScheme

/** The floating window can be visible while the launcher activity is stopped. */
internal class AppDock(private val desktop: Interactions) : LifecycleOwner, Choreographer.FrameCallback {
    override val lifecycle = LifecycleRegistry(this)
    private val activity = desktop.activity
    private val app = desktop.home
    private val clock = Choreographer.getInstance()
    private val floating by lazy { Interactions(activity, appDock = this).apply { externalDock = true } }
    private var window: PadDockWindow? = null
    private lateinit var metrics: Geometry
    private var count = 0
    private var following = false
    private var frame = 0L
    private var target = 0f
    private var velocity = 0f
    private var offset by mutableFloatStateOf(0f)
    private val springIn = SpringMotion(.83, .50)
    private val springOut = SpringMotion(.95, .35)
    // _ScrollSmoother uses mass 1, stiffness 986.96 and damping 56.55.
    private val follow = SpringMotion(.90, .20)
    private var spring = springIn
    private var initial = 0f
    private var dragStart = 0L
    private var pendingFolder: Long? = null
    var dragging by mutableStateOf<AppKey?>(null)
        private set

    lateinit var pull: PadDockPull
        private set

    fun update(geometry: Geometry) {
        if (window != null) return
        metrics = geometry
        val margin = geometry.size.height - geometry.dockY - geometry.dockHeight / 2f
        pull = PadDockPull(geometry.dockHeight, margin)
    }

    private fun acceptsPull() = ::pull.isInitialized && lifecycle.currentState != Lifecycle.State.DESTROYED &&
        dragging == null && window?.libraryVisible != true && !app.overview.value && !app.desktopFocused &&
        app.state.value?.laptop == false &&
        !activity.isFinishing && !activity.isDestroyed

    fun contains(x: Float, y: Float, bottomGestureHeight: Float): Boolean {
        if (window == null || following) return false
        if (window?.libraryVisible == true) return y < metrics.size.height - bottomGestureHeight
        val bounds = metrics.dockPlate(count)
        return x in bounds.left..bounds.right && y in (bounds.top + offset)..(bounds.bottom + offset)
    }

    fun begin(width: Int, height: Int, time: Long): Boolean {
        if (!acceptsPull()) return false
        if (window == null) {
            val view = PadDockWindow(activity, this)
            val model = app.state.value ?: return false
            count = app.catalog.value.visibleChildren(model, HOTSEAT).size
            offset = pull.hidden
            velocity = 0f
            view.view.setContent { Content(IntSize(width, height)) }
            view.view.setOnTouchListener { _, event ->
                if (event.actionMasked == MotionEvent.ACTION_OUTSIDE && !following && dragging == null) hide()
                false
            }
            view.view.setOnDragListener { _, event -> onDrag(event) }
            lifecycle.currentState = Lifecycle.State.RESUMED
            if (!view.attach(metrics, count, offset)) {
                view.close()
                lifecycle.currentState = Lifecycle.State.CREATED
                return false
            }
            window = view
        }
        initial = offset
        target = offset
        dragStart = time
        following = true
        return true
    }

    @Composable
    private fun Content(initialSize: IntSize) {
        val state by app.state.collectAsStateWithLifecycle()
        val model = state ?: return
        var size by remember(initialSize) { mutableStateOf(initialSize) }
        val catalog by app.catalog.collectAsStateWithLifecycle()
        val material by app.widgetMaterials.material.collectAsStateWithLifecycle()
        val mirror by app.mirror.desktop.collectAsStateWithLifecycle()
        val recent = recentDockTasks(floating, model, catalog)
        val geometry = rememberGeometry(size, model, relays = visibleRelayTasks(model, catalog).take(2),
            mirror = mirror.takeIf { it.showIcon }, recentDock = recent)
        val slots = rememberVisibleChildren(model, catalog, HOTSEAT).size
        SideEffect {
            metrics = geometry
            count = slots
            floating.geometry = geometry
            if (!following) {
                val margin = geometry.size.height - geometry.dockY - geometry.dockHeight / 2f
                pull = PadDockPull(geometry.dockHeight, margin)
            }
        }
        LaunchedEffect(geometry.libraryIcon) {
            if (!geometry.libraryIcon) floating.libraryOverlay = false
        }
        val dark = isSystemInDarkTheme()
        val palette = remember(dark) { if (dark) darkColorScheme() else lightColorScheme() }
        MiuixTheme(colors = palette) {
            CompositionLocalProvider(LocalWorkspaceMaterial provides material,
                LocalHomeInk provides if (dark) Color.White else Color.Black) {
                WithDockLibrary(floating, model, catalog, geometry.libraryIcon) {
                    val library = LocalDockLibraryMotion.current?.takeIf { floating.libraryOverlay || it.visible }
                    SideEffect {
                        floating.inAppLibrary = library != null
                        window?.update(geometry, slots, offset, library = library != null)
                    }
                    val host = Modifier.fillMaxSize().onSizeChanged { viewport ->
                        // A stopped launcher can still report its previous orientation. The library
                        // receives the full display, while the collapsed Dock only knows its width.
                        if (geometry.ios && viewport.width != size.width && viewport.width > 0) {
                            size = if (library != null) viewport else IntSize(viewport.width, size.width)
                        }
                    }.wrapContentHeight(Alignment.Bottom, unbounded = true)
                        .height((size.height / geometry.density).dp)
                    if (geometry.ios) {
                        Box(host) {
                            IosAppDockHost(geometry, dark, { offset }, library, libraryContent = { motion ->
                                IosAppLibraryPage(floating, model, catalog, geometry, presentation = motion)
                            }) {
                                Hotseat(floating, model, catalog, geometry, null)
                            }
                        }
                    } else {
                        Box(host.graphicsLayer { translationY = offset }) {
                            Hotseat(floating, model, catalog, geometry, null)
                        }
                    }
                }
            }
        }
    }

    fun move(up: Float, time: Long) {
        if (!following) return
        if (time - dragStart < 80 && up < .9f * pull.height && initial >= pull.extent) return
        animateTo(pull.translation(initial, up), follow)
    }

    fun release(keep: Boolean) {
        if (!following) return
        following = false
        val open = keep && pull.revealOnRelease(offset)
        if (open) animateTo(0f, springIn) else hide()
    }

    fun hide() {
        if (window == null) return
        if (window?.libraryVisible == true) {
            floating.libraryOverlay = false
            return
        }
        following = false
        animateTo(pull.hidden, springOut)
    }

    fun startDrag(entry: AppEntry, centerX: Float): Boolean {
        val host = window ?: return false
        if (dragging != null || following) return false
        val icon = app.apps.cachedIcon(entry, java.time.LocalDateTime.now()) ?: return false
        dragging = entry.key
        val started = host.view.startDockDrag(entry, icon, metrics, count, centerX, this)
        if (!started) dragging = null
        return started
    }

    private fun onDrag(event: DragEvent): Boolean {
        if (event.localState !== this || dragging == null) return false
        when (event.action) {
            DragEvent.ACTION_DRAG_ENTERED -> animateTo(0f, springIn)
            DragEvent.ACTION_DRAG_EXITED -> animateTo((pull.height - 8f * metrics.unit).coerceAtLeast(0f), springOut)
            DragEvent.ACTION_DROP -> return false
            DragEvent.ACTION_DRAG_ENDED -> {
                dragging = null
                if (event.result) hide() else animateTo(0f, springIn)
            }
        }
        return true
    }

    private fun animateTo(destination: Float, motion: SpringMotion) {
        target = destination
        spring = motion
        if (frame != 0L) return
        frame = System.nanoTime()
        clock.postFrameCallback(this)
    }

    override fun doFrame(frameTimeNanos: Long) {
        val active = window ?: return
        val now = maxOf(frameTimeNanos, frame)
        val dt = ((now - frame) * 1e-9f).coerceIn(0f, .1f)
        val next = spring.position(dt, offset, target, velocity)
        velocity = spring.velocity(dt, offset, target, velocity)
        val done = abs(next - target) < .35f && abs(velocity) < 6f
        offset = if (done) target else next
        active.update(metrics, count, offset)
        if (done) {
            frame = 0L
            velocity = 0f
            if (!following && target >= pull.extent) close()
        } else {
            frame = now
            clock.postFrameCallback(this)
        }
    }

    fun openLibrary() {
        if (window != null && metrics.libraryIcon && !following) {
            floating.libraryOverlay = true
        }
    }

    private fun showDesktop() {
        hide()
        activity.open(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            .setClass(activity, activity.javaClass).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun open(item: Item) {
        if (item.isFolder) {
            pendingFolder = item.id
            showDesktop()
        } else {
            hide()
            activity.launch(item, null)
        }
    }

    fun onHome() {
        if (!following) close()
        pendingFolder?.let { id ->
            pendingFolder = null
            if (app.state.value?.workspace?.items?.any { it.id == id && it.isFolder && it.inDock } == true) {
                desktop.folderId = id
            }
        }
    }

    fun close() {
        val active = window ?: return
        floating.libraryOverlay = false
        floating.inAppLibrary = false
        dragging = null
        window = null
        following = false
        clock.removeFrameCallback(this)
        frame = 0L
        lifecycle.currentState = Lifecycle.State.CREATED
        active.close()
    }

    fun dispose() {
        close()
        if (lifecycle.currentState != Lifecycle.State.INITIALIZED) lifecycle.currentState = Lifecycle.State.DESTROYED
    }
}
