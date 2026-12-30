package com.miui.home.model

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherActivityInfo
import android.graphics.drawable.Drawable
import com.miui.home.BuildConfig
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.Typeface
import android.net.Uri
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.LayerDrawable
import androidx.core.graphics.createBitmap
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.zip.ZipFile
import kotlin.math.abs
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser

internal object ThemeIcons {
    private val iconTheme = File("/data/system/theme/icons")

    // MiuiThemeHelper.isDefaultIcon checks the icon component independently of the wallpaper.
    val hasCustomIcons get() = iconTheme.exists()

    private val builtIn = File("/product/media/theme/miui_mod_icons")
    private val animated = File("/system/media/theme/default/dynamicicons")
    private val generated = File("/data/system/theme/ai_icon")
    private val aliases = mapOf(
        "com.xiaomi.market" to "com.miui.supermarket",
        "com.miui.themestore" to "com.android.thememanager",
        "com.xiaomi.misettings" to "com.android.settings",
        "com.miui.securitymanager" to "com.miui.securitycenter"
    )

    fun timeKey(packageName: String, time: LocalDateTime?) = if (time == null) -1 else when (packageName) {
        "com.android.calendar", "com.xiaomi.calendar" -> time.dayOfMonth
        "com.android.deskclock" -> time.hour * 60 + time.minute
        "com.miui.weather2" -> time.hour * 6 + time.minute / 10
        else -> -1
    }

    private val getIcon by lazy {
        if (BuildConfig.FLAVOR != "system") null else runCatching {
            Class.forName("miui.content.res.IconCustomizer").getMethod("getIcon", Context::class.java,
                String::class.java, String::class.java, Integer.TYPE, ApplicationInfo::class.java, java.lang.Boolean.TYPE)
        }.getOrNull()
    }

    // MIUI can replace the launcher drawable with a flat themed bitmap. Read the
    // original adaptive-icon XML so its monochrome layer keeps its own bounds.
    fun monochrome(context: Context, info: LauncherActivityInfo, color: Int): Bitmap? = runCatching {
        val resources = context.packageManager.getResourcesForApplication(info.applicationInfo)
        val icon = info.activityInfo.iconResource.takeIf { it != 0 } ?: info.applicationInfo.icon
        if (icon == 0) return null
        val mask = resources.getXml(icon).use { xml ->
            while (xml.next() != XmlPullParser.END_DOCUMENT) {
                if (xml.eventType != XmlPullParser.START_TAG || xml.name != "monochrome") continue
                val namespace = "http://schemas.android.com/apk/res/android"
                val id = xml.getAttributeResourceValue(namespace, "drawable", 0)
                    .takeIf { it != 0 } ?: xml.getAttributeResourceValue(namespace, "src", 0)
                if (id != 0) return@use resources.getDrawable(id, null)
                if (xml.nextTag() == XmlPullParser.START_TAG) {
                    return@use Drawable.createFromXmlInner(resources, xml, xml, null)
                }
                break
            }
            null
        }?.mutate() ?: return null
        val side = maxOf(mask.intrinsicWidth, mask.intrinsicHeight).coerceIn(144, 256)
        val bitmap = createBitmap(side, side)
        bitmap.eraseColor(color)
        mask.setBounds(0, 0, side, side)
        mask.setTint(Color.BLACK)
        mask.draw(Canvas(bitmap))
        bitmap
    }.getOrNull()

    private fun frameworkIcon(context: Context, info: LauncherActivityInfo): Bitmap? = runCatching {
        val component = info.componentName
        val drawable = getIcon?.invoke(null, context, component.packageName, component.className,
            info.activityInfo.iconResource, info.applicationInfo, false) as? Drawable
        drawable?.let { render(it, normalize = false) }
    }.getOrNull()

    // Matches HyperOS IconCustomizer default theme ratios (62.2dp / 67dp and 47.9dp / 67dp).
    private const val REGULAR_CONTENT_RATIO = 62.2f / 67f
    private const val IRREGULAR_CONTENT_RATIO = 47.9f / 67f
    private const val EDGE_ALPHA_THRESHOLD = 144
    private const val REGULAR_EDGE_ALPHA = 50
    private const val OPAQUE_FRAME_ALPHA = 240
    private const val ICON_STROKE_COLOR = 0x19000000

    internal data class ContentBounds(val left: Int, val top: Int, val right: Int, val bottom: Int) {
        val width get() = right - left + 1
        val height get() = bottom - top + 1
    }

    internal fun measureContentBounds(pixels: IntArray, width: Int, height: Int): ContentBounds? {
        if (width <= 0 || height <= 0 || pixels.size < width * height) return null
        fun rowOpaque(y: Int): Boolean {
            val offset = y * width
            for (x in 0 until width) if ((pixels[offset + x] ushr 24) > EDGE_ALPHA_THRESHOLD) return true
            return false
        }
        fun colOpaque(x: Int): Boolean {
            for (y in 0 until height) if ((pixels[y * width + x] ushr 24) > EDGE_ALPHA_THRESHOLD) return true
            return false
        }
        val top = (0 until height).firstOrNull(::rowOpaque) ?: return null
        val bottom = (height - 1 downTo top).firstOrNull(::rowOpaque) ?: return null
        val left = (0 until width).firstOrNull(::colOpaque) ?: return null
        val right = (width - 1 downTo left).firstOrNull(::colOpaque) ?: return null
        return ContentBounds(left, top, right, bottom)
    }

    internal fun isRegularShape(pixels: IntArray, width: Int, bounds: ContentBounds): Boolean {
        val w = bounds.width.toFloat()
        val h = bounds.height.toFloat()
        if (w < h * 0.8f || h < w * 0.8f) return false
        val xStart = bounds.left + (bounds.right - bounds.left) * 2 / 7
        val xEnd = bounds.left + (bounds.right - bounds.left) * 5 / 7
        val topRow = bounds.top * width
        val bottomRow = bounds.bottom * width
        for (x in xStart until xEnd) {
            if ((pixels[topRow + x] ushr 24) < REGULAR_EDGE_ALPHA ||
                (pixels[bottomRow + x] ushr 24) < REGULAR_EDGE_ALPHA) return false
        }
        val yStart = bounds.top + (bounds.bottom - bounds.top) * 2 / 7
        val yEnd = bounds.top + (bounds.bottom - bounds.top) * 5 / 7
        for (y in yStart until yEnd) {
            val row = y * width
            if ((pixels[row + bounds.left] ushr 24) < REGULAR_EDGE_ALPHA ||
                (pixels[row + bounds.right] ushr 24) < REGULAR_EDGE_ALPHA) return false
        }
        return true
    }

    internal fun hasOpaqueFrame(pixels: IntArray, width: Int, height: Int): Boolean {
        if (width <= 0 || height <= 0 || pixels.size < width * height) return false
        val xStart = width * 2 / 7
        val xEnd = width * 5 / 7
        val bottomRow = (height - 1) * width
        for (x in xStart until xEnd) {
            if ((pixels[x] ushr 24) < OPAQUE_FRAME_ALPHA ||
                (pixels[bottomRow + x] ushr 24) < OPAQUE_FRAME_ALPHA) return false
        }
        val yStart = height * 2 / 7
        val yEnd = height * 5 / 7
        for (y in yStart until yEnd) {
            val row = y * width
            if ((pixels[row] ushr 24) < OPAQUE_FRAME_ALPHA ||
                (pixels[row + width - 1] ushr 24) < OPAQUE_FRAME_ALPHA) return false
        }
        return true
    }

    internal fun contentScaleRatio(
        targetSize: Int,
        sourceWidth: Int,
        sourceHeight: Int,
        bounds: ContentBounds,
        regular: Boolean,
        fullMask: Boolean = true,
    ): Float {
        val contentWidth = minOf(sourceWidth, bounds.width).toFloat().coerceAtLeast(1f)
        val contentHeight = minOf(sourceHeight, bounds.height).toFloat().coerceAtLeast(1f)
        val box = when {
            !regular -> targetSize * IRREGULAR_CONTENT_RATIO
            fullMask -> targetSize.toFloat()
            else -> targetSize * REGULAR_CONTENT_RATIO
        }
        return minOf(box / contentWidth, box / contentHeight)
    }

    // HyperOS default ConfigIconMask from /system/media/theme/default/icons/transform_config.xml.
    private fun hyperMaskPath(size: Float): Path {
        val s = size / 100f
        return Path().apply {
            moveTo(0f, 42.7f * s)
            cubicTo(0f, 27.7f * s, 0f, 20.3f * s, 2.9f * s, 14.6f * s)
            cubicTo(5.5f * s, 9.5f * s, 9.5f * s, 5.5f * s, 14.6f * s, 2.9f * s)
            cubicTo(20.3f * s, 0f, 27.7f * s, 0f, 42.7f * s, 0f)
            lineTo(57.3f * s, 0f)
            cubicTo(72.3f * s, 0f, 79.7f * s, 0f, 85.4f * s, 2.9f * s)
            cubicTo(90.5f * s, 5.5f * s, 94.5f * s, 9.5f * s, 97.1f * s, 14.6f * s)
            cubicTo(100f * s, 20.3f * s, 100f * s, 27.7f * s, 100f * s, 42.7f * s)
            lineTo(100f * s, 57.3f * s)
            cubicTo(100f * s, 72.3f * s, 100f * s, 79.7f * s, 97.1f * s, 85.4f * s)
            cubicTo(94.5f * s, 90.5f * s, 90.5f * s, 94.5f * s, 85.4f * s, 97.1f * s)
            cubicTo(79.7f * s, 100f * s, 72.3f * s, 100f * s, 57.3f * s, 100f * s)
            lineTo(42.7f * s, 100f * s)
            cubicTo(27.7f * s, 100f * s, 20.3f * s, 100f * s, 14.6f * s, 97.1f * s)
            cubicTo(9.5f * s, 94.5f * s, 5.5f * s, 90.5f * s, 2.9f * s, 85.4f * s)
            cubicTo(0f, 79.7f * s, 0f, 72.3f * s, 0f, 57.3f * s)
            close()
        }
    }

    private fun renderAdaptive(background: Drawable?, foreground: Drawable?, size: Int): Bitmap {
        val bitmap = createBitmap(size, size)
        val canvas = Canvas(bitmap)
        val extra = (size * AdaptiveIconDrawable.getExtraInsetFraction()).toInt()
        val expanded = Rect(-extra, -extra, size + extra, size + extra)
        fun drawLayer(layer: Drawable?) {
            if (layer == null) return
            val saved = layer.copyBounds()
            layer.bounds = expanded
            layer.draw(canvas)
            layer.bounds = saved
        }
        drawLayer(background)
        drawLayer(foreground)
        return bitmap
    }

    // Mirror IconCustomizer.composeIconForDefaultIcon: scale irregular/no-background artwork
    // inside a white ConfigIconMask backplate with a 1px hairline stroke.
    private fun composeDefaultIcon(source: Bitmap, size: Int): Bitmap {
        val readable = if (source.config == Bitmap.Config.ARGB_8888) source
        else source.copy(Bitmap.Config.ARGB_8888, false) ?: source
        val sw = readable.width
        val sh = readable.height
        val pixels = IntArray(sw * sh)
        readable.getPixels(pixels, 0, sw, 0, 0, sw, sh)
        val bounds = measureContentBounds(pixels, sw, sh)
        val scale = if (bounds != null) {
            val regular = isRegularShape(pixels, sw, bounds)
            contentScaleRatio(size, sw, sh, bounds, regular, fullMask = true)
        } else {
            minOf(size.toFloat() / sw.coerceAtLeast(1), size.toFloat() / sh.coerceAtLeast(1))
        }
        val centerX = if (bounds != null) (bounds.left + bounds.right + 1) * 0.5f else sw * 0.5f
        val centerY = if (bounds != null) (bounds.top + bounds.bottom + 1) * 0.5f else sh * 0.5f
        val drawLeft = size * 0.5f - centerX * scale
        val drawTop = size * 0.5f - centerY * scale
        val drawRight = drawLeft + sw * scale
        val drawBottom = drawTop + sh * scale

        val white = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.WHITE
        }
        val srcIn = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        }
        val mask = hyperMaskPath(size.toFloat())
        val content = createBitmap(size, size)
        Canvas(content).apply {
            drawPath(mask, white)
            drawBitmap(readable, null, android.graphics.RectF(drawLeft, drawTop, drawRight, drawBottom), srcIn)
        }
        val result = createBitmap(size, size)
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = ICON_STROKE_COLOR
            strokeWidth = 1f
        }
        val strokeMask = hyperMaskPath((size - 1).coerceAtLeast(1).toFloat())
        Canvas(result).apply {
            drawPath(mask, white)
            drawBitmap(content, 0f, 0f, null)
            save()
            translate(0.5f, 0.5f)
            drawPath(strokeMask, stroke)
            restore()
        }
        content.recycle()
        if (readable !== source) readable.recycle()
        return result
    }

    fun render(drawable: Drawable, normalize: Boolean = true): Bitmap {
        if (hasCustomIcons) return drawable.toIconBitmap()
        val size = maxOf(drawable.intrinsicWidth, drawable.intrinsicHeight).coerceIn(144, 256)
        if (drawable is AdaptiveIconDrawable) {
            val rendered = renderAdaptive(drawable.background, drawable.foreground, size)
            val pixels = IntArray(size * size)
            rendered.getPixels(pixels, 0, size, 0, 0, size, size)
            if (hasOpaqueFrame(pixels, size, size)) return rendered
            return composeDefaultIcon(rendered, size).also { rendered.recycle() }
        }
        val raw = drawable.toIconBitmap()
        if (!normalize) return raw
        return composeDefaultIcon(raw, size).also { if (it !== raw) raw.recycle() }
    }

    fun load(context: Context, info: LauncherActivityInfo, time: LocalDateTime?): Bitmap? {
        // Let IconCustomizer resolve component, package and fallback artwork under the
        // active pack's own rules before any stock layers can replace the result.
        if (hasCustomIcons) return frameworkIcon(context, info)
        val component = info.componentName
        val pkg = component.packageName
        val candidates = listOfNotNull(component.className, pkg, aliases[pkg]).distinct()
        val generatedIcon = File(generated, "$pkg.png")
        if (generatedIcon.canRead()) return BitmapFactory.decodeFile(generatedIcon.path)
        if (time != null && timeKey(pkg, time) >= 0 && animated.canRead()) {
            val dynamic = runCatching { renderDynamic(context, pkg, time) }.getOrNull()
            if (dynamic != null) return dynamic
        }
        for (name in candidates) {
            val directory = File(builtIn, "dynamic/$name")
            if (!directory.isDirectory) continue
            val layers = buildList {
                for (level in 0 until 5) {
                    val source = File(directory, "$level.png")
                    if (!source.isFile) break
                    val bitmap = BitmapFactory.decodeFile(source.path) ?: break
                    add(BitmapDrawable(context.resources, bitmap))
                }
            }
            if (layers.size >= 2) {
                val foreground = LayerDrawable(layers.drop(1).toTypedArray())
                return renderAdaptive(layers.first(), foreground, 256)
            }
        }
        frameworkIcon(context, info)?.let { return it }
        for (name in candidates) {
            val file = File(builtIn, "$name.png")
            if (file.isFile) return BitmapFactory.decodeFile(file.path)
        }
        return null
    }

    internal data class LargeArtwork(val image: Bitmap, val masked: Boolean)

    val largeIconRevision = MutableStateFlow(0L)

    fun refreshLargeIcons() {
        largeIconRevision.update { it + 1 }
    }

    internal fun largeIcon(context: Context, entry: AppEntry, mode: String, shape: String): LargeArtwork? {
        val root = File("/data/system/theme/large_icons")
        val userId = android.os.Process.myUid() / 100000
        val config = File(root, "$userId/apps/$mode/runtime_largeicon.config")
        if (!config.canRead() || config.length() !in 1L..2_000_000L) return null
        val map = JSONObject(config.readText())
        val primary = entry.packageName
        val full = "$primary-${entry.key.component.className}"
        val record = map.optJSONObject(full) ?: map.optJSONObject(primary)
            ?: map.keys().asSequence().mapNotNull { map.optJSONObject(it) }.firstOrNull {
                it.optString("associatedPackage").split(',').any { alias -> alias.trim() in setOf(primary, full) }
            } ?: return null
        val location = record.optString("path").takeIf { it.isNotEmpty() } ?: return null
        val resource = File(location).canonicalFile
        if (!resource.path.startsWith(root.canonicalPath + "/")) return null
        val directory = File(resource, shape).canonicalFile
        if (directory.parentFile != resource) return null
        val pkg = record.optString("packageName", primary)
        if ('/' in pkg) return null
        val density = context.resources.displayMetrics.densityDpi
        val directories = File(directory, "res").listFiles().orEmpty().filter { it.isDirectory }
            .sortedBy { folder ->
                val dpi = when {
                    "nxhdpi" in folder.name -> 520
                    "xxxhdpi" in folder.name -> 640
                    "xxhdpi" in folder.name -> 480
                    "xhdpi" in folder.name -> 320
                    "hdpi" in folder.name -> 240
                    else -> 160
                }
                abs(dpi - density)
            }
        val image = directories.asSequence().map { File(it, "$pkg.png") }.firstOrNull { it.isFile }
            ?: listOf("animating_icons/$pkg/quietImage.png", "fancy_icons/$pkg/quietImage.png",
                "layer_animating_icons/$pkg/quietImage.png", "quietImage.png")
                .map { File(directory, it) }.firstOrNull { it.isFile } ?: return null
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(image.path, options)
        if (options.outWidth <= 0 || options.outHeight <= 0) return null
        options.inJustDecodeBounds = false
        options.inSampleSize = 1
        while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize > 1024) options.inSampleSize *= 2
        val bitmap = BitmapFactory.decodeFile(image.path, options) ?: return null
        return LargeArtwork(bitmap, enableIconMask(File(resource, "transform_config.xml")))
    }

    private fun enableIconMask(config: File): Boolean {
        if (config.length() !in 1..262144L) return true
        return runCatching {
            config.inputStream().use { input ->
                val xml = android.util.Xml.newPullParser()
                xml.setInput(input, null)
                while (xml.next() != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
                    if (xml.eventType == org.xmlpull.v1.XmlPullParser.START_TAG && xml.name == "Config" &&
                        xml.getAttributeValue(null, "name") == "enableIconMask") {
                        return@use xml.getAttributeValue(null, "value") != "false"
                    }
                }
                true
            }
        }.getOrDefault(true)
    }

    // The theme's 351 px design canvas extends beyond the 234 px visible viewport.
    private fun renderDynamic(context: Context, pkg: String, time: LocalDateTime): Bitmap? = ZipFile(animated).use { zip ->
        fun layer(path: String): Bitmap? {
            val file = zip.getEntry("layer_animating_icons/$pkg/$path") ?: return null
            return zip.getInputStream(file).use { BitmapFactory.decodeStream(it) }
        }
        val bg = layer("0/fancy/bg.png") ?: return null
        val bitmap = Bitmap.createBitmap(234, 234, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.translate(117f, 117f)
        fun draw(image: Bitmap, y: Float = 0f, rotation: Float = 0f) {
            canvas.save()
            canvas.rotate(rotation)
            canvas.drawBitmap(image, -image.width * .5f, y - image.height * .5f, paint)
            canvas.restore()
        }
        draw(bg)
        if (pkg == "com.miui.weather2") {
            val degrees = listOf("actualWeatherData/4", "weatherData/4/").firstNotNullOfOrNull { path ->
                runCatching {
                    context.contentResolver.query(Uri.parse("content://weather/$path"), null, null, null, null)?.use { cursor ->
                        if (!cursor.moveToFirst()) return@use null
                        val value = cursor.getString(cursor.getColumnIndexOrThrow("temperature")) ?: return@use null
                        Regex("-?[0-9]+").find(value)?.value?.toIntOrNull()
                    }
                }.getOrNull()
            } ?: return null
            draw(layer("1/fancy/bg.png") ?: return null)
            var x = -bg.width * (84f / 351f)
            val y = -bg.height * (102f / 351f)
            for (character in "$degrees°") {
                val digit = layer("1/fancy/num_$character.png") ?: return null
                canvas.drawBitmap(digit, x, y, paint)
                x += digit.width
            }
        } else if (pkg == "com.android.deskclock") {
            draw(layer("1/fancy/bg.png") ?: return null)
            draw(layer("1/fancy/m.png") ?: return null, rotation = time.minute * 6f)
            draw(layer("1/fancy/h.png") ?: return null, rotation = time.hour % 12 * 30f + time.minute / 2f)
        } else {
            draw(layer("1/fancy/num_${time.dayOfMonth}.png") ?: return null, 18f)
            paint.color = Color.rgb(52, 130, 255)
            paint.typeface = Typeface.create("mipro-semibold", Typeface.NORMAL)
            paint.textAlign = Paint.Align.CENTER
            paint.textSize = 44f
            val label = time.format(DateTimeFormatter.ofPattern("E"))
            paint.textScaleX = minOf(1f, 190f / paint.measureText(label))
            canvas.drawText(label, 0f, -72f - (paint.ascent() + paint.descent()) * .5f, paint)
        }
        bitmap
    }
}
