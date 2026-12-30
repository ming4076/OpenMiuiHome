package com.miui.home.theme.ios

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.GraphicsLayerScope
import com.miui.home.model.Item
import com.miui.home.recents.SpringMotion
import com.miui.home.ui.Geometry
import kotlin.math.max
import kotlin.math.roundToLong

// CSCoverSheetFlyInSettings and SBCoverSheetIconFlyInAnimator, phone layout.
private const val SPREAD_RESPONSE = .36
private const val START_Z = 10000f
private const val PERSPECTIVE = -.000196767116f
private const val MAX_DISTANCE = 366f
private val spreadSpring = SpringMotion(1.0, SPREAD_RESPONSE)
private val dockSpring = SpringMotion(.74, .547826087)

internal fun iosUnlockResponse(distance: Float): Double {
    val radius = (distance / MAX_DISTANCE).coerceIn(0f, 1f).toDouble()
    return .42 + radius * radius * radius / 1.4
}

/** The icon list has a sublayer perspective. The dock and its page control are siblings. */
internal class IosUnlockProjection(metrics: Geometry, items: List<Item>, rtl: Boolean) {
    private val unit = metrics.unit.coerceAtLeast(.01f)
    private val perspectiveCenter = Offset(metrics.size.width * .5f, metrics.size.height * .5f)
    private val spreadCenter = perspectiveCenter - Offset(0f, 16f * unit)
    private val dockTravel = metrics.iosMetrics?.let {
        if (metrics.tablet) metrics.size.height - it.dockRect.top else it.dockRect.height + it.dockRect.left
    } ?: 0f
    private val targets = HashMap<Long, Target>(items.size)
    val durationMillis: Long

    private class Target(
        val delta: Offset,
        val iconOffsetY: Float,
        val spring: SpringMotion,
    ) {
        var scale by mutableFloatStateOf(0f)
        var x by mutableFloatStateOf(0f)
        var y by mutableFloatStateOf(0f)
    }

    init {
        var longest = 0.0
        for (item in items) {
            if (!item.onDesktop) continue
            val center = metrics.desktopBounds(item, metrics.showLabel(item)).center
            val x = if (rtl) metrics.size.width - center.x else center.x
            val delta = Offset(x, center.y) - spreadCenter
            val response = iosUnlockResponse(delta.getDistance() / unit)
            longest = max(longest, response)
            // Android's user-present callback supplies no release velocity.
            targets[item.id] = Target(delta, center.y - metrics.cellBounds(item).center.y, SpringMotion(.82, response))
        }
        durationMillis = (max(1.05, longest * 1.65) * 1000).roundToLong()
    }

    var blur by mutableFloatStateOf(6f)
        private set
    var dockOffset by mutableFloatStateOf(dockTravel * 4f)
        private set

    /** Calculate a single transform per item for both its icon and caption. */
    fun update(seconds: Float) {
        val remaining = 1f - spreadSpring.progress(seconds)
        val spread = 1f + .7f * remaining
        blur = 6f * remaining
        dockOffset = dockTravel * 4f * (1f - dockSpring.progress(seconds))
        for (target in targets.values) {
            val z = START_Z * (1f - target.spring.progress(seconds))
            val w = 1f + PERSPECTIVE * z
            if (w <= 1f / 80f) {
                target.scale = 0f
                continue
            }
            val scale = 1f / w
            val move = scale * spread - 1f
            target.scale = scale
            target.x = target.delta.x * move
            target.y = target.delta.y * move - 16f * unit * (scale - 1f)
        }
    }

    internal fun scale(id: Long) = targets[id]?.scale ?: 1f

    fun project(layer: GraphicsLayerScope, id: Long, centerOffsetY: Float) {
        val target = targets[id] ?: return
        val scale = target.scale
        if (scale <= 0f) {
            layer.alpha = 0f
            return
        }
        layer.translationX = target.x
        layer.translationY = target.y + (centerOffsetY - target.iconOffsetY) * (scale - 1f)
        layer.scaleX *= scale
        layer.scaleY *= scale
    }
}
