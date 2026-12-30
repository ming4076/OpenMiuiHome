package com.miui.home.theme.ios

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.kyant.capsule.ContinuousRoundedRectangle
import com.miui.home.R
import com.miui.home.model.Item
import com.miui.home.ui.Interactions
import com.miui.home.ui.StackWidgetContent
import com.miui.home.ui.at
import com.miui.home.ui.workspaceRadius
import com.miui.home.widget.Weather
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

/**
 * Pure iOS 27.2 `SBHWidgetStackViewController._updateWidgetViewsWithAnimationUpdateMode:` scale law:
 * - Minimum travel scale: `1.0 - 46.0 / widthPt` (`0x1f8788938`)
 * - Linear interpolation by normalized vertical travel distance `abs(dy) / heightPt` (`0x1f8788c9c`)
 * - Tracking appearance inset: `1.0 - 6.0 / widthPt` (`0x1f8788994`, `0x1f8788cc0`)
 */
internal fun iosStackWidgetScale(
    widgetWidthDp: Float,
    widgetHeightDp: Float,
    distanceFromCenterDp: Float,
    tracking: Boolean,
): Float {
    val safeWidth = widgetWidthDp.coerceAtLeast(60f)
    val safeHeight = widgetHeightDp.coerceAtLeast(1f)
    val minScale = (1f - 46f / safeWidth).coerceIn(0.55f, 0.96f)
    val norm = (abs(distanceFromCenterDp) / safeHeight).coerceIn(0f, 1f)
    val baseScale = (1f + (minScale - 1f) * norm).coerceIn(minScale, 1f)
    val trackingInset = if (tracking) (1f - 6f / safeWidth).coerceIn(0.90f, 1f) else 1f
    return baseScale * trackingInset
}

internal fun iosStackStep(offset: Float, velocity: Float, height: Float, unit: Float): Int {
    if (height <= 0f) return 0
    val projected = offset + velocity * .099f
    return when {
        abs(velocity) >= 750f * unit && abs(offset) >= 12f * unit -> -velocity.sign.toInt()
        abs(projected) >= height * .5f -> -projected.sign.toInt()
        else -> 0
    }
}

/** Keep the selected data source and the in-flight card position in the same coordinate space. */
internal class IosStackPosition(private val ids: List<Long>, initial: Long) {
    init {
        require(ids.isNotEmpty()) { "Stack position requires at least one widget id" }
    }
    var selected by androidx.compose.runtime.mutableLongStateOf(initial.takeIf { it in ids } ?: ids.first())
        private set
    var offset by mutableFloatStateOf(0f)
    val index get() = ids.indexOf(selected).coerceAtLeast(0)

    fun sync(id: Long) {
        if (id in ids && id != selected) selected = id
    }

    fun select(step: Int, height: Float): Long {
        selected = ids[(index + step).mod(ids.size)]
        offset += step * height
        return selected
    }
}

@Composable
internal fun IosWidgetStack(
    ui: Interactions,
    stack: Item,
    front: Item,
    width: Dp,
    height: Dp,
    now: LocalDateTime,
    weather: Weather?,
    modifier: Modifier,
) {
    val members = ui.launcherState.workspace.children(stack.id)
    if (ui.stackPanel?.id == stack.id) return
    if (members.isEmpty()) return
    val radius = workspaceRadius(stack, width, height)
    val shape = remember(radius) { ContinuousRoundedRectangle(radius) }
    if (members.size == 1) {
        Box(Modifier.at(ui.geometry.cellBounds(stack), ui.geometry)) {
            IosDesktopGlass(
                modifier = modifier,
                shape = shape,
                kind = IosGlass.Widget,
            ) {
                Box(Modifier.fillMaxSize().clip(shape)) {
                    StackWidgetContent(ui, members.first(), width, height, now, weather)
                }
            }
        }
        return
    }

    val ids = remember(members) { members.map { it.id } }
    val cardHeightPx = (height.value * ui.geometry.density).coerceAtLeast(1f)
    val unit = ui.geometry.unit
    val position = remember(stack.id, ids, cardHeightPx) { IosStackPosition(ids, front.id) }
    val activeIndex = position.index
    val scope = rememberCoroutineScope()
    var scrollJob by remember(position) { mutableStateOf<Job?>(null) }
    var tracking by remember(position) { mutableStateOf(false) }
    LaunchedEffect(front.id, position) {
        if (!tracking && scrollJob?.isActive != true && abs(position.offset) < 0.5f) {
            position.sync(front.id)
        }
    }
    var pageControlVisible by remember(stack.id) { mutableStateOf(false) }
    var hideJob by remember(stack.id) { mutableStateOf<Job?>(null) }
    DisposableEffect(position) {
        onDispose {
            scrollJob?.cancel()
            hideJob?.cancel()
        }
    }

    fun flashPageControl() {
        pageControlVisible = true
        hideJob?.cancel()
        hideJob = scope.launch {
            // Exact iOS 27.2 `_restartPageControlTimer`: 0.8 seconds
            delay(800L)
            if (!tracking) pageControlVisible = false
        }
    }

    val pageActive = ui.activePage == stack.cell.screen
    LaunchedEffect(pageActive, position) {
        if (pageActive) flashPageControl()
    }

    fun commitStep(step: Int, velocityY: Float) {
        scrollJob?.cancel()
        // SBHWidgetStackViewController chooses the target at drag end. Rebase the old
        // card at the same screen position so a new gesture can interrupt deceleration.
        if (step != 0) {
            val nextId = position.select(step, cardHeightPx)
            ui.home.edit { it.selectStackWidget(stack.id, nextId) }
        }
        scrollJob = scope.launch {
            val remaining = position.offset
            animate(
                initialValue = remaining,
                targetValue = 0f,
                initialVelocity = velocityY,
                animationSpec = spring(dampingRatio = .88f, stiffness = 420f),
            ) { value, _ -> position.offset = value.coerceIn(minOf(remaining, 0f), maxOf(remaining, 0f)) }
            position.offset = 0f
            flashPageControl()
        }
    }

    val dragModifier = Modifier.pointerInput(position, ui.editing, ui.menu?.id, unit) {
        if (ui.editing || ui.menu != null) return@pointerInput
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (ui.inModal || ui.showingDrawer || ui.folderId != null) return@awaitEachGesture
            val tracker = VelocityTracker()
            tracker.addPosition(down.uptimeMillis, down.position)
            val slop = 14f * unit
            var started = false
            var startY = down.position.y
            var released = false
            try {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val touch = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (touch.isConsumed || event.changes.size > 1) break
                    tracker.addPosition(touch.uptimeMillis, touch.position)
                    val dx = touch.position.x - down.position.x
                    val dy = touch.position.y - down.position.y
                    if (!started) {
                        if (!touch.pressed || abs(dx) > maxOf(abs(dy), viewConfiguration.touchSlop)) break
                        if (abs(dy) >= slop) {
                            started = true
                            tracking = true
                            pageControlVisible = true
                            hideJob?.cancel()
                            scrollJob?.cancel()
                            startY = down.position.y + slop * dy.sign - position.offset
                        } else {
                            continue
                        }
                    }
                    touch.consume()
                    val nextOffset = (touch.position.y - startY).coerceIn(-cardHeightPx, cardHeightPx)
                    position.offset = nextOffset
                    if (!touch.pressed) {
                        val vy = tracker.calculateVelocity().y
                        val step = iosStackStep(nextOffset, vy, cardHeightPx, unit)
                        tracking = false
                        released = true
                        commitStep(step, vy)
                        break
                    }
                }
            } finally {
                if (started && !released) {
                    tracking = false
                    commitStep(0, 0f)
                }
            }
        }
    }

    val nextAction = stringResource(R.string.next_widget)
    val prevAction = stringResource(R.string.previous_widget)
    val expandAction = stringResource(R.string.expand_stack)
    val pageControlAlpha by animateFloatAsState(
        targetValue = if (pageControlVisible || ui.editing) 1f else 0f,
        animationSpec = tween(durationMillis = if (pageControlVisible) 180 else 280),
        label = "iOS stack page control alpha",
    )

    val showNeighbor by remember(position) {
        derivedStateOf { abs(position.offset) > .5f }
    }
    val neighborStep by remember(position) {
        derivedStateOf { if (position.offset < 0f) 1 else -1 }
    }
    val neighborIndex = (activeIndex + neighborStep).mod(ids.size)
    val density = ui.geometry.density

    val cell = ui.geometry.cellBounds(stack)
    Box(
        modifier = Modifier
            .at(cell, ui.geometry)
            .zIndex(if (tracking) 2f else 0.01f)
            .then(dragModifier)
            .semantics {
                customActions = listOf(
                    CustomAccessibilityAction(nextAction) { commitStep(1, 0f); true },
                    CustomAccessibilityAction(prevAction) { commitStep(-1, 0f); true },
                    CustomAccessibilityAction(expandAction) { ui.showStack(stack, true); true },
                )
            },
    ) {
        Box(modifier) {
            IosDesktopGlass(
                modifier = Modifier.fillMaxSize(),
                shape = shape,
                kind = IosGlass.Widget,
            ) {
                Box(Modifier.fillMaxSize().clip(shape)) {
                    if (showNeighbor) {
                        val neighbor = members[neighborIndex]
                        key(neighbor.id) {
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        val off = position.offset
                                        val step = if (off < 0f) 1 else -1
                                        val centerOff = off + step * cardHeightPx
                                        val s = iosStackWidgetScale(
                                            widgetWidthDp = width.value,
                                            widgetHeightDp = height.value,
                                            distanceFromCenterDp = centerOff / density,
                                            tracking = tracking,
                                        )
                                        val travelFrac = (abs(off) / cardHeightPx).coerceIn(0f, 1f)
                                        translationY = centerOff
                                        scaleX = s
                                        scaleY = s
                                        alpha = 0.75f + 0.25f * travelFrac
                                    }
                                    .clip(shape),
                            ) {
                                StackWidgetContent(ui, neighbor, width, height, now, weather, visible = true)
                            }
                        }
                    }

                    val current = members[activeIndex]
                    key(current.id) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    val off = position.offset
                                    val s = iosStackWidgetScale(
                                        widgetWidthDp = width.value,
                                        widgetHeightDp = height.value,
                                        distanceFromCenterDp = off / density,
                                        tracking = tracking,
                                    )
                                    val travelFrac = (abs(off) / cardHeightPx).coerceIn(0f, 1f)
                                    translationY = off
                                    scaleX = s
                                    scaleY = s
                                    alpha = 1f - 0.25f * travelFrac
                                }
                                .clip(shape),
                        ) {
                            StackWidgetContent(ui, current, width, height, now, weather, visible = true)
                        }
                    }
                }
            }
        }

        // Trailing vertical iOS 27.2 Smart Stack indicator: bare floating vertical dots with no
        // glass capsule (`SBHWidgetStackViewController._updatePageControl`), placed outside
        // `captureWidget` so it is never clipped to the widget silhouette.
        if (pageControlAlpha > 0.01f) {
            val metrics = ui.geometry
            val widgetRect = metrics.desktopBounds(stack, metrics.showLabel(stack)).translate(-cell.topLeft)
            val dotSize = 5.5.dp
            val dotGap = 5.dp
            val visibleCount = members.size.coerceAtMost(8)
            val columnHeightPx = (visibleCount * dotSize.value + (visibleCount - 1) * dotGap.value) * density
            val columnWidthPx = dotSize.value * density
            val indicatorCenterX = minOf(
                widgetRect.right + 7f * density,
                metrics.size.width - cell.left - columnWidthPx * 0.5f - 4f * density,
            )
            IosStackDots(visibleCount, activeIndex.coerceIn(0, visibleCount - 1), Modifier.offset {
                IntOffset(
                    (indicatorCenterX - columnWidthPx * 0.5f).roundToInt(),
                    (widgetRect.center.y - columnHeightPx * 0.5f).roundToInt(),
                )
            }.graphicsLayer { alpha = pageControlAlpha }, dotSize, dotGap)
        }
    }
}

@Composable
internal fun IosStackDots(count: Int, active: Int, modifier: Modifier, diameter: Dp, gap: Dp) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(gap), horizontalAlignment = Alignment.CenterHorizontally) {
        repeat(count) { index ->
            val selected = index == active
            Box(Modifier.size(diameter)
                .shadow(if (selected) 2.dp else 1.dp, CircleShape, clip = false)
                .background(Color.White.copy(alpha = if (selected) 1f else .44f), CircleShape))
        }
    }
}
