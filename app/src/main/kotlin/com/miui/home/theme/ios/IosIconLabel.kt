package com.miui.home.theme.ios

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Paint
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.LayerOutsets
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.core.graphics.createBitmap
import io.github.neoruaa.glasmio.core.IosTypography
import kotlin.math.ceil
import kotlin.math.roundToInt

@Composable
internal fun IosIconLabel(text: String, size: TextUnit, modifier: Modifier, color: Color, newInstall: Boolean = false) {
    val style = IosTypography.caption1.copy(
        color = color,
        fontSize = size,
        lineHeight = size * 1.33f,
        fontWeight = FontWeight.Medium,
        textAlign = TextAlign.Center,
    )
    val layout = remember(text) { mutableStateOf<TextLayoutResult?>(null) }
    val ink = androidx.compose.runtime.rememberUpdatedState(color)
    val caption: @Composable (Modifier) -> Unit = { placement ->
        BasicText(text, placement.then(remember(layout) { Modifier.legibility({ ink.value }) { layout.value } }),
            style = style, maxLines = 1, overflow = TextOverflow.Ellipsis, onTextLayout = { layout.value = it })
    }
    if (newInstall) {
        Row(modifier.wrapContentWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(4.5.dp).background(Color(0xFF35B4FE), CircleShape))
            Spacer(Modifier.width(3.dp))
            caption(Modifier.weight(1f, fill = false))
            Spacer(Modifier.width(7.5.dp))
        }
    } else caption(modifier)
}

// PLKLegibilityDescriptor's default light/dark foreground recipes share a single glyph mask.
private val radii = floatArrayOf(32f, 16f, 8f, 4f, 2f)
private val opacities = floatArrayOf(.875f, .76563f, .66993f, .58619f, 1f)
private val maskPadding = radii.max().roundToInt()

// SBIconLabelImage keeps its alignment rect separate from the padded legibility image.
// Fractional alpha promotes the caption to an offscreen layer. Cover the full point-sized
// mask, including the final partial point rounded up when rasterizing its glyphs.
internal val iosLabelOutsets = LayerOutsets((maskPadding + 1).dp)

private fun Modifier.legibility(ink: () -> Color, layout: () -> TextLayoutResult?) = drawWithCache {
    val label = layout() ?: return@drawWithCache onDrawBehind {}
    if (size.isEmpty() || !size.width.isFinite() || !size.height.isFinite() || density <= 0f) {
        return@drawWithCache onDrawBehind {}
    }
    val pad = maskPadding
    val glyphWidth = ceil(size.width / density).toInt().coerceAtLeast(1)
    val glyphHeight = ceil(size.height / density).toInt().coerceAtLeast(1)
    val maskWidth = glyphWidth + pad * 2
    val maskHeight = glyphHeight + pad * 2
    // Cache only coverage at point resolution. Moving a page now draws one texture
    // per caption, and the foreground text stays at native display resolution.
    val glyph = createBitmap(glyphWidth, glyphHeight, Bitmap.Config.ALPHA_8)
    val mask = createBitmap(maskWidth, maskHeight, Bitmap.Config.ALPHA_8)
    try {
        val canvas = Canvas(glyph.asImageBitmap())
        canvas.scale(1f / density, 1f / density)
        label.multiParagraph.paint(canvas, color = Color.White)
        val target = android.graphics.Canvas(mask)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        for (index in radii.indices) {
            // A text shadow pass also paints the original glyph, which leaves a hard dark outline.
            paint.maskFilter = BlurMaskFilter(radii[index], BlurMaskFilter.Blur.NORMAL)
            paint.alpha = (opacities[index] * 255f).roundToInt()
            target.drawBitmap(glyph, pad.toFloat(), pad + 1f, paint)
        }
    } finally {
        glyph.recycle()
    }
    val image = mask.asImageBitmap()
    val inset = (-pad * density).roundToInt()
    val extent = IntSize((maskWidth * density).roundToInt(), (maskHeight * density).roundToInt())
    val darkFilter = ColorFilter.tint(Color.Black.copy(.4f))
    val lightFilter = ColorFilter.tint(Color.White.copy(.75f))
    onDrawBehind {
        val filter = if (ink() == Color.Black) lightFilter else darkFilter
        drawImage(image, dstOffset = IntOffset(inset, inset), dstSize = extent, colorFilter = filter)
    }
}
