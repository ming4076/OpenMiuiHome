package com.miui.home.theme.ios

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import com.miui.home.recents.SpringMotion
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.sqrt

private const val WAVE_DELAY = .02f
private val easeInOut = CubicBezierEasing(.42f, 0f, .58f, 1f)
internal val libraryEaseIn = CubicBezierEasing(.42f, 0f, 1f, 1f)
internal val libraryEaseOut = CubicBezierEasing(0f, 0f, .58f, 1f)
private val openDepth = CubicBezierEasing(.304f, .523f, .742f, .73f)
private val closeDepth = CubicBezierEasing(.42f, .352f, .76f, .542f)
private val dockSpring = SpringMotion(.845, .531)

private fun mix(start: Float, end: Float, progress: Float) = start + (end - start) * progress
private fun tier(index: Int) = index % 4 + 2 * (index / 4)
private fun fraction(time: Float, duration: Float) = (time / duration).coerceIn(0f, 1f)

internal fun iosLibraryShouldDismiss(distance: Float, velocity: Float, width: Float, unit: Float) =
    velocity > 450f * unit || distance > width * .25f && velocity >= 0f

/** SBHLibraryWaveOpenSettings / CloseSettings. A redirected wave scales mass and stiffness
 * per tier, preserving the original damping ratio for both the position and fade springs. */
private class LibrarySpring(opening: Boolean, redirectedTier: Float?) {
    private val stiffness = if (opening) 323.401 else 298.54219
    private val damping = if (opening) 28.78 else 29.7188
    private val mass = when {
        redirectedTier == null -> 1f
        opening -> mix(1.25f, 1f, redirectedTier)
        else -> mix(.925f, .25f, redirectedTier)
    }
    private val multiplier = when {
        redirectedTier == null -> 1f
        opening -> mix(.5f, 1f, redirectedTier)
        else -> mix(.75f, 2.5f, redirectedTier)
    }
    private val frequency = sqrt(stiffness * multiplier / mass)
    private val ratio = damping / (2 * sqrt(stiffness))
    private val decay = frequency * ratio
    private val oscillation = frequency * sqrt(1 - ratio * ratio)
    val velocity = (if (opening) 10f else 8f) * mix(.25f, 1f, redirectedTier ?: 1f)
    val geometry = SpringMotion(ratio, 2 * PI / frequency)
    val fade = SpringMotion(59.5076 / (2 * sqrt(885.288)), 2 * PI / sqrt(885.288 * multiplier / mass))

    // CASpringAnimation.durationForEpsilon: uses the sum of the two amplitudes for ζ < 1.
    val duration = (ln((1 + abs((decay - velocity) / oscillation)) / .001) / decay).toFloat()
}

@Stable
internal class LibraryPodFlight internal constructor(
    val ordinal: Int,
    private val opening: Boolean,
    maxTier: Int,
    redirected: Boolean,
    previous: LibraryPodFlight?,
) {
    private val order = tier(ordinal)
    private val target = if (opening) 1f else 0f
    private val start = previous?.position ?: (1f - target)
    private val startDepth = previous?.depth ?: start
    private val startAlpha = previous?.alpha ?: if (ordinal < 3) 1f else start
    private val startFace = previous?.face ?: if (ordinal < 4) start else 1f
    private val startSource = previous?.source ?: if (ordinal < 3) 1f - start else 0f
    private val spring = LibrarySpring(opening, if (redirected) {
        val amount = order.toFloat() / maxTier.coerceAtLeast(1)
        if (opening) 1f - amount else amount
    } else null)
    private val depthCurve = if (opening) openDepth else closeDepth
    private val startVelocity = previous?.velocityAtInterruption(depthTrack = false)
        ?: (target - start) * spring.velocity
    private val startZVelocity = if (previous == null) (target - startDepth) * spring.velocity
        else previous.velocityAtInterruption(depthTrack = true) / depthRate(0f)
    val delay = if (redirected) 0f else WAVE_DELAY * (if (opening) order else maxTier - order)
    val duration = spring.duration
    private var lastTime = 0f
    var position: Float by mutableFloatStateOf(start)
        private set
    var depth: Float by mutableFloatStateOf(startDepth)
        private set
    var alpha: Float by mutableFloatStateOf(startAlpha)
        private set
    var face: Float by mutableFloatStateOf(startFace)
        private set
    var source: Float by mutableFloatStateOf(startSource)
        private set

    // Only an interrupted animation needs a derivative. Evaluate it on the spring timeline
    // so a late frame or a pod still waiting for its tier cannot inject a spurious impulse.
    private fun velocityAtInterruption(depthTrack: Boolean): Float {
        if (lastTime <= 0f || lastTime >= duration) return 0f
        if (!depthTrack) return spring.geometry.velocity(lastTime, start, target, startVelocity)
        val progress = lastTime / duration
        val time = depthCurve.transform(progress) * duration
        return spring.geometry.velocity(time, startDepth, target, startZVelocity) * depthRate(progress)
    }

    private fun depthRate(progress: Float): Float {
        val left = (progress - .001f).coerceAtLeast(0f)
        val right = (progress + .001f).coerceAtMost(1f)
        return ((depthCurve.transform(right) - depthCurve.transform(left)) / (right - left)).coerceAtLeast(1e-4f)
    }

    fun sample(seconds: Float) {
        val time = seconds - delay
        // The fourth column starts behind the three visible stack layers.
        if (ordinal == 3) {
            val begin = if (opening) (delay - duration * .2f).coerceAtLeast(0f) else delay + duration * .51f
            val curve = if (opening) libraryEaseOut else libraryEaseIn
            alpha = mix(startAlpha, target, curve.transform(fraction(seconds - begin, WAVE_DELAY)))
        }
        if (time <= 0f) return
        val zTime = depthCurve.transform(fraction(time, duration)) * duration
        lastTime = time
        position = if (time < duration) spring.geometry.position(time, start, target, startVelocity) else target
        depth = if (time < duration) spring.geometry.position(zTime, startDepth, target, startZVelocity) else target
        if (ordinal >= 4) {
            val fadeTime = (time - if (opening) 0f else duration * .1f).coerceAtLeast(0f)
            alpha = spring.fade.position(fadeTime, startAlpha, target, (target - startAlpha) * spring.velocity)
                .coerceIn(0f, 1f)
        } else {
            // SBHLibraryPodCrossfadeView animates the source and destination on separate clocks.
            val cross = duration * (if (opening) .1f else .9f)
            val elapsed = if (opening) time else time - (duration - cross)
            val faceProgress = if (opening) libraryEaseOut.transform(fraction(elapsed, cross * .5f))
                else libraryEaseIn.transform(fraction(elapsed, cross))
            face = mix(startFace, target, faceProgress)
            if (ordinal < 3) {
                val sourceProgress = if (opening) libraryEaseIn.transform(fraction(elapsed, cross))
                    else libraryEaseOut.transform(fraction(elapsed, cross * .5f))
                source = mix(startSource, 1f - target, sourceProgress)
            }
        }
    }
}

/** Enumerate displayed pods, not prefetched grid cells. Closing reverses the tier delays. */
@Stable
internal class IosLibraryWave(
    val opening: Boolean,
    private val first: Int,
    count: Int,
    previous: IosLibraryWave? = null,
    translating: Boolean = false,
) {
    private val maxTier = (0 until count).maxOfOrNull(::tier) ?: 0
    private val redirected = previous != null || translating
    private val pods = Array(count) { i ->
        LibraryPodFlight(i, opening, maxTier, redirected, previous?.get(first + i))
    }
    val duration = pods.maxOfOrNull { it.duration + it.delay } ?: LibrarySpring(opening, null).duration
    private val start = previous?.background ?: if (opening) 0f else 1f
    private val searchStart = previous?.search ?: start
    private val dockStart = previous?.dock ?: start
    private val dockVelocity = previous?.dockSpeed ?: 0f
    private val target = if (opening) 1f else 0f
    private val sceneDuration = if (redirected && pods.isNotEmpty()) pods.first().duration else duration
    private var dockSpeed: Float = dockVelocity
    var dock: Float by mutableFloatStateOf(dockStart)
        private set
    var background: Float by mutableFloatStateOf(start)
        private set
    var search: Float by mutableFloatStateOf(searchStart)
        private set

    operator fun get(index: Int): LibraryPodFlight? = pods.getOrNull(index - first)

    fun sample(seconds: Float) {
        val backgroundTime = sceneDuration * if (opening) .475f else .655f
        val searchTime = if (opening) backgroundTime else backgroundTime * .5f
        dock = dockSpring.position(seconds, dockStart, target, dockVelocity)
        dockSpeed = dockSpring.velocity(seconds, dockStart, target, dockVelocity)
        background = mix(start, target, easeInOut.transform(fraction(seconds, backgroundTime)))
        search = mix(searchStart, target, easeInOut.transform(fraction(seconds, searchTime)))
        for (pod in pods) pod.sample(seconds)
    }
}

@Stable
internal class IosLibraryMotion {
    var visible by mutableStateOf(false)
        private set
    var wave by mutableStateOf<IosLibraryWave?>(null)
        private set
    var pan by mutableFloatStateOf(0f)
        private set
    private var dragging = 0f
    private var panSequence = 0
    val background get() = wave?.background ?: if (visible) 1f else 0f
    val dock get() = wave?.dock ?: background
    val search get() = wave?.search ?: background

    suspend fun play(opening: Boolean, first: Int, count: Int, speed: Float) {
        if (wave == null && visible == opening) return
        val safeSpeed = speed.coerceAtLeast(.01f)
        val transition = IosLibraryWave(opening, first, count, wave, translating = pan != 0f)
        visible = true
        wave = transition
        val start = withFrameNanos { it }
        do {
            val elapsed = withFrameNanos { it - start } * 1e-9f / safeSpeed
            transition.sample(elapsed)
        } while (elapsed < transition.duration)
        wave = null
        visible = opening
        if (!opening) {
            panSequence++
            pan = 0f
        }
    }

    fun reset() {
        wave = null
        visible = false
        panSequence++
        pan = 0f
        dragging = 0f
    }

    fun drag(delta: Float, unit: Float) {
        dragging += delta
        pan = if (dragging < 0f) -iosRubberBand(-dragging, (200f * unit).coerceAtLeast(1f)) else dragging
    }

    fun beginDrag(unit: Float) {
        panSequence++
        // Regrabbing a returning rubber band starts from the current displayed offset.
        val limit = (200f * unit).coerceAtLeast(1f)
        dragging = if (pan >= 0f) pan else pan / (.55f * (1f + pan / limit)).coerceAtLeast(.0001f)
    }

    suspend fun release(velocity: Float, width: Float, unit: Float, dismiss: () -> Unit) {
        val sequence = panSequence
        val close = iosLibraryShouldDismiss(dragging, velocity, width, unit)
        val start = pan
        val end = if (close) width else 0f
        val releaseVelocity = velocity * .0625f
        if (close) dismiss()
        val spring = SpringMotion(1.0, .455)
        val begin = withFrameNanos { it }
        do {
            val elapsed = withFrameNanos { it - begin } * 1e-9f
            if (!visible || sequence != panSequence) return
            pan = spring.position(elapsed, start, end, releaseVelocity)
        } while (elapsed < .67f)
        pan = end
    }
}
