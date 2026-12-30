package com.miui.home.theme.ios

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Exact 19-spring iOS 27.2 Genie geometry & analytical oscillator model (`SBSwitcherGenieEffectView`),
 * matching the recovered model in hyperGenie (`genie_model.h/.cpp`, `genie_viewport.h`):
 * - 3x3 vertices (18 coordinate springs) + 1 progress spring (`p`), critically damped (`zeta = 1.0`)
 * - Opening response `0.24 s`, closing response `0.336 s`, directional `sqrt` spatial weighting (`multiplier = 0.5`)
 * - Exact B/K/T scale and lateral position compensation (`Animation.mesh`)
 * - Exact aspect contour adaptation (`contourMesh`) and uniform host viewport (`hostViewportForIcon`)
 * - Full 19-state position + velocity preservation on mid-flight reversal (`retarget`)
 */
internal const val IOS_GENIE_OPENING_RESPONSE = 0.24
internal const val IOS_GENIE_CLOSING_RESPONSE = 0.336
private const val GENIE_POS_TOLERANCE = 5e-4
private const val GENIE_VEL_TOLERANCE = 5e-3

internal data class GenieRect(
    val left: Double,
    val top: Double,
    val width: Double,
    val height: Double,
) {
    val centerX get() = left + width * 0.5
    val centerY get() = top + height * 0.5
}

internal data class GenieParameters(
    val width: Double = 1.0,
    val height: Double = 1.0,
    val minimizedWidth: Double = 1.0,
    val minimizedHeight: Double = 1.0,
    val minimizedScale: Double = 1.0,
    val genieScale: Double = 0.4,
    val iconX: Double = 0.5,
    val iconY: Double = 0.5,
    val windowX: Double = 0.5,
    val windowY: Double = 0.5,
    val outsetX: Double = 0.0,
    val outsetY: Double = 0.0,
    val genieAmountX: Double = 0.0,
    val genieAmountY: Double = -0.8,
    val response: Double = IOS_GENIE_OPENING_RESPONSE,
    val dampingRatio: Double = 1.0,
    val multiplier: Double = 0.5,
)

internal class GenieScalar(
    var value: Double = 0.0,
    var velocity: Double = 0.0,
    var target: Double = 0.0,
    var response: Double = IOS_GENIE_OPENING_RESPONSE,
) {
    fun copyFrom(other: GenieScalar) {
        value = other.value
        velocity = other.velocity
        target = other.target
        response = other.response
    }
}

private fun isPositiveFinite(v: Double): Boolean = v.isFinite() && v > 0.0

private fun validateGenieParameters(p: GenieParameters): Boolean {
    if (!p.width.isFinite() || !p.height.isFinite() ||
        !p.minimizedWidth.isFinite() || !p.minimizedHeight.isFinite() ||
        !p.minimizedScale.isFinite() || !p.genieScale.isFinite() ||
        !p.iconX.isFinite() || !p.iconY.isFinite() ||
        !p.windowX.isFinite() || !p.windowY.isFinite() ||
        !p.outsetX.isFinite() || !p.outsetY.isFinite() ||
        !p.genieAmountX.isFinite() || !p.genieAmountY.isFinite() ||
        !p.response.isFinite() || !p.dampingRatio.isFinite() || !p.multiplier.isFinite()
    ) return false
    return isPositiveFinite(p.width) && isPositiveFinite(p.height) &&
        isPositiveFinite(p.minimizedWidth) && isPositiveFinite(p.minimizedHeight) &&
        isPositiveFinite(p.width + p.outsetX) && isPositiveFinite(p.height + p.outsetY) &&
        isPositiveFinite(p.minimizedWidth + p.outsetX) && isPositiveFinite(p.minimizedHeight + p.outsetY) &&
        isPositiveFinite(p.minimizedScale) && p.minimizedScale <= 1.0 &&
        isPositiveFinite(p.genieScale) && p.genieScale <= 1.0 &&
        p.outsetX >= 0.0 && p.outsetY >= 0.0 &&
        isPositiveFinite(p.response) && isPositiveFinite(p.dampingRatio) &&
        p.multiplier >= 0.0 && isPositiveFinite(2.0 * PI / p.response)
}

private fun spatialWeight(position: Double, signedAmount: Double, outset: Double, size: Double): Double {
    val curve = if (signedAmount < 0.0) 1.0 - sqrt(1.0 - position) else sqrt(position)
    return -outset / (2.0 * size) + (1.0 + outset / size) * curve
}

internal fun advanceGenieScalar(scalar: GenieScalar, seconds: Double, dampingRatio: Double = 1.0): Boolean {
    if (!isPositiveFinite(seconds) || !isPositiveFinite(dampingRatio) ||
        !isPositiveFinite(scalar.response) || !scalar.value.isFinite() ||
        !scalar.target.isFinite() || !scalar.velocity.isFinite()
    ) return false
    val omega = 2.0 * PI / scalar.response
    if (!isPositiveFinite(omega)) return false
    val error = scalar.value - scalar.target
    val velocity = scalar.velocity
    val nextError: Double
    val nextVelocity: Double
    if (abs(dampingRatio - 1.0) < 1e-6) {
        val tau = omega * seconds
        if (tau > 700.0) {
            nextError = 0.0
            nextVelocity = 0.0
        } else {
            val decay = exp(-tau)
            val coeff = velocity + omega * error
            nextError = (error + coeff * seconds) * decay
            nextVelocity = (velocity - coeff * tau) * decay
        }
    } else if (dampingRatio < 1.0) {
        val alpha = dampingRatio * omega
        val beta = omega * sqrt(1.0 - dampingRatio * dampingRatio)
        if (alpha * seconds > 700.0) {
            nextError = 0.0
            nextVelocity = 0.0
        } else {
            val decay = exp(-alpha * seconds)
            val c = cos(beta * seconds)
            val s = sin(beta * seconds)
            nextError = decay * (error * c + (velocity + alpha * error) / beta * s)
            nextVelocity = decay * (velocity * c - (alpha * velocity + omega * omega * error) / beta * s)
        }
    } else {
        val root = sqrt(dampingRatio - 1.0) * sqrt(dampingRatio + 1.0)
        val slow = -omega / (dampingRatio + root)
        val fast = -omega * (dampingRatio + root)
        if (-slow * seconds > 700.0) {
            nextError = 0.0
            nextVelocity = 0.0
        } else {
            val a = (velocity - fast * error) / (slow - fast)
            val b = error - a
            val first = a * exp(slow * seconds)
            val second = b * exp(fast * seconds)
            nextError = first + second
            nextVelocity = slow * first + fast * second
        }
    }
    val nextValue = scalar.target + nextError
    if (!nextValue.isFinite() || !nextVelocity.isFinite()) return false
    scalar.value = nextValue
    scalar.velocity = nextVelocity
    return true
}

internal fun genieParametersForIcon(
    icon: GenieRect,
    window: GenieRect,
    velocityX: Double = 0.0,
    velocityY: Double = 0.0,
    pixelScale: Double = 1.0,
): GenieParameters? {
    if (!isPositiveFinite(icon.width) || !isPositiveFinite(icon.height) ||
        !isPositiveFinite(window.width) || !isPositiveFinite(window.height) ||
        !isPositiveFinite(pixelScale) || !icon.left.isFinite() || !icon.top.isFinite() ||
        !window.left.isFinite() || !window.top.isFinite() ||
        !velocityX.isFinite() || !velocityY.isFinite()
    ) return null
    val windowAspect = max(window.width / window.height, window.height / window.width)
    val reference = if (icon.width / icon.height > windowAspect) window.width else min(window.width, window.height)
    val minimizedFactor = reference / max(icon.width, icon.height)
    val minimizedWidth = icon.width * minimizedFactor
    val minimizedHeight = icon.height * minimizedFactor
    val ratio = max(icon.width / window.width, icon.height / window.height)
    val minimizedScale = ratio * 2.5
    val windowX = window.width * 0.5
    val windowY = window.height * 0.5
    val iconCenterX = icon.left - window.left + icon.width * 0.5
    val iconCenterY = icon.top - window.top + icon.height * 0.5
    val iconX = round((iconCenterX - ratio * minimizedWidth * 0.5) * pixelScale) / pixelScale
    val iconY = round(iconCenterY * pixelScale) / pixelScale
    val predictedY = windowY + 0.15 * velocityY
    if (!predictedY.isFinite()) return null
    val n = (2.0 * ((iconY - predictedY) / window.height)).coerceIn(-1.0, 1.0)
    val genieAmountY = -(if (n < 0.0) 0.75 * n else n)
    val candidate = GenieParameters(
        width = window.width,
        height = window.height,
        minimizedWidth = minimizedWidth,
        minimizedHeight = minimizedHeight,
        minimizedScale = minimizedScale,
        genieScale = 0.4,
        iconX = iconX,
        iconY = iconY,
        windowX = windowX,
        windowY = windowY,
        genieAmountX = 0.0,
        genieAmountY = genieAmountY,
    )
    val probe = GenieAnimation()
    return if (probe.reset(candidate, minimized = true)) candidate else null
}

internal fun genieCornerRatio(radius: Double, rect: GenieRect): Double {
    if (!radius.isFinite() || !isPositiveFinite(rect.width) || !isPositiveFinite(rect.height)) return 0.0
    return radius.coerceIn(0.0, 0.5 * min(rect.width, rect.height)) / rect.width
}

internal fun genieHostViewportForIcon(icon: GenieRect, window: GenieRect): GenieRect? {
    val params = genieParametersForIcon(icon, window) ?: return null
    val seed = GenieAnimation()
    if (!seed.reset(params, minimized = true)) return null
    val mesh = FloatArray(18)
    seed.writeContourMesh(mesh)
    val spanX = (mesh[4] - mesh[0]).toDouble() // mesh[2].x - mesh[0].x
    val spanY = (mesh[13] - mesh[1]).toDouble() // mesh[6].y - mesh[0].y
    if (spanX <= 0.0 || spanY <= 0.0) return null
    val sx = icon.width / (spanX * window.width)
    val sy = icon.height / (spanY * window.height)
    if (!sx.isFinite() || !sy.isFinite() || abs(sx - sy) > 1e-4) return null
    return GenieRect(
        left = icon.left - mesh[0].toDouble() * window.width * sx,
        top = icon.top - mesh[1].toDouble() * window.height * sy,
        width = window.width * sx,
        height = window.height * sy,
    )
}

internal class GenieAnimation {
    var parameters: GenieParameters = GenieParameters()
        private set
    val scalars: Array<GenieScalar> = Array(19) { GenieScalar() }
    private val scratch: Array<GenieScalar> = Array(19) { GenieScalar() }
    var initialized: Boolean = false
        private set

    private fun configureEndpoint(p: GenieParameters, minimized: Boolean, out: Array<GenieScalar>): Boolean {
        val sizeX = if (minimized) p.minimizedWidth else p.width
        val sizeY = if (minimized) p.minimizedHeight else p.height
        val q = if (minimized) 1.0 - p.genieScale else 0.0
        val hx = if (minimized) 0.5 + (p.iconX - p.windowX) / p.width else 0.5
        val posX = p.outsetX * 0.5 + hx * sizeX
        val posY = p.outsetY * 0.5 + 0.5 * sizeY
        val amountX = if (minimized) -p.genieAmountX else p.genieAmountX
        val amountY = if (minimized) -p.genieAmountY else p.genieAmountY
        val signedX = -p.genieAmountX
        val signedY = -p.genieAmountY
        for (i in 0 until 9) {
            val u = (i % 3) * 0.5
            val v = (i / 3) * 0.5
            val weightX = spatialWeight(u, signedX, p.outsetX, sizeX)
            val weightY = spatialWeight(v, signedY, p.outsetY, sizeY)
            val gainX = 1.0 + p.multiplier * amountX * (1.0 - 2.0 * weightX)
            val gainY = 1.0 + p.multiplier * amountY * (1.0 - 2.0 * weightY)
            val response = p.response * gainX * gainY
            val targetX = (1.0 - q) * u + q * posX / (sizeX + p.outsetX)
            val targetY = (1.0 - q) * v + q * posY / (sizeY + p.outsetY)
            if (!isPositiveFinite(response) || !isPositiveFinite(2.0 * PI / response) ||
                !isPositiveFinite(gainX) || !isPositiveFinite(gainY) ||
                !targetX.isFinite() || !targetY.isFinite()
            ) return false
            out[i * 2].target = targetX
            out[i * 2 + 1].target = targetY
            out[i * 2].response = response
            out[i * 2 + 1].response = response
        }
        out[18].target = q
        out[18].response = p.response
        return true
    }

    fun reset(params: GenieParameters, minimized: Boolean = true): Boolean {
        if (!validateGenieParameters(params)) return false
        if (!configureEndpoint(params, !minimized, scratch) ||
            !configureEndpoint(params, minimized, scratch)
        ) return false
        parameters = params
        for (i in 0 until 19) {
            scalars[i].target = scratch[i].target
            scalars[i].response = scratch[i].response
            scalars[i].value = scratch[i].target
            scalars[i].velocity = 0.0
        }
        initialized = true
        return true
    }

    fun retarget(params: GenieParameters, minimized: Boolean): Boolean {
        if (!initialized || !validateGenieParameters(params)) return false
        if (!configureEndpoint(params, !minimized, scratch) ||
            !configureEndpoint(params, minimized, scratch)
        ) return false
        parameters = params
        for (i in 0 until 19) {
            scalars[i].target = scratch[i].target
            scalars[i].response = scratch[i].response
        }
        return true
    }

    fun advance(deltaSeconds: Double) {
        if (!initialized || !isPositiveFinite(deltaSeconds)) return
        for (i in 0 until 19) scratch[i].copyFrom(scalars[i])
        for (i in 0 until 19) {
            if (!advanceGenieScalar(scratch[i], deltaSeconds, parameters.dampingRatio)) return
        }
        for (i in 0 until 19) scalars[i].copyFrom(scratch[i])
    }

    /** Writes 9 row-major (x, y) normalized contour points into [out] (length >= 18). */
    fun writeContourMesh(out: FloatArray) {
        require(out.size >= 18) { "Contour mesh output array must have length >= 18" }
        if (!initialized) {
            writeIdentity(out)
            return
        }
        val p = parameters
        val progress = scalars[18].value
        val fullX = p.width + p.outsetX
        val fullY = p.height + p.outsetY
        val smallX = p.minimizedWidth + p.outsetX
        val smallY = p.minimizedHeight + p.outsetY
        val boundsX = fullX + progress * (smallX - fullX)
        val boundsY = fullY + progress * (smallY - fullY)
        val a = p.minimizedScale * p.genieScale
        val denom = a + (1.0 - progress) * (1.0 - a)
        if (!isPositiveFinite(boundsX) || !isPositiveFinite(boundsY) || !isPositiveFinite(denom)) {
            writeIdentity(out)
            return
        }
        val k = (p.minimizedScale + (1.0 - progress) * (1.0 - p.minimizedScale)) / denom
        val translationX = -(p.iconX - p.windowX) / p.width *
            (p.minimizedWidth / smallX) * p.genieScale * (k - 1.0)
        val centerX = scalars[8].value
        val centerY = scalars[9].value
        for (i in 0 until 9) {
            val xHat = centerX + k * (scalars[i * 2].value - centerX) + translationX
            val yHat = centerY + k * (scalars[i * 2 + 1].value - centerY)
            val mx = (-p.outsetX * 0.5 + boundsX * xHat) / p.width
            val my = (-p.outsetY * 0.5 + boundsY * yHat) / p.height
            if (!mx.isFinite() || !my.isFinite()) {
                writeIdentity(out)
                return
            }
            out[i * 2] = mx.toFloat()
            out[i * 2 + 1] = my.toFloat()
        }
        // `ContourMesh` aspect adaptation (genie_viewport.h): exact icon aspect at minimized end,
        // identity at full end, preserving raw row differences and center lag.
        val q = 1.0 - p.genieScale
        if (q > 0.0) {
            val seedW = p.width + q * (p.minimizedWidth - p.width)
            val seedH = p.height + q * (p.minimizedHeight - p.height)
            if (!isPositiveFinite(seedW) || !isPositiveFinite(seedH)) {
                writeIdentity(out)
                return
            }
            val seedFactor = (p.minimizedHeight / p.minimizedWidth) * seedW / seedH
            val factor = 1.0 + progress / q * (seedFactor - 1.0)
            if (!factor.isFinite() || factor <= 0.0) {
                writeIdentity(out)
                return
            }
            val cy = out[9].toDouble() // mesh[4].y
            for (i in 0 until 9) {
                val adapted = cy + (out[i * 2 + 1].toDouble() - cy) * factor
                if (!adapted.isFinite()) {
                    writeIdentity(out)
                    return
                }
                out[i * 2 + 1] = adapted.toFloat()
            }
        }
    }

    fun settled(): Boolean {
        if (!initialized) return true
        for (i in 0 until 19) {
            val s = scalars[i]
            if (abs(s.value - s.target) > GENIE_POS_TOLERANCE ||
                abs(s.velocity) > GENIE_VEL_TOLERANCE
            ) return false
        }
        return true
    }

    private fun writeIdentity(out: FloatArray) {
        for (i in 0 until 9) {
            out[i * 2] = (i % 3) * 0.5f
            out[i * 2 + 1] = (i / 3) * 0.5f
        }
    }
}
