package com.miui.home.theme.ios

import kotlin.math.abs

/**
 * Pure iOS 27.2 fluid motion and Deck App Switcher constants and laws.
 *
 * Keeps all iOS-specific spring coefficients, corner ratios, and Deck layout
 * equations isolated from the default HyperOS motion and recents paths.
 */
internal const val IOS_TRANSITION_ICON_ROUNDING = 0.26f

internal const val IOS_OPEN_DAMPING = 1.0
private const val IOS_OPEN_CENTER_RESPONSE = 0.24
private const val IOS_OPEN_EDGE_RESPONSE = 0.24

internal const val IOS_GENIE_CORNER_TO_APP_DELAY = 0.06f
internal const val IOS_GENIE_CORNER_TO_HOME_DELAY = 0.12f
private const val IOS_GENIE_MULTIPLIER = 0.5

internal const val IOS_CRITICALLY_DAMPED_DAMPING = 1.0
internal const val IOS_CRITICALLY_DAMPED_RESPONSE = 0.336

internal const val IOS_CLOSE_LAYOUT_DAMPING = 1.1
internal const val IOS_CLOSE_SCALE_DAMPING = 0.84
internal const val IOS_CLOSE_SCALE_RESPONSE = 0.55

internal const val IOS_OVERVIEW_DAMPING = 0.94
internal const val IOS_OVERVIEW_RESPONSE = 0.531

internal const val IOS_BACKDROP_BLUR_DAMPING = .776
internal const val IOS_BACKDROP_BLUR_RESPONSE = .574
internal const val IOS_HOME_OPACITY_RESPONSE = .23f
internal const val IOS_HOME_BLUR_RADIUS_DP = 20f
internal const val IOS_SWITCHER_BLUR_WEIGHT = .6f

internal const val IOS_HOME_SCALE_DAMPING = .88
internal const val IOS_HOME_SCALE_RESPONSE = .70

internal const val IOS_WALLPAPER_SCALE_DAMPING = 1.3
internal const val IOS_WALLPAPER_SCALE_RESPONSE = 0.75
internal const val IOS_TRACKING_DAMPING = 0.86
internal const val IOS_TRACKING_RESPONSE = 0.15

internal const val IOS_SWITCHER_DIMMING_ALPHA = 0.25f

internal const val IOS_DECK_STYLE = "ios_deck"
internal const val IOS_DECK_CARD_SCALE = 0.70f
internal const val IOS_DECK_CENTER_Y_RATIO = 0.49f
internal const val IOS_DECK_DEPTH_STEP = 0.123f
internal const val IOS_DECK_EXP_COEFF_B = 8.5f
internal const val IOS_DECK_EXP_TRANSLATION_DP = 28f
internal const val IOS_DECK_MAGNIFICATION_SLOPE = 0.12f

internal const val IOS_DECK_ICON_SIZE_DP = 26f
internal const val IOS_DECK_ICON_LABEL_GAP_DP = 8f
internal const val IOS_DECK_HEADER_SNAPSHOT_GAP_DP = 8f
internal const val IOS_DECK_HEADER_HEIGHT_DP = IOS_DECK_ICON_SIZE_DP + 2f * IOS_DECK_HEADER_SNAPSHOT_GAP_DP
internal const val IOS_DECK_COPLANAR_GAP_DP = 24f
internal const val IOS_DECK_HOME_RESPONSE = .378f
internal const val IOS_DECK_SHADOW_RADIUS_DP = 30f
internal const val IOS_DECK_TOUCHED_SHADOW_RADIUS_DP = 50f
internal const val IOS_DECK_SHADOW_ALPHA = 0.18f
internal const val IOS_DECK_TOUCHED_SHADOW_ALPHA = 0.22f
internal const val IOS_DECK_TOUCHED_SCALE = 1.03f
internal const val IOS_DECK_KILL_STIFFNESS = 631.65f
internal const val IOS_DECK_TOUCH_DAMPING = 0.975f
internal const val IOS_DECK_TOUCH_STIFFNESS = 322.3f
internal const val IOS_DECK_DECELERATION = .993f

/** BSUIConstrainValueWithRubberBand uses the same interval interpolator in both directions. */
internal fun iosRubberBand(distance: Float, range: Float): Float {
    if (range <= 0f || distance <= 0f) return 0f
    return range * (1f - 1f / (1f + distance * .55f / range))
}

internal fun iosHomeGestureScale(distance: Float): Float = 1f - iosRubberBand(2f * distance.coerceAtLeast(0f), .145f)

internal fun iosGestureCardScale(fraction: Float, fromHome: Boolean): Float {
    val minimum = if (fromHome) IOS_DECK_CARD_SCALE else .4f
    val offset = if (fromHome) IOS_DECK_CENTER_Y_RATIO - .5f else -.2f
    val linear = (1f - fraction.coerceAtLeast(0f) / (.5f - offset)).coerceAtLeast(0f)
    return when {
        linear < minimum -> {
            val range = if (fromHome) (1f - minimum) * .5f else minimum
            minimum - iosRubberBand(minimum - linear, range)
        }
        fromHome && linear > .88f -> .88f + iosRubberBand(linear - .88f, .06f)
        else -> linear
    }
}

internal fun iosGestureCardCenter(fraction: Float, fromHome: Boolean): Float {
    val offset = if (fromHome) IOS_DECK_CENTER_Y_RATIO - .5f else -.2f
    return .5f + offset * fraction / (.5f - offset)
}

internal fun iosDeckHeaderOpacity(depth: Float): Float =
    1f - ((-depth - .285f) * 4.5f).coerceIn(0f, 1f)

internal fun iosDeckDimming(index: Int, depth: Float): Float =
    if (index == 0) 0f else (-depth - .152f).coerceIn(0f, 1f)

internal fun iosDeckHeaderInset(widthDp: Float) = when {
    widthDp >= 418f -> 36f
    widthDp >= 400f -> 24f
    widthDp >= 388f -> 32f
    else -> 31f
}

internal fun iosOpenResponse(relativeY: Double): Double {
    val y = relativeY.coerceIn(0.0, 1.0)
    return IOS_OPEN_CENTER_RESPONSE + (IOS_OPEN_EDGE_RESPONSE - IOS_OPEN_CENTER_RESPONSE) * 2.0 * abs(y - 0.5)
}

internal fun iosCloseLayoutResponse(relativeY: Double): Double {
    val y = relativeY.coerceIn(0.0, 1.0)
    return 0.425 - 0.05 * y
}

internal fun iosClosePositionDamping(relativeY: Double): Double {
    val y = relativeY.coerceIn(0.0, 1.0)
    return 0.80 + 0.06 * y
}

internal fun iosClosePositionResponse(relativeY: Double): Double {
    val y = relativeY.coerceIn(0.0, 1.0)
    return 0.45 + 0.10 * y
}

internal fun iosCloseScaleResponse(@Suppress("UNUSED_PARAMETER") relativeY: Double): Double =
    IOS_CLOSE_SCALE_RESPONSE

/**
 * Exact iOS 27.2 `SBSwitcherGenieAttributes.genieAmount` (`0xa36f7c`, iPhone branch):
 * Maps icon Y position `[0, 1]` into signed Genie amount `[-0.75, +1.0]` (negated on open).
 */
internal fun iosGenieAmountY(relativeY: Double, opening: Boolean): Double {
    val ny = (relativeY.coerceIn(0.0, 1.0) * 2.0 - 1.0).coerceIn(-1.0, 1.0)
    val signed = if (ny >= 0.0) ny else (ny + 1.0) * 0.75 - 0.75
    return if (opening) -signed else signed
}

/**
 * Exact iOS 27.2 `SBSwitcherGenieEffectView._performGenieWithAttributes:` per-row spring response
 * (`0x9f1218`): applies nonlinear sqrt bias across `v in [0, 1]` so the icon-side edge and far
 * edge travel at distinct speeds, producing the liquid Genie teardrop/funnel deformation.
 */
internal fun iosGenieRowResponse(baseResponse: Double, genieY: Double, v: Double, opening: Boolean): Double {
    val clampedV = v.coerceIn(0.0, 1.0)
    val dir = if (opening) -genieY else genieY
    val fy = if (dir >= 0.0) kotlin.math.sqrt(clampedV) else 1.0 - kotlin.math.sqrt(1.0 - clampedV)
    val factor = 1.0 + IOS_GENIE_MULTIPLIER * genieY * (1.0 - 2.0 * fy)
    return (baseResponse * factor).coerceIn(0.09, 0.95)
}

internal fun iosDeckMagnification(depth: Float): Float =
    (1f + depth * IOS_DECK_MAGNIFICATION_SLOPE).coerceAtLeast(0.45f)

internal fun iosDeckTitleAlpha(depth: Float, index: Int, landscape: Boolean = false): Float {
    val negativeDepth = -depth
    val fadeBack = if (index == 0) 1f else 1f - ((negativeDepth - 0.16f) * 8f).coerceIn(0f, 1f)
    val frontOffset = if (landscape) 0.015f else 0.023f
    val frontSlope = if (landscape) 75f else 40f
    val fadeFront = (frontSlope * (negativeDepth - frontOffset)).coerceIn(0f, 1f)
    return (fadeBack * fadeFront).coerceIn(0f, 1f)
}
