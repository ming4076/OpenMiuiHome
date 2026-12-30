package com.miui.home.theme.ios

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.miui.home.recents.RecentLayout
import com.miui.home.recents.SpringMotion
import com.miui.home.recents.WindowPose
import com.miui.home.recents.WindowSample
import kotlinx.coroutines.channels.Channel
import kotlin.math.abs
import kotlin.math.hypot

/** SBHomeGestureSwitcherModifier, startingEnvironmentMode = switcher. */
internal class IosDeckHome(
    private val layout: RecentLayout,
    page: Float,
    count: Int,
    private val direction: Float,
    downX: Float,
    radius: Float,
) {
    private val width = layout.width.coerceAtLeast(1f)
    private val center = width * .5f
    private val touchOffset = downX - center
    private val switcherDistance = (layout.height * (1f - layout.scale) * .5f + layout.height * .5f - layout.centerY)
        .coerceAtLeast(1f)
    private val remaining = (.7f * layout.height - switcherDistance).coerceAtLeast(1f)
    private val stride = width + IOS_DECK_COPLANAR_GAP_DP * layout.unit
    private val tracking = SpringMotion(1.2, .14)
    private val coplanar = SpringMotion(IOS_TRACKING_DAMPING, IOS_TRACKING_RESPONSE)
    private val flyOut = SpringMotion(.845, .30)
    private val title = SpringMotion(1.0, .15)
    private val changes = Channel<Unit>(Channel.CONFLATED)
    private var dx = 0f
    private var up = 0f
    private var spreadAt: Float? = null
    private var titleVelocity = 0f
    private var blurVelocity = 0f
    var headerAlpha by mutableFloatStateOf(1f)
        private set
    var blurProgress by mutableFloatStateOf(0f)
        private set
    var stacked by mutableFloatStateOf(1f)
        private set
    var destinationHome: Boolean? = null
        private set

    internal class Card(val index: Int, val origin: WindowPose) {
        var sample = WindowSample(origin, 1f)
        var pose by mutableStateOf(origin)
    }

    // Use the presentation frames at gesture acquisition. A snap or fling can still be running.
    private val initial = buildList {
        val first = (page.toInt() - 2).coerceAtLeast(0)
        for (index in first..minOf(page.toInt() + 5, count - 1)) {
            val depth = layout.depth(index.toFloat(), page, count)
            val shift = layout.shift(index.toFloat(), page, depth, count)
            val scale = layout.magnification(depth)
            val opacity = layout.cardAlpha(index, depth)
            val cardW = (layout.cardWidth * scale).coerceAtLeast(1f)
            val cardH = (layout.cardHeight * scale).coerceAtLeast(1f)
            val rounding = radius * scale / hypot(cardW, cardH)
            add(Card(index, WindowPose(center + direction * shift, layout.centerY, cardW, cardH,
                cardH / cardW, rounding, opacity)))
        }
    }
    // SBDeckSwitcherPanGestureWorkspaceTransaction hit-tests the center, frontmost card first.
    val selected = initial.firstOrNull { abs(it.origin.x - center) <= it.origin.width * .5f }
        ?: initial.minByOrNull { abs(it.origin.x - center) }
    // The coplanar layout needs at least one neighbor per side, even if the deck hid it.
    val cards = initial.filter { card ->
        val pose = card.origin
        selected != null && (abs(card.index - selected.index) <= 1 ||
            layout.deckCardVisible(pose.x - center, pose.width / layout.cardWidth, pose.alpha))
    }

    fun move(horizontal: Float, distance: Float) {
        dx = horizontal
        up = distance.coerceAtLeast(0f)
        if (spreadAt == null && stackedProgress() <= 0f) spreadAt = up
        changes.trySend(Unit)
    }

    // Once the cards have separated, reversing direction must not re-stack them mid-gesture.
    private fun stackedProgress(): Float {
        if (spreadAt != null) return 0f
        val vertical = 1f - up / (.75f * switcherDistance)
        val horizontal = 1f - abs(dx) / (.25f * width)
        return vertical.coerceAtLeast(0f) * horizontal.coerceAtLeast(0f)
    }

    /** SBHomeGestureSettings measures the velocity gates in millimeters per second. */
    fun release(speedX: Float, speedUp: Float, pixelsPerMm: Float): Boolean {
        val vertical = speedUp > 51f * pixelsPerMm && speedUp > abs(speedX) * .5f
        val commit = up >= 10f * pixelsPerMm &&
            (up >= .6f * layout.height || speedUp > 204f * pixelsPerMm || vertical)
        destinationHome = commit
        changes.trySend(Unit)
        return commit
    }

    fun cancel() {
        if (destinationHome == null) destinationHome = false
        changes.trySend(Unit)
    }

    fun hasInput() = changes.tryReceive().isSuccess
    suspend fun awaitInput() = changes.receive()

    // _rubberbandedTranslationForAdjacentCards caps the last 100 points with a parabola.
    private fun adjacentTravel(): Float {
        val triggered = (spreadAt ?: return up) + switcherDistance
        val interval = 100f * layout.unit
        val threshold = (triggered + interval).coerceIn(.5f * layout.height, .7f * layout.height)
        val travel = up + switcherDistance
        val pivot = maxOf(triggered, threshold - interval)
        val range = threshold - pivot
        if (range <= 0f || travel <= pivot) return up
        val extra = minOf(travel - pivot, range)
        val amount = (1f - abs(dx) / (.25f * width)).coerceIn(0f, 1f)
        return up - amount * (travel - pivot - extra + extra * extra / range)
    }

    private fun cardScale(distance: Float): Float {
        val proposed = layout.scale * (1f - distance / remaining).coerceAtLeast(0f)
        return if (proposed < .4f) .4f - iosRubberBand(.4f - proposed, .4f) else proposed
    }

    private fun trackingPose(card: Card, active: Card, stacked: Float, travel: Float): WindowPose {
        val distance = if (card === active) up else travel
        val progress = distance / remaining
        val size = cardScale(distance)
        val cardW = width * size
        val x = center + direction * (active.index - card.index) * stride * cardScale(travel)
        val offset = dx + touchOffset * (layout.scale - size)
        val origin = card.origin
        val w = cardW + (origin.width - cardW) * stacked
        return origin.copy(
            x = x + (origin.x - x) * stacked + offset,
            y = layout.centerY - .2f * layout.height * progress,
            width = w, height = w * origin.ratio,
        )
    }

    fun advance(seconds: Float) {
        val active = selected ?: return
        val restoring = destinationHome == false
        val target = if (restoring) 1f else 0f
        val next = title.position(seconds, headerAlpha, target, titleVelocity)
        titleVelocity = title.velocity(seconds, headerAlpha, target, titleVelocity)
        headerAlpha = next.coerceIn(0f, 1f)
        stacked = if (restoring) maxOf(headerAlpha, stacked) else stackedProgress()
        val progress = if (restoring) 0f else (up / remaining).coerceIn(0f, 1f)
        val blur = tracking.position(seconds, blurProgress, progress, blurVelocity)
        blurVelocity = tracking.velocity(seconds, blurProgress, progress, blurVelocity)
        blurProgress = blur.coerceIn(0f, 1f)
        val travel = adjacentTravel()
        for (card in cards) {
            val spring = when {
                restoring -> flyOut
                stacked > 0f -> tracking
                else -> coplanar
            }
            val aim = if (restoring) card.origin else trackingPose(card, active, stacked, travel)
            card.sample = spring.follow(seconds, card.sample, aim)
            card.pose = card.sample.pose
        }
    }

    fun flyOutNeighbors(seconds: Float) {
        val active = selected ?: return
        stacked = 0f
        headerAlpha = (1f - title.progress(seconds)).coerceIn(0f, headerAlpha)
        val index = active.index
        for (card in cards) {
            if (card.index == index) continue
            val side = direction * (index - card.index)
            val endX = center + side * stride
            val start = card.sample.pose
            card.pose = start.copy(x = flyOut.position(seconds, start.x, endX, card.sample.velocity.x))
        }
    }
}
