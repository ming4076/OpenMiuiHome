package com.miui.home.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.kyant.capsule.ContinuousCapsule
import com.kyant.shapes.RoundedRectangle
import com.miui.home.R
import com.miui.home.model.Catalog
import com.miui.home.model.HomeState
import com.miui.home.model.Item
import com.miui.home.model.MAX_STACK_WIDGETS
import com.miui.home.theme.ios.IosEditOverlayBar
import com.miui.home.theme.ios.IosEditRemoveBadge
import com.miui.home.theme.ios.IosStackEditor
import com.miui.home.theme.ios.IosStackRemovalDialog
import com.miui.home.widget.Weather
import java.time.LocalDateTime
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sign
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.SubtractSetCircleBottom
import top.yukonga.miuix.kmp.symbol.toImageVector

/** ExpandEdgeFadeConfig.forSize, in launcher coordinates. */
private enum class EdgeFade(
    val top: Float, val bottom: Float, val fade: Float,
    val minimum: Float, val decay: Float, val reach: Float = 1f,
) {
    Small(180f, 180f, 30f, .35f, 500f),
    Medium(230f, 170f, 40f, .55f, 800f),
    Large(250f, 200f, 40f, .55f, 1000f),
    ExtraLarge(310f, 130f, 50f, .45f, 1000f, .6f),
}

internal class StackViewport(metrics: Geometry, stack: Item, iconScale: Float, count: Int) {
    val editor = if (metrics.ios) IosStackEditor(metrics, stack) else null
    private val unit = metrics.unit
    private val effect = when (StackLayout.forItem(stack)) {
        StackLayout.FourByFour -> EdgeFade.ExtraLarge
        StackLayout.TwoByThree -> EdgeFade.Large
        StackLayout.TwoByTwo, StackLayout.FourByTwo -> EdgeFade.Medium
        else -> if (stack.spanX == 1 && stack.spanY == 2) EdgeFade.Medium else EdgeFade.Small
    }
    private val screen = metrics.size.height.toFloat()
    private val inset = metrics.desktopBounds(stack, metrics.showLabel(stack)).top - metrics.cellBounds(stack).top
    private val height = (stack.spanY - 1) * metrics.rowHeight + metrics.cellWidth * iconScale
    private val halfSlot = (height + inset) * .5f
    private val space = (screen - metrics.navigation - metrics.status - height).coerceAtLeast(0f)
    private val margin = minOf(unit, space / (193f + effect.bottom))
    private val first = metrics.status + 193f * margin
    private val lower = maxOf(screen / 2f, screen - maxOf(metrics.navigation.toFloat(), effect.bottom * margin))
    private val upper = minOf(screen / 2f, effect.top * margin)
    val step = editor?.step ?: (height + 20f * unit)
    val top = editor?.top ?: (first + inset)
    val maximum = if (editor == null) (first + count * step - lower).coerceAtLeast(0f)
        else (count - 1) * step

    fun initialScroll(index: Int): Float = if (editor != null) index * step
        else (first + step * index + halfSlot - screen * .5f).coerceIn(0f, maximum)

    // Only the portion beyond the viewport contributes depth. The leading
    // edge stays visible while the remaining cards recede behind it.
    fun overflow(position: Float): Float {
        if (editor != null) return 0f
        val center = first + position + halfSlot
        return (center - center.coerceIn(upper, lower)) / unit
    }

    fun depth(edge: Float): Float {
        val distance = abs(edge)
        val remaining = 1f - (distance / effect.fade).coerceAtMost(1f)
        return 1.5f * distance * (1f - remaining * remaining * remaining)
    }

    fun scale(depth: Float) = effect.minimum + (1f - effect.minimum) * exp(-depth / effect.decay)

    fun shift(edge: Float): Float {
        val reach = effect.fade * effect.reach
        val visible = reach * (1f - exp(-abs(edge) / reach))
        return (sign(edge) * visible - edge) * unit
    }
}

@Composable
internal fun ExpandedStack(
    ui: Interactions, panel: StackPanel, state: HomeState, catalog: Catalog,
    now: LocalDateTime, weather: Weather?,
) {
    val base = LocalViewConfiguration.current
    val unit = ui.geometry.unit
    val config = remember(base, unit) {
        object : ViewConfiguration by base {
            override val touchSlop = 18f * unit
        }
    }
    CompositionLocalProvider(LocalViewConfiguration provides config) {
        StackContent(ui, panel, state, catalog, now, weather)
    }
}

@Composable
private fun StackContent(
    ui: Interactions, panel: StackPanel, state: HomeState, catalog: Catalog,
    now: LocalDateTime, weather: Weather?,
) {
    val stack = state.workspace.items.firstOrNull { it.id == panel.id && it.isStack }
    val members = state.workspace.children(panel.id)
    if (stack == null || members.isEmpty()) {
        SideEffect { if (ui.stackPanel === panel) ui.stackPanel = null }
        return
    }
    val front = state.stackTop(panel.id, members) ?: return
    val metrics = ui.geometry
    val density = metrics.density
    val origin = metrics.mirrorIosBounds(metrics.slotBounds(stack, ui.editing))
    val bounds = metrics.slotBounds(stack, false)
    val width = (bounds.width / density).dp
    val height = (bounds.height / density).dp
    val canvas = metrics.size
    val viewport = remember(metrics, stack, state.iconScale, members.size) {
        StackViewport(metrics, stack, state.iconScale, members.size)
    }
    val editor = viewport.editor
    val step = viewport.step
    val maximum = viewport.maximum
    var scroll by remember(panel, if (editor != null) step else null) {
        mutableFloatStateOf(viewport.initialScroll(members.indexOf(front)))
    }
    LaunchedEffect(maximum) { scroll = scroll.coerceIn(0f, maximum) }
    var removing by remember(panel) { mutableStateOf<Item?>(null) }
    DisposableEffect(panel, state.layoutKey) {
        val mode = state.layoutKey
        onDispose {
            if (panel.editing) ui.home.edit { active ->
                if (active.layoutKey == mode) active.copy(workspace = active.workspace.finishStackEdit(panel.id)) else active
            }
        }
    }
    val scroller = rememberScrollableState { delta ->
        val previous = scroll
        scroll = (scroll + delta).coerceIn(0f, maximum)
        scroll - previous
    }
    LaunchedEffect(panel, panel.closing) {
        val closing = panel.closing
        panel.play(state.durationScale, metrics.ios)
        if (closing && ui.stackPanel === panel) ui.stackPanel = null
    }
    var dragging by remember(panel) { mutableStateOf<Long?>(null) }
    var offset by remember(panel) { mutableStateOf(Offset.Zero) }
    var rank by remember(panel) { mutableIntStateOf(0) }
    val active = dragging
    val order = remember(members, active, rank) {
        if (active == null) members else members.toMutableList().apply {
            val from = indexOfFirst { it.id == active }
            if (from >= 0) add(rank.coerceIn(indices), removeAt(from))
        }
    }
    val snap = remember(editor, members.size) { editor?.snapping(members.lastIndex) { scroll } }
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = panel.frame.background }
        .background(Color.Black.copy(if (editor != null) .1728f else .10f)))
    val cards: @Composable BoxScope.() -> Unit = {
        for (member in members) key(member.id) {
            val index = members.indexOf(member)
            val current = member.id == front.id
            val pickup = panel.captured[member.id]
            val moving = active == member.id
            val lift by animateFloatAsState(if (moving) 1.09f else 1f, spring(.85f, 480f), label = "Stack pickup")
            val position by animateFloatAsState(order.indexOf(member).toFloat(), spring(.85f, 420f), label = "Stack slot")
            // Distant cards must sit behind their nearer neighbour. Only
            // invalidate the layout when a card actually crosses an edge.
            val depthOrder by remember(viewport, member.id, panel, index, members.size) {
                derivedStateOf {
                    val edge = viewport.overflow(position * step - scroll)
                    val slot = position.roundToInt()
                    when {
                        edge > 0f -> -1f - slot
                        edge < 0f -> (slot - members.size).toFloat()
                        else -> 0f
                    }
                }
            }
            val elevation = when {
                moving -> 2f
                depthOrder < 0f -> depthOrder
                current -> 1f
                else -> 0f
            }
            Box(Modifier.align(Alignment.TopCenter).size(width, height).zIndex(elevation).graphicsLayer {
                val frame = panel.frame
                val row = if (moving) index.toFloat() else position
                val startY = origin.center.y - bounds.height / 2f
                val location = row * step - scroll
                val edge = if (moving) 0f else viewport.overflow(location)
                val depth = viewport.depth(edge)
                val targetY = viewport.top + location + viewport.shift(edge)
                val targetScale = editor?.scale ?: viewport.scale(depth)
                val targetAlpha = (1f - depth / 1300f).coerceIn(0f, 1f)
                translationX = (editor?.leftShift ?: 0f) * frame.horizontal +
                    (origin.center.x - canvas.width / 2f) * (1f - frame.horizontal) +
                    (pickup?.x ?: 0f) * (frame.captured - frame.horizontal)
                translationY = startY + (targetY - startY) * frame.vertical +
                    (pickup?.y ?: 0f) * (frame.captured - frame.vertical)
                if (moving) {
                    translationX += offset.x
                    translationY += offset.y
                }
                val rest = if (current) 1f else .82f
                val held = frame.captured - frame.style
                val collapsed = rest * (1f - frame.style) + ((pickup?.scale ?: rest) - rest) * held
                scaleX = lift * (frame.style * targetScale + origin.width / bounds.width * collapsed)
                scaleY = scaleX
                rotationZ = (pickup?.tilt ?: 0f) * held
                val restAlpha = if (current) 1f else 0f
                alpha = restAlpha * (1f - frame.captured) + (pickup?.opacity ?: restAlpha) *
                    (frame.captured - frame.opacity) + targetAlpha * frame.opacity
                val sigma = (pickup?.blurSigma ?: 0f) * (frame.captured - frame.blur) +
                    (depth * .03f).coerceAtMost(100f) * frame.blur
                if (alpha > 0f) stackBlur(sigma, metrics.unit)
            }) {
                Box(Modifier.fillMaxSize().clip(RoundedRectangle(workspaceRadius(stack, width, height)))) {
                    StackWidgetContent(ui, member, width, height, now, weather)
                }
                if (panel.editing) {
                    val up = stringResource(R.string.move_up)
                    val down = stringResource(R.string.move_down)
                    fun reorder(to: Int) {
                        ui.home.layout { it.reorderStack(panel.id, member.id, to) }
                    }
                    Box(Modifier.fillMaxSize().clickable(interactionSource = null, indication = null) {}
                        .semantics {
                            customActions = buildList {
                                if (index > 0) add(CustomAccessibilityAction(up) { reorder(index - 1); true })
                                if (index < members.lastIndex) add(CustomAccessibilityAction(down) { reorder(index + 1); true })
                            }
                        }.pointerInput(member.id, index, step, members.size) {
                            try {
                                detectDragGesturesAfterLongPress(
                                    onDragStart = {
                                        offset = Offset.Zero
                                        rank = index
                                        dragging = member.id
                                        ui.haptic()
                                    },
                                    onDragEnd = {
                                        if (rank != index) reorder(rank)
                                        dragging = null
                                    },
                                    onDragCancel = { dragging = null },
                                ) { change, amount ->
                                    change.consume()
                                    offset += amount
                                    val next = (index + offset.y / step).roundToInt().coerceIn(members.indices)
                                    if (next != rank) ui.haptic()
                                    rank = next
                                }
                            } finally {
                                if (dragging == member.id) dragging = null
                            }
                        })
                    val name = widgetTitle(member, catalog)
                    val label = stringResource(R.string.stack_remove_member, name)
                    if (editor != null) {
                        IosEditRemoveBadge(Modifier.align(Alignment.TopStart).offset((-10).dp, (-10).dp), label) {
                            removing = member
                        }
                    } else Box(Modifier.align(Alignment.TopEnd).offset(15.dp, (-12.5).dp).size(40.dp)
                        .semantics { contentDescription = label }
                        .clickable(interactionSource = null, indication = null) { removing = member },
                        contentAlignment = Alignment.Center) {
                        Illustration("widget_stack_expand_remove_icon.webp", Modifier.fillMaxSize()) {
                            Box(Modifier.size(21.dp).background(Color.White, ContinuousCapsule)
                                .padding(1.5.dp).background(Color(0xFFFF3B30), ContinuousCapsule),
                                contentAlignment = Alignment.Center) {
                                Icon(MiuixIcons.Symbol.SubtractSetCircleBottom.toImageVector(), null,
                                    Modifier.requiredSize(26.dp), tint = Color.White)
                            }
                        }
                    }
                }
            }
        }
    }
    Box(
        Modifier.fillMaxSize().clickable(interactionSource = null, indication = null, onClick = panel::close)
            .scrollable(scroller, Orientation.Vertical, enabled = active == null, reverseDirection = true,
                flingBehavior = snap),
        contentAlignment = if (editor != null) AbsoluteAlignment.TopLeft else Alignment.TopStart,
    ) {
        if (editor != null) editor.Surface(panel, members.size, { scroll }, cards)
        else cards()
    }
    if (panel.editing && active == null) StackActions(ui, stack, members.size, panel)
    val candidate = members.firstOrNull { it.id == removing?.id }
    val name = candidate?.let { widgetTitle(it, catalog) }.orEmpty()
    fun remove() {
        if (candidate != null) ui.home.layout { it.removeStackMember(panel.id, candidate.id) }
        removing = null
    }
    if (editor != null) {
        IosStackRemovalDialog(candidate != null, name, { removing = null }, ::remove)
        return
    }
    GlassDialog(onDismissRequest = { removing = null }, show = candidate != null,
        backdrop = LocalPanelBackdrop.current, title = stringResource(R.string.stack_remove_title, name)) {
        Text(stringResource(R.string.stack_remove_summary), Modifier.fillMaxWidth().padding(bottom = 20.dp),
            fontSize = 15.sp, textAlign = TextAlign.Center)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GlassDialogButton({ removing = null }, Modifier.weight(1f)) { Text(stringResource(R.string.cancel)) }
            GlassDialogButton(::remove, Modifier.weight(1f), role = GlassDialogButtonRole.Primary) {
                Text(stringResource(R.string.remove))
            }
        }
    }
}

@Composable
private fun StackActions(ui: Interactions, stack: Item, count: Int, panel: StackPanel) {
    fun addWidget() {
        if (!ui.activity.assistantWidgets.openStackPicker(stack)) ui.home.toast(R.string.not_available)
    }
    if (ui.geometry.ios) {
        IosEditOverlayBar(ui, Modifier.graphicsLayer { alpha = panel.frame.background },
            onAdd = if (count < MAX_STACK_WIDGETS) ::addWidget else null, onDone = panel::close)
        return
    }
    Row(Modifier.fillMaxWidth().systemBarsPadding().padding(horizontal = 27.dp, vertical = 8.dp)
        .graphicsLayer { alpha = (panel.frame.background * 2f).coerceIn(0f, 1f) },
        verticalAlignment = Alignment.CenterVertically) {
        if (count < MAX_STACK_WIDGETS) {
            Glass(Modifier.size(78.dp, 34.dp).clickable(onClick = ::addWidget), radius = 18.dp, shape = ContinuousCapsule) {
                Icon(MiuixIcons.Symbol.Add.toImageVector(), stringResource(R.string.show_widgets),
                    Modifier.align(Alignment.Center).size(24.dp), tint = LocalHomeInk.current)
            }
        }
        Spacer(Modifier.weight(1f))
        Text(stringResource(R.string.done), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium,
            modifier = Modifier.background(Color(0xFF0089FF), ContinuousCapsule).clickable(onClick = panel::close)
                .padding(horizontal = 24.dp, vertical = 7.dp))
    }
}
