package com.miui.home.theme.ios

import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import com.miui.home.recents.RecentLayout
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sign
import kotlin.math.sqrt

/**
 * SBDeckSwitcherModifier tracks a point on the foremost card under the finger.
 * Coordinates here increase towards older tasks, including in a mirrored layout.
 */
internal class IosDeckDrag(
    private val layout: RecentLayout,
    private val last: Int,
    private val start: Float,
    downX: Float,
    firstX: Float,
    timeMillis: Long,
) {
    private val maxPage = last.coerceAtLeast(0)
    private val width = layout.width.coerceAtLeast(1f)
    private val count = maxPage + 1
    private val originX = downX + (firstX - downX).coerceIn(-10f * layout.unit.coerceAtLeast(.01f), 10f * layout.unit.coerceAtLeast(.01f))
    private val initialOffset = rubberBand(start + (firstX - originX) / width)
    private var index = frontCard(start, firstX)
    private var anchorX = originX
    private var anchorPage = start
    private var anchorInput = initialOffset
    private var previousPage = start
    private var sampleTime = timeMillis
    private var samplePage = start
    private var previousTime = timeMillis
    private var previousOffset = start
    var direction = 0f
        private set

    private fun rubberBand(page: Float): Float {
        val bound = page.coerceIn(0f, maxPage.toFloat())
        val excess = page - bound
        return if (excess == 0f) page else bound + sign(excess) * iosRubberBand(abs(excess), 1f)
    }

    private fun frontCard(page: Float, x: Float): Int {
        // Only the visible part of the deck participates in hit testing.
        for (rank in (page.toInt() - 1).coerceAtLeast(0) until maxPage) {
            val depth = layout.depth(rank.toFloat(), page, count)
            if (layout.cardAlpha(rank, depth) == 0f) break
            val center = width * .5f + layout.shift(rank.toFloat(), page, depth)
            if (center - layout.cardWidth * layout.magnification(depth) * .5f < x) return rank
        }
        return maxPage
    }

    private fun adjustedPage(input: Float): Float {
        if (maxPage == 0) return start + input - initialOffset
        val rank = index.toFloat()
        val depth = layout.depth(rank, anchorPage, count)
        val offset = layout.shift(rank, anchorPage, depth) / layout.magnification(depth)
        // Scrolling uses an additive scale adjustment. Rendering multiplies the two scales.
        val scale = (layout.scale + IOS_DECK_MAGNIFICATION_SLOPE * depth).coerceAtLeast(0.01f)
        val anchor = (anchorX - width * .5f - offset) / scale
        val delta = input - anchorInput
        val scaleDelta = (layout.depth(rank, anchorPage + delta, count) - depth) * IOS_DECK_MAGNIFICATION_SLOPE
        return layout.pageForDeckOffset(index, offset + width * delta - anchor * scaleDelta)
    }

    fun move(x: Float, timeMillis: Long): Float {
        val input = rubberBand(start + (x - originX) / width)
        val page = adjustedPage(input)
        val front = frontCard(previousPage, x)
        if (front < index) {
            // Rebase both sides of the mapping at the crossing, preserving this frame's output.
            index = front
            anchorX = x
            anchorPage = page
            anchorInput = input
        }
        if (page != previousPage) {
            direction = sign(page - previousPage)
            previousPage = page
            // SBAppSwitcherScrollView samples the adjusted content offset, in points per ms.
            val elapsed = timeMillis - sampleTime
            if (elapsed > 9L) {
                previousTime = sampleTime
                previousOffset = samplePage
                samplePage = page
                sampleTime = timeMillis
            }
        }
        return page
    }

    fun releaseSpeed(fingerSpeed: Float, timeMillis: Long): Float {
        if (fingerSpeed == 0f || timeMillis - sampleTime > 200L) return 0f
        // Include the final interval to UP. On Android the last MOVE may be batched
        // with UP, or the finger may have slowed down between the two events.
        val elapsed = timeMillis - sampleTime
        val adjusted = when {
            elapsed > 9L -> (previousPage - samplePage) * width * 1000f / elapsed
            timeMillis - previousTime > 9L -> (previousPage - previousOffset) * width * 1000f / (timeMillis - previousTime)
            else -> fingerSpeed
        }
        return if (adjusted * fingerSpeed > 0f) adjusted else fingerSpeed
    }
}

/** UIScrollView projects the free glide, asks the deck for a stop, then fits the glide to it. */
internal class IosDeckFling(
    layout: RecentLayout,
    private val start: Float,
    speed: Float,
    last: Int,
    direction: Float,
) {
    private val maxPage = last.coerceAtLeast(0)
    private val width = layout.width.coerceAtLeast(1f)
    private val unit = layout.unit.coerceAtLeast(.01f)
    private val minimumSpeed = 10f * unit
    private val velocity = sign(speed) * (abs(speed) - minimumSpeed).coerceAtLeast(0f)
    private val projected = start + velocity / (decay * width)
    private val outside = start !in 0f..maxPage.toFloat()
    val target = if (outside) start.coerceIn(0f, maxPage.toFloat()) else layout.restingPage(projected, maxPage, direction)
    private val travel = (target - start) * width
    private val hitsEdge = projected !in 0f..maxPage.toFloat() && !outside
    private val rate = when {
        outside || hitsEdge -> decay
        travel * velocity > 0f && abs(velocity) > abs(travel) * decay -> velocity / travel
        abs(travel) * decay < 250f * unit -> shortDecay
        else -> decay
    }
    private val hitTime = if (hitsEdge && velocity != 0f) -ln((1f - travel * decay / velocity).coerceAtLeast(.0001f)) / decay else 0f
    private val edgeVelocity = (if (outside) speed else speed - travel * decay).coerceIn(-3000f * unit, 3000f * unit)
    val duration = when {
        outside || hitsEdge -> hitTime + .65f
        else -> ln(1f + rate * abs(travel) / minimumSpeed) / rate
    }

    fun position(seconds: Float): Float {
        if (!seconds.isFinite() || seconds <= 0f) return start
        if (seconds >= duration) return target
        if (seconds < hitTime) return start + velocity * (1f - exp(-decay * seconds)) / (decay * width)
        if (!outside && !hitsEdge) return target - travel * exp(-rate * seconds) / width
        val elapsed = seconds - hitTime
        val distance = if (outside) -travel else 0f
        val carry = edgeVelocity * (1f - exp(-decay * elapsed)) / decay
        return target + (distance + carry) * exp(-10.05f * elapsed) / width
    }

    private companion object {
        val decay = -1000f * ln(IOS_DECK_DECELERATION)
        val shortDecay = -1000f * ln(.985f)
    }
}

/** The vertical scroll view pages over the whole snapshot plus the gap above it. */
internal fun iosDeckDismisses(up: Float, upSpeed: Float, travel: Float, point: Float): Boolean {
    if (up >= travel) return true
    if (up < 62f * point) return false
    val threshold = 300f * point
    return upSpeed > threshold || upSpeed >= -threshold && up >= travel * .5f
}

internal fun iosDeckPagingSpring(widthDp: Float): SpringSpec<Float> {
    // UIScrollView applies pull and then friction once per ms. Match its decay
    // and spring frequency in the host's continuous-time integrator.
    val width = widthDp.coerceIn(0f, 1024f)
    val pull = .000359090909f - width * .000000184659091f
    val friction = .966818182f + width * .00000994318182f
    val stiffness = pull * sqrt(friction) * 1_000_000f
    return spring(-500f * ln(friction) / sqrt(stiffness), stiffness)
}
