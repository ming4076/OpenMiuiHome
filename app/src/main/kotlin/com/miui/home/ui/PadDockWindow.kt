package com.miui.home.ui

import android.graphics.PixelFormat
import android.graphics.Region
import android.util.Log
import android.view.Gravity
import android.view.ViewTreeObserver
import android.view.WindowManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCompositionContext
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.miui.home.BuildConfig
import com.miui.home.launcher.Launcher
import com.miui.home.model.Catalog
import com.miui.home.model.HOTSEAT
import com.miui.home.model.HomeState
import java.lang.reflect.Proxy
import kotlin.math.roundToInt

internal fun Geometry.dockPlate(count: Int): Rect {
    iosMetrics?.floatingDock?.let { return it.forCount(count).rect }
    val height = dockIcon(count) * 1.35f
    val edge = minOf(12f * unit, size.width * .025f)
    val left = (dockX(dockStartIndex, count) - height / 2).coerceAtLeast(edge)
    val right = (dockX(dockEndIndex(count), count) + height / 2).coerceAtMost(size.width - edge)
    return Rect(left, dockY - height / 2, right, dockY + height / 2)
}

/** Type 2997 passes input through outside the Dock. Only the modal library takes focus. */
internal class PadDockWindow(private val activity: Launcher, private val owner: LifecycleOwner = activity) {
    val view = ComposeView(activity)
    private val manager = activity.windowManager
    private val region = Region()
    private val touch = android.graphics.Rect()
    private var listener: Any? = null
    private var attached = false
    var libraryVisible = false
        private set
    private val passThrough = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH

    @Suppress("DEPRECATION")
    private val params = WindowManager.LayoutParams(
        WindowManager.LayoutParams.MATCH_PARENT, 1, 2997,
        passThrough or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_LAYOUT_INSET_DECOR or
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED, PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        title = "Floating Dock"
        fitInsetsTypes = 0
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
    }

    fun attach(metrics: Geometry, count: Int, offset: Float = 0f): Boolean {
        view.setViewTreeLifecycleOwner(owner)
        view.setViewTreeSavedStateRegistryOwner(activity)
        return runCatching {
            // The window includes the scale animation's overscan. Only the visible
            // dock and the strip below it participate in input dispatch.
            val type = Class.forName("android.view.ViewTreeObserver\$OnComputeInternalInsetsListener")
            val info = Class.forName("android.view.ViewTreeObserver\$InternalInsetsInfo")
            val touchable = info.getField("touchableRegion")
            val setMode = info.getMethod("setTouchableInsets", Integer.TYPE)
            val callback = Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { proxy, method, args ->
                when (method.name) {
                    "onComputeInternalInsets" -> {
                        val insets = args?.firstOrNull() ?: return@newProxyInstance null
                        setMode.invoke(insets, 3)
                        (touchable.get(insets) as Region).set(region)
                        null
                    }
                    "equals" -> proxy === args?.firstOrNull()
                    "hashCode" -> System.identityHashCode(proxy)
                    "toString" -> "Floating Dock insets"
                    else -> null
                }
            }
            ViewTreeObserver::class.java.getMethod("addOnComputeInternalInsetsListener", type)
                .invoke(view.viewTreeObserver, callback)
            listener = callback
            update(metrics, count, offset)
            manager.addView(view, params)
            attached = true
            true
        }.onFailure { Log.d("HomeDesktop", "Using the launcher dock: ${it.javaClass.simpleName}") }.getOrDefault(false)
    }

    fun update(metrics: Geometry, count: Int, offset: Float = 0f, library: Boolean = libraryVisible) {
        val rect = metrics.dockPlate(count)
        val height = when {
            library -> metrics.size.height
            metrics.laptop -> (metrics.dockHeight + metrics.unit * 110f).roundToInt()
            else -> (metrics.size.height - rect.top + 36f * metrics.unit).roundToInt()
        }
        val top = if (library) 0 else (rect.top - metrics.size.height + height + offset).roundToInt().coerceIn(0, height)
        val left = if (library) 0 else rect.left.roundToInt()
        val right = if (library) metrics.size.width else rect.right.roundToInt()
        if (library == libraryVisible && touch.left == left && touch.right == right &&
            touch.top == top && touch.bottom == height) return
        touch.set(left, top, right, height)
        region.set(touch)
        val windowHeight = if (library) WindowManager.LayoutParams.MATCH_PARENT else height
        if (params.height != windowHeight || library != libraryVisible) {
            if (library != libraryVisible) {
                libraryVisible = library
                // Both sizes are bottom-aligned. WindowManager would otherwise fly the old
                // short buffer up to the new window origin before drawing the first pod.
                params.setCanPlayMoveAnimation(false)
                params.flags = if (library) params.flags and passThrough.inv() else params.flags or passThrough
                params.softInputMode = if (library) WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
                    else WindowManager.LayoutParams.SOFT_INPUT_ADJUST_UNSPECIFIED
            }
            params.height = windowHeight
            if (attached) manager.updateViewLayout(view, params)
        }
        view.requestLayout()
    }

    fun close() {
        listener?.let { callback ->
            runCatching {
                val type = callback.javaClass.interfaces.first()
                ViewTreeObserver::class.java.getMethod("removeOnComputeInternalInsetsListener", type)
                    .invoke(view.viewTreeObserver, callback)
            }.onFailure { Log.d("HomeDesktop", "Dock observer already detached") }
        }
        listener = null
        if (attached) {
            attached = false
            runCatching { manager.removeViewImmediate(view) }
                .onFailure { Log.d("HomeDesktop", "Dock window already removed") }
        }
        view.disposeComposition()
    }
}

@Composable
internal fun floatingPadDock(
    ui: Interactions,
    state: HomeState,
    catalog: Catalog,
    metrics: Geometry,
    pager: PagerState,
    direction: Float,
): Boolean {
    if (BuildConfig.FLAVOR != "system" || !ui.activity.primary || !metrics.tablet) return false
    if (!metrics.laptop) {
        val dock = remember(ui) { AppDock(ui) }
        DisposableEffect(dock) {
            ui.home.appDock = dock
            onDispose {
                if (ui.home.appDock === dock) ui.home.appDock = null
                dock.dispose()
            }
        }
        SideEffect { dock.update(metrics) }
        return false
    }
    val parent = rememberCompositionContext()
    val controller = remember(ui) { PadDockWindow(ui.activity) }
    val count = rememberVisibleChildren(state, catalog, HOTSEAT).size
    var attached by remember(controller) { mutableStateOf(false) }
    val content = rememberUpdatedState<@Composable () -> Unit> {
        val scope = rememberCoroutineScope()
        Box(Modifier.fillMaxSize().wrapContentHeight(Alignment.Bottom, unbounded = true)
            .height((metrics.size.height / metrics.density).dp).homeGestures(ui, pager, 0, direction, scope)) {
            Hotseat(ui, state, catalog, metrics, ui.folderId)
        }
    }
    LifecycleStartEffect(controller) {
        controller.view.setParentCompositionContext(parent)
        controller.view.setContent { content.value() }
        attached = controller.attach(metrics, count)
        ui.externalDock = attached
        onStopOrDispose {
            ui.externalDock = false
            attached = false
            controller.close()
        }
    }
    SideEffect { if (attached) controller.update(metrics, count) }
    return attached
}
