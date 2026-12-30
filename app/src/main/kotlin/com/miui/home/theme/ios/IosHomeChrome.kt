package com.miui.home.theme.ios

import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.os.CancellationSignal
import android.view.Window
import android.view.WindowInsets
import android.view.WindowInsetsAnimationControlListener
import android.view.WindowInsetsAnimationController
import android.view.WindowInsetsController
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.capsule.ContinuousCapsule
import com.kyant.capsule.ContinuousRoundedRectangle
import com.miui.home.HomeHaptics
import com.miui.home.R
import com.miui.home.model.HomeState
import com.miui.home.model.Item
import com.miui.home.model.Preference
import com.miui.home.ui.Geometry
import com.miui.home.ui.Interactions
import com.miui.home.ui.LocalHomeInk
import com.miui.home.ui.Panel
import com.miui.home.ui.SuppressStatusBarIcons
import com.miui.home.ui.at
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.ui.GlasmioPageControl
import io.github.neoruaa.glasmio.ui.GlasmioPageControlBackgroundStyle
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.random.Random

private val hiddenGestureBarWindows = java.util.WeakHashMap<Window, Boolean>()

private fun setNavigationBarAlpha(window: Window, alpha: Float, signal: CancellationSignal) {
    val bars = window.insetsController ?: return
    val type = WindowInsets.Type.navigationBars()
    bars.controlWindowInsetsAnimation(type, 0, null, signal, object : WindowInsetsAnimationControlListener {
        override fun onReady(controller: WindowInsetsAnimationController, types: Int) {
            if (signal.isCanceled) {
                controller.finish(true)
                return
            }
            controller.setInsetsAndAlpha(controller.shownStateInsets, alpha, 1f)
            controller.finish(true)
        }
        override fun onFinished(controller: WindowInsetsAnimationController) = Unit
        override fun onCancelled(controller: WindowInsetsAnimationController?) = Unit
    })
}

/** Restore navigation bar alpha if the iOS theme was disabled while the launcher was unfocused. */
internal fun restoreIosGestureBarIfNeeded(window: Window) {
    if (hiddenGestureBarWindows.remove(window) == true && window.decorView.hasWindowFocus()) {
        setNavigationBarAlpha(window, 1f, CancellationSignal())
    }
}

/** Keep the navigation surface logically shown, so an edge swipe goes straight to the launcher. */
@Composable
internal fun IosHomeGestureBar(window: Window) {
    val focused = LocalWindowInfo.current.isWindowFocused
    val orientation = LocalConfiguration.current.orientation
    // Android may replace the navigation leash on rotation without dropping the
    // controllable bit. Bind the new leash after the display transaction has landed.
    DisposableEffect(window, focused, orientation) {
        val bars = window.insetsController
        val type = WindowInsets.Type.navigationBars()
        var pending: CancellationSignal? = null
        var controlled = false
        fun applyAlpha(alpha: Float) {
            pending?.cancel()
            val signal = CancellationSignal()
            pending = signal
            if (alpha == 0f) hiddenGestureBarWindows[window] = true
            else hiddenGestureBarWindows.remove(window)
            setNavigationBarAlpha(window, alpha, signal)
        }
        val listener = WindowInsetsController.OnControllableInsetsChangedListener { _, types ->
            val available = types and type != 0
            if (available && !controlled) applyAlpha(0f)
            controlled = available
        }
        if (focused) bars?.addOnControllableInsetsChangedListener(listener)
        onDispose {
            bars?.removeOnControllableInsetsChangedListener(listener)
            pending?.cancel()
            if (controlled && window.decorView.hasWindowFocus() &&
                window.context.resources.configuration.orientation == orientation) applyAlpha(1f)
        }
    }
}

/**
 * Floating iOS 27.2 Liquid Glass Dock platter (`SBDockView._applyGlass`,
 * `_SBHDefaultDockMetricsWithHorizontalListInset`).
 */
@Composable
internal fun IosDockPlatter(
    metrics: Geometry,
    modifier: Modifier = Modifier,
) {
    val ios = metrics.iosMetrics ?: return
    val radiusDp = (ios.dockCornerRadius / metrics.density).dp
    val dockShape = remember(radiusDp) { ContinuousRoundedRectangle(radiusDp) }
    IosDesktopGlass(
        modifier = modifier.at(ios.dockRect, metrics).graphicsLayer {
            // Cache the stationary Dock glass + vibrant highlight together across page swipes & edit mode.
            compositingStrategy = CompositingStrategy.Offscreen
        },
        shape = dockShape,
        kind = IosGlass.Dock,
        clipForeground = false,
    )
}

/**
 * iOS 27.2 Home Screen Search Pill & Page Indicator (`SBHSearchPillView` / `SBIconListPageControl`).
 *
 * Exact `SBHSearchPillView` measurements from iOS 27.2 (24B8117):
 * - Horizontal padding: 11.5 pt
 * - Glyph: SF Symbol `magnifyingglass`, 12 pt semibold small
 * - Gap: 3.0 pt
 * - Label: localized "Search", 12 pt medium/semibold, 0.7 alpha primary legibility color
 * - Shape: ContinuousCapsule, Liquid Glass material
 *
 * Cross-morphs into `GlasmioPageControl` dots while swiping between pages and returns to the
 * Search pill after settling (~1.1s), or stays as `GlasmioPageControl` when Search on Home Screen
 * is turned off in Settings.
 */
@Composable
internal fun IosSearchAndPageIndicator(
    ui: Interactions,
    state: HomeState,
    metrics: Geometry,
    pager: PagerState,
    pageOffset: Int,
    homePageCount: Int,
) {
    val scope = rememberCoroutineScope()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val logicalSign = if (rtl) -1 else 1
    var paging by remember { mutableStateOf(false) }
    var scrubbing by remember { mutableStateOf(false) }
    var scrubPage by remember { mutableStateOf<Int?>(null) }
    var pressing by remember { mutableStateOf(false) }
    var scrubJob by remember { mutableStateOf<Job?>(null) }
    DisposableEffect(Unit) { onDispose { scrubJob?.cancel() } }
    LaunchedEffect(pager.isScrollInProgress, ui.pagingDrag, scrubbing) {
        if (pager.isScrollInProgress || ui.pagingDrag || scrubbing) {
            paging = true
        } else if (paging) {
            delay(1100L)
            paging = false
        }
    }
    val showSearchPill = !metrics.tablet && state.enabled(Preference.IOS_SHOW_SEARCH) && !ui.editing
    val search = ui.homeSearch
    var measuredPill by remember { mutableStateOf(IntSize.Zero) }
    DisposableEffect(search, showSearchPill, measuredPill) {
        if (search != null) {
            search.pillSize = if (showSearchPill) measuredPill else IntSize.Zero
        }
        onDispose { search?.pillSize = IntSize.Zero }
    }
    val showDots = ui.editing || !showSearchPill || paging || scrubbing
    if (homePageCount <= 1 && !showSearchPill && !ui.editing) return
    val mode by animateFloatAsState(
        targetValue = if (showDots) 0f else 1f,
        animationSpec = if (showDots) spring(.6529f, 39.47842f / (.4558f * .4558f))
            else spring(1.2883f, 39.47842f / (.3598f * .3598f)),
        label = "iOS page indicator morph",
    )
    val renderDots by remember(showDots) { derivedStateOf { showDots || mode < .35f } }
    val pillScale by animateFloatAsState(
        targetValue = when {
            scrubbing -> 1.06f
            pressing && showSearchPill && !showDots -> 0.94f
            else -> 1f
        },
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 520f),
        label = "iOS page indicator scale",
    )
    val unit = metrics.unit / metrics.density
    val hitHeight = (44f * unit).dp
    val y = metrics.indicatorY
    val centered by remember(pager) { derivedStateOf { pager.currentPageOffsetFraction == 0f } }
    val ink = iosPillInk()
    val lastHomePage = (homePageCount - 1).coerceAtLeast(0)
    val currentHomePage = (pager.currentPage - pageOffset).coerceIn(0, lastHomePage)

    val latestShowDots by rememberUpdatedState(showDots)
    val latestShowSearchPill by rememberUpdatedState(showSearchPill)
    val latestCurrentHomePage by rememberUpdatedState(currentHomePage)
    val latestEditing by rememberUpdatedState(ui.editing)

    fun scrollToHomePage(target: Int, haptic: Boolean) {
        if (pager.pageCount <= 0) return
        val clamped = target.coerceIn(0, lastHomePage)
        if (haptic) ui.home.haptics.play(HomeHaptics.Effect.SELECT)
        scrubJob?.cancel()
        scrubJob = scope.launch {
            val dest = (clamped + pageOffset).coerceIn(0, pager.pageCount - 1)
            pager.animateScrollToPage(dest, animationSpec = spring(dampingRatio = 0.92f, stiffness = 520f))
        }
    }

    val editPagesLabel = stringResource(R.string.default_page)
    val searchPillLabel = stringResource(R.string.search)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .offset { IntOffset(0, (y - 22f * metrics.unit).roundToInt()) }
            .height(hitHeight),
        contentAlignment = Alignment.Center,
    ) {
        // iOS 27 shares a single Clear Liquid Glass capsule between the Search pill and page dots.
        // Dragging horizontally anywhere across the capsule scrubs continuously across Home pages
        // (even starting from the Search pill state), matching `SBIconListPageControl` / `UIPageControl`.
        Box(
            modifier = Modifier
                .height(hitHeight)
                .semantics {
                    if (!showDots) {
                        contentDescription = searchPillLabel
                        onClick { ui.showSearch(); true }
                    } else if (ui.editing) {
                        contentDescription = editPagesLabel
                        onClick { ui.panel = Panel.PAGES; true }
                    }
                }
                .pointerInput(homePageCount, pageOffset, logicalSign, metrics.unit) {
                    val pitchPx = (14f * metrics.unit).coerceAtLeast(1f)
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        val startPage = latestCurrentHomePage
                        val dotsAtDown = latestShowDots
                        val searchAtDown = latestShowSearchPill
                        val editingAtDown = latestEditing
                        val canScrub = homePageCount > 1
                        var dragged = false
                        var requestedPage = startPage
                        pressing = true
                        try {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (event.changes.size > 1) break
                                val moved = change.position - down.position
                                if (!dragged && moved.getDistance() >= viewConfiguration.touchSlop) {
                                    if (canScrub && abs(moved.x) > abs(moved.y)) {
                                        dragged = true
                                        scrubbing = true
                                        scrubPage = startPage
                                        paging = true
                                        change.consume()
                                    } else {
                                        // Vertical drag: leave unconsumed for desktop gestures (e.g. pull-down search).
                                        break
                                    }
                                }
                                if (dragged) {
                                    val deltaPages = (moved.x * logicalSign / pitchPx).roundToInt()
                                    val target = (startPage + deltaPages).coerceIn(0, lastHomePage)
                                    if (target != requestedPage) {
                                        requestedPage = target
                                        scrubPage = target
                                        scrollToHomePage(target, haptic = true)
                                    }
                                    change.consume()
                                }
                                if (!change.pressed) {
                                    if (!dragged) {
                                        change.consume()
                                        when {
                                            editingAtDown -> ui.panel = Panel.PAGES
                                            !dotsAtDown && searchAtDown -> ui.showSearch()
                                            dotsAtDown && canScrub -> {
                                                val side = (change.position.x - size.width * 0.5f) * logicalSign
                                                val step = if (side >= 0f) 1 else -1
                                                val next = (startPage + step).coerceIn(0, lastHomePage)
                                                if (next != startPage) scrollToHomePage(next, haptic = true)
                                            }
                                        }
                                    }
                                    break
                                }
                            }
                        } finally {
                            pressing = false
                            scrubbing = false
                            scrubPage = null
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            val dots: @Composable () -> Unit = {
                IosPageControlDots(
                    homePageCount = homePageCount,
                    pageOffset = pageOffset,
                    pager = pager,
                    scrubPage = scrubPage,
                    scrubbing = scrubbing,
                    ink = ink,
                    unit = unit,
                    onPageChange = { target -> scrollToHomePage(target, haptic = true) },
                )
            }
            if (metrics.tablet || !showSearchPill && !ui.editing) {
                dots()
            } else {
                IosDesktopGlass(
                    modifier = Modifier
                        .height((30f * unit).dp)
                        .onSizeChanged { measuredPill = it }
                        .graphicsLayer {
                            scaleX = pillScale
                            scaleY = pillScale
                            alpha = if (search?.visible == true || ui.panel == Panel.SEARCH) 0f else 1f
                        },
                    shape = ContinuousCapsule,
                    kind = IosGlass.Search,
                    // Detach the probe after the first valid sample. Otherwise every scene
                    // invalidation can trigger a synchronous RenderThread readback.
                    luminance = LocalIosPillLuminance.current?.takeIf {
                        it.value == null && centered && !showDots && search?.visible == false && ui.folderId == null
                    },
                ) {
                    // The localized hint measures the shared frame even while dots are visible.
                    IosSearchHint(unit, ink, Modifier
                        .then(if (showDots) Modifier.clearAndSetSemantics {} else Modifier)
                        .graphicsLayer {
                            alpha = if (showDots) ((mode - .65f) / .35f).coerceIn(0f, 1f)
                                else ((mode - .3f) / .7f).coerceIn(0f, 1f)
                            scaleX = .98f + .02f * alpha
                            scaleY = scaleX
                        })
                    if (renderDots) {
                        Box(Modifier.matchParentSize().graphicsLayer {
                            val span = if (showDots) .7f else .35f
                            alpha = (1f - mode / span).coerceIn(0f, 1f)
                            scaleX = .98f + .02f * alpha
                            scaleY = scaleX
                        }, contentAlignment = Alignment.Center) { dots() }
                    }
                }
            }
        }
    }
}

@Composable
internal fun iosPillInk(): Color {
    val luminance = LocalIosPillLuminance.current?.value ?: return LocalHomeInk.current
    return if (luminance > .5f) Color.Black else Color.White
}

@Composable
internal fun IosSearchHint(unit: Float, ink: Color, modifier: Modifier = Modifier) {
    val tint = ink.copy(.7f)
    val label = stringResource(R.string.search)
    val style = IosTypography.caption1.copy(fontSize = (12f * unit).sp, fontWeight = FontWeight.Medium)
    val face = LocalFontFamilyResolver.current.resolve(style.fontFamily, FontWeight.Medium).value as? Typeface
    val pixels = with(LocalDensity.current) { style.fontSize.toPx() }
    // SBHSearchPillView aligns the symbol to the label baseline. The Android fallback
    // font can have different ascent and descent, especially for CJK glyphs.
    val inkCenter = remember(label, face, pixels) {
        val bounds = Rect()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = face
            textSize = pixels
        }
        paint.getTextBounds(label, 0, label.length, bounds)
        bounds.exactCenterY()
    }
    Row(
        modifier = modifier.offset(y = (-unit / 3f).dp).padding(horizontal = (11.5f * unit).dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy((3f * unit).dp),
    ) {
        SfIcon("magnifyingglass", null, size = (11.333f * unit).dp, tint = tint,
            fontSize = style.fontSize, weight = FontWeight.SemiBold)
        Text(label, color = tint, style = style, maxLines = 1, modifier = Modifier.layout { measurable, constraints ->
            val text = measurable.measure(constraints)
            val y = text.height * .5f - text[FirstBaseline] - inkCenter
            layout(text.width, text.height) { text.place(0, y.roundToInt()) }
        })
    }
}

@Composable
private fun IosPageControlDots(
    homePageCount: Int,
    pageOffset: Int,
    pager: PagerState,
    scrubPage: Int?,
    scrubbing: Boolean,
    ink: Color,
    unit: Float,
    onPageChange: (Int) -> Unit,
) {
    val lastHomePage = (homePageCount - 1).coerceAtLeast(0)
    val currentHomePage = (pager.currentPage - pageOffset).coerceIn(0, lastHomePage)
    val offsetFraction by remember(pager, pageOffset, homePageCount, scrubbing) {
        derivedStateOf {
            if (scrubbing || pager.currentPage - pageOffset !in 0 until homePageCount) 0f
            else pager.currentPageOffsetFraction
        }
    }
    GlasmioPageControl(
        // Three 9.667dp slots at Glasmio's 17.667dp pitch. Keep the real page
        // count so the selection window can follow pages four and beyond.
        modifier = Modifier.requiredWidth(46.dp).graphicsLayer {
            scaleX = unit * 14f / 17.667f
            scaleY = scaleX
        },
        numberOfPages = homePageCount.coerceAtLeast(1),
        currentPage = scrubPage ?: currentHomePage,
        pageOffset = offsetFraction,
        onPageChange = onPageChange,
        allowsContinuousInteraction = false,
        backgroundStyle = GlasmioPageControlBackgroundStyle.Minimal,
        currentPageIndicatorTintColor = ink,
        pageIndicatorTintColor = ink.copy(alpha = 0.38f),
    )
}

private val JitterEasing = CubicBezierEasing(0.36f, 0f, 0.63f, 1f)

private class EditJitter {
    var time by mutableLongStateOf(0L)
    var strength by mutableFloatStateOf(0f)
}

private val LocalEditJitter = compositionLocalOf<EditJitter?> { null }
internal val LocalIosPadWidgetRadius = compositionLocalOf<Dp?> { null }

/** All icon layers use the same display frame. Only the individual animation phases differ. */
@Composable
internal fun WithIosEditMotion(metrics: Geometry, editing: Boolean, content: @Composable () -> Unit) {
    if (!metrics.ios) {
        content()
        return
    }
    val clock = remember { EditJitter() }
    val active by remember { derivedStateOf { clock.strength > 0f } }
    LaunchedEffect(editing) {
        if (editing) {
            while (isActive) {
                clock.time = withFrameMillis { it }
                clock.strength = 1f
            }
        } else if (active) {
            // SBIconView returns from the presentation transform over 300 ms.
            animate(clock.strength, 0f, animationSpec = tween(300)) { value, _ -> clock.strength = value }
        }
    }
    val radius = metrics.iosMetrics?.padWidgetCornerRadius?.let { (it / metrics.density).dp }
    CompositionLocalProvider(
        LocalEditJitter provides clock.takeIf { active },
        LocalIosPadWidgetRadius provides radius,
        content = content,
    )
}

private fun jitterValue(time: Long, phase: Int, duration: Int): Float {
    val t = ((time + phase) % (2 * duration)).toFloat() / duration
    return 1f - 2f * JitterEasing.transform(1f - abs(t - 1f))
}

@Composable
internal fun Modifier.iosJiggle(item: Item): Modifier {
    val clock = LocalEditJitter.current ?: return this
    // SBIconView samples each begin time independently in hundredths of a second.
    val phases = remember(item.id) { IntArray(3) { Random.nextInt(100) * 10 } }
    val rotation = Math.toDegrees(.03).toFloat() / maxOf(1, item.spanX, item.spanY)
    return graphicsLayer {
        val time = clock.time
        val distance = .4f * density * clock.strength
        translationX = jitterValue(time, phases[0], 134) * distance
        translationY = jitterValue(time, phases[1], 142) * distance
        rotationZ = jitterValue(time, phases[2], 128) * rotation * clock.strength
    }
}

/** Top-left iOS 27.2 Liquid Glass remove (`-`) button (`sbh_applyCloseBoxGlass`). */
@Composable
internal fun IosEditRemoveBadge(
    modifier: Modifier = Modifier,
    label: String = stringResource(R.string.remove),
    onRemove: () -> Unit,
) {
    val light = LocalHomeInk.current == Color.White
    IosDesktopGlass(
        modifier = modifier
            .size(26.dp)
            .graphicsLayer {
                // Retain the stationary CloseBox glass + ColorBurn knockout + highlight as one
                // cached texture across 120Hz edit-mode jiggle frames, invalidating automatically
                // when page swipes move the badge over the wallpaper.
                compositingStrategy = CompositingStrategy.Offscreen
            }
            .semantics { contentDescription = label },
        shape = ContinuousCapsule,
        kind = IosGlass.CloseBox,
        clipForeground = false,
        onClick = onRemove,
    ) {
        // SBHomeScreenMaterialView draws the knockout over a legibility plate.
        Canvas(Modifier.matchParentSize()) {
            if (light) drawCircle(Color.White.copy(.42f))
            val bar = Size(12.5.dp.toPx(), 1.8.dp.toPx())
            val origin = center - Offset(bar.width, bar.height) / 2f
            val radius = CornerRadius(bar.height / 2f)
            drawRoundRect(Color(0xFF4D4D4D), origin, bar, radius, blendMode = BlendMode.ColorBurn)
            drawRoundRect(Color.Black.copy(if (light) .22f else .30f), origin, bar, radius)
        }
    }
}

private const val EditBarTop = 10f
private const val EditTargetHeight = 44f
private const val EditButtonHeight = 26f

/** The capture reserve is larger than the lens footprint. The first remove badge can sit
 * inside that reserve while every visible sample still lands above the moving workspace. */
internal fun iosEditSamplesWorkspace(metrics: Geometry): Boolean {
    val grid = metrics.iosMetrics ?: return true
    if (metrics.tablet) return true
    val height = EditButtonHeight * metrics.unit / metrics.density
    val lens = IosGlass.Search.optics(height, dark = true)
    val bottom = (EditBarTop + (EditTargetHeight + EditButtonHeight) * .5f) * metrics.unit
    // Allow the full deflection, three blur radii and two half-resolution texels.
    val reach = bottom + (lens.amount + 3f * lens.radius) * metrics.density + 4f
    return reach >= grid.firstIconTop - 10f * metrics.density
}

// Cover both touch targets and the 24 dp source padding used by nativeControlGlass.
internal fun iosEditCaptureHeight(metrics: Geometry) =
    ((EditBarTop + EditTargetHeight) * metrics.unit / metrics.density).dp + 24.dp

/** Keep the buttons at their final coordinates throughout the system bar animation. */
@Composable
internal fun IosEditOverlayBar(
    ui: Interactions,
    modifier: Modifier = Modifier,
    onAdd: (() -> Unit)? = ui::openWidgetPicker,
    onDone: () -> Unit = ui::homePressed,
) {
    val ink = LocalHomeInk.current
    if (!ui.home.overviewMotion.inline && ui.home.overviewMotion.drag == null) {
        ui.activity.SuppressStatusBarIcons()
        LifecycleStartEffect(Unit) {
            val window = ui.activity.window
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            val status = WindowInsetsCompat.Type.statusBars()
            val restore = window.decorView.rootWindowInsets?.isVisible(WindowInsets.Type.statusBars()) != false
            val behavior = controller.systemBarsBehavior
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(status)
            onStopOrDispose {
                controller.systemBarsBehavior = behavior
                if (restore) controller.show(status)
            }
        }
    }
    val metrics = ui.geometry
    val unit = metrics.unit / metrics.density
    val target = Modifier.size((64f * unit).dp, (EditTargetHeight * unit).dp)
    val button = Modifier.size((64f * unit).dp, (EditButtonHeight * unit).dp)
    Row(
        modifier = modifier.fillMaxWidth().padding(
            start = (25f * unit).dp, end = (25f * unit).dp, top = (EditBarTop * unit).dp,
        ),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onAdd == null) Spacer(target)
        else Box(target.clickable(interactionSource = null, indication = null, onClick = onAdd),
            contentAlignment = Alignment.Center) {
            IosDesktopGlass(button, ContinuousCapsule, IosGlass.Search, clipForeground = false) {
                SfIcon("plus", stringResource(R.string.ios_add_widget), size = (15f * unit).dp, tint = ink)
            }
        }
        Box(target.clickable(interactionSource = null, indication = null, onClick = onDone),
            contentAlignment = Alignment.Center) {
            IosDesktopGlass(button, ContinuousCapsule, IosGlass.Search, clipForeground = false) {
                SfIcon("checkmark", stringResource(R.string.ios_done), size = (15f * unit).dp, tint = ink)
            }
        }
    }
}

/** Authentic iOS red notification badge (`configureIconAccessoryConfiguration`: 26pt @ 64pt icon). */
@Composable
internal fun BoxScope.IosNotificationBadge(
    count: Int,
    iconSize: Dp,
    modifier: Modifier = Modifier,
) {
    val scale = (iconSize.value / 64f).coerceIn(0.65f, 1.15f)
    val diameter = (26f * scale).dp
    val offset = (11f * scale).dp
    val locale = androidx.compose.ui.text.intl.Locale.current.platformLocale
    val numberFormat = remember(locale) { java.text.NumberFormat.getIntegerInstance(locale) }
    val badgeText = if (count > 999) stringResource(R.string.ios_badge_overflow, numberFormat.format(999))
        else numberFormat.format(count)
    Box(
        modifier = Modifier
            .align(Alignment.TopEnd)
            .offset(x = offset, y = -offset)
            .then(modifier)
            .sizeIn(minWidth = diameter, minHeight = diameter)
            .background(Color(0xFFFF3B30), ContinuousCapsule)
            .padding(horizontal = (6f * scale).dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = badgeText,
            color = Color.White,
            fontSize = (16f * scale).sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
    }
}
