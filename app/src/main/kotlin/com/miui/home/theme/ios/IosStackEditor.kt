package com.miui.home.theme.ios

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.kyant.capsule.ContinuousRoundedRectangle
import com.miui.home.R
import com.miui.home.model.Item
import com.miui.home.recents.SpringMotion
import com.miui.home.ui.Geometry
import com.miui.home.ui.StackFrame
import com.miui.home.ui.StackPanel
import io.github.neoruaa.glasmio.glass.LocalGlassBackdrop
import io.github.neoruaa.glasmio.ui.GlasmioAlertButtonLayout
import io.github.neoruaa.glasmio.ui.GlasmioAlertButtonRole
import io.github.neoruaa.glasmio.ui.GlasmioAlertButtonSpec
import io.github.neoruaa.glasmio.ui.GlasmioAlertDialog
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

internal const val IOS_STACK_ZOOM_DURATION = .475f
private val editorSpring = SpringMotion(1.0, .35)

internal fun iosStackEditorFrame(origin: StackFrame, time: Float, closing: Boolean): StackFrame {
    val progress = if (time >= IOS_STACK_ZOOM_DURATION) 1f else editorSpring.progress(time)
    val amount = if (closing) origin.style * (1f - progress) else progress
    return StackFrame(amount, amount, amount, amount, amount, amount, if (closing) amount else 1f)
}

/** SBHStackConfigurationViewController snaps the projected scroll offset to a widget center.
 * A release at 0.05 pt/ms or faster advances even if deceleration stayed in the same slot. */
internal fun iosStackEditorTarget(offset: Float, velocity: Float, step: Float, unit: Float, last: Int): Int {
    if (last <= 0 || step <= 0f || !offset.isFinite() || !velocity.isFinite() || !step.isFinite()) return 0
    val current = (offset / step).roundToInt()
    val projected = ((offset + velocity * .099f) / step).roundToInt()
    val advance = if (projected == current && abs(velocity) >= 50f * unit.coerceAtLeast(0f)) sign(velocity).toInt() else 0
    return (projected + advance).coerceIn(0, last)
}

internal class IosStackEditor(private val metrics: Geometry, stack: Item) {
    private val unit = metrics.unit
    private val pad = metrics.tablet
    private val source = metrics.mirrorIosBounds(metrics.desktopBounds(stack, false))
    private val desktop = requireNotNull(metrics.iosMetrics)
    private val medium = stack.spanX == 4 && stack.spanY <= 2
    private val large = stack.spanX >= 4 || stack.spanY >= 4
    val scale = when {
        pad -> 1f
        stack.spanX > 4 -> .88f
        medium -> .86f
        large -> .82f
        else -> 1f
    }
    private val gap = if (pad) desktop.cellWidth - desktop.widgetSide else desktop.rowHeight - desktop.iconSize
    val step = ((source.height + gap) * scale).coerceAtLeast(1f)
    private val outset = when {
        !pad -> 0f
        stack.spanX == 1 && stack.spanY == 1 -> 15f * unit
        stack.spanX == 2 && stack.spanY == 1 -> 23f * unit
        else -> 38f * unit
    }
    private val width = metrics.size.width.toFloat()
    private val height = metrics.size.height.toFloat()
    private val phoneSide = minOf(width, height) * .744f
    private val padWidth = maxOf(desktop.cellWidth + desktop.widgetSide, source.width) + 4f * outset
    private val reference = if (pad) padWidth * .744f else phoneSide
    private val apertureWidth = maxOf(reference, source.width * scale + 2f * outset).coerceAtMost(width)
    private val apertureHeight = maxOf(reference, source.height * scale + 2f * outset).coerceAtMost(height)
    private val centerX = if (pad) source.center.x.coerceIn(apertureWidth * .5f, width - apertureWidth * .5f) else width * .5f
    private val centerY = if (pad) {
        val half = minOf(padWidth * 1.7f, height) * .5f
        source.center.y.coerceIn(half, height - half)
    } else height * .5f
    val top = centerY - source.height * .5f
    val leftShift = centerX - width * .5f
    private val aperture = Rect(centerX - apertureWidth * .5f, centerY - apertureHeight * .5f,
        centerX + apertureWidth * .5f, centerY + apertureHeight * .5f)

    fun snapping(last: Int, position: () -> Float) = object : FlingBehavior {
        override suspend fun ScrollScope.performFling(initialVelocity: Float): Float {
            val start = position()
            val index = iosStackEditorTarget(start, initialVelocity, step, unit, last)
            animate(start, index * step, initialVelocity, spring(1f, 39.47842f / (.36f * .36f))) { value, _ ->
                scrollBy(value - position())
            }
            return 0f
        }
    }

    @Composable
    fun Surface(
        panel: StackPanel,
        count: Int,
        position: () -> Float,
        content: @Composable BoxScope.() -> Unit,
    ) {
        val progress = panel.frame.style.coerceIn(0f, 1f)
        val frame = lerp(source, aperture, progress)
        val density = metrics.density
        val radius = desktop.padWidgetCornerRadius ?: (minOf(source.width, source.height) * IOS_WIDGET_CORNER_RATIO)
        val concentric = (radius * scale + (aperture.width - source.width * scale) * .5f).coerceAtLeast(0f)
        val shape = ContinuousRoundedRectangle((((radius + (concentric - radius) * progress) / density).coerceAtLeast(0f)).dp)
        val offset = IntOffset(frame.left.roundToInt(), frame.top.roundToInt())
        IosDesktopGlass(
            Modifier.absoluteOffset { offset }.size((frame.width / density).dp, (frame.height / density).dp),
            shape, IosGlass.Widget,
        ) {
            Box(Modifier.fillMaxSize().clip(shape)) {
                Box(Modifier.wrapContentSize(AbsoluteAlignment.TopLeft, unbounded = true)
                    .absoluteOffset { -offset }
                    .requiredSize((width / density).dp, (height / density).dp), content = content)
            }
        }
        if (count > 1) {
            val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
            val margin = (if (pad) 14f else if (medium || large) 17f else 10f) * unit
            val indicator = if (rtl) aperture.left - margin else aperture.right + margin
            val selected by remember(count, position) { derivedStateOf { (position() / step).roundToInt().coerceIn(0, count - 1) } }
            val dotPx = 8f * unit
            val dotDp = (dotPx / density).dp
            IosStackDots(count, selected, Modifier.absoluteOffset {
                IntOffset((indicator.coerceIn(dotPx, (width - dotPx).coerceAtLeast(dotPx)) - dotPx * .5f).roundToInt(),
                    (centerY - (count * 2f - 1f) * dotPx * .5f).roundToInt())
            }.graphicsLayer { alpha = panel.frame.opacity }, diameter = dotDp, gap = dotDp)
        }
    }
}

@Composable
internal fun IosStackRemovalDialog(visible: Boolean, name: String, cancel: () -> Unit, remove: () -> Unit) {
    GlasmioAlertDialog(
        visible = visible,
        onDismissRequest = cancel,
        title = stringResource(R.string.stack_remove_title, name),
        message = stringResource(R.string.stack_remove_summary),
        backdrop = LocalGlassBackdrop.current,
        buttonLayout = GlasmioAlertButtonLayout.Stacked,
        buttons = listOf(
            GlasmioAlertButtonSpec(stringResource(R.string.remove), remove, GlasmioAlertButtonRole.Destructive),
            GlasmioAlertButtonSpec(stringResource(R.string.cancel), cancel, GlasmioAlertButtonRole.Cancel),
        ),
    )
}
