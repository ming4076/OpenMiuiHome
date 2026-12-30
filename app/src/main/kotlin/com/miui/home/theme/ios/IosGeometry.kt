package com.miui.home.theme.ios

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntSize
import com.miui.home.model.Grid
import com.miui.home.model.HomeState
import com.miui.home.model.Item
import com.miui.home.model.ItemType
import com.miui.home.model.Preference
import com.miui.home.model.Workspace
import com.miui.home.model.rotateTablet
import com.miui.home.model.tabletGrid
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private val phoneGrid = Grid(4, 6, dockCapacity = 4)

/** SBIconLocationFloatingDock counts user and utility icons separately from recent suggestions. */
internal fun iosPadGrid(width: Float, height: Float): Grid {
    val short = min(width, height)
    val long = max(width, height)
    val seats = when {
        short >= 1024f && long >= 1366f -> 26
        short < 768f || short < 820f && long >= 1133f -> 16
        else -> 20
    }
    return tabletGrid(width > height).copy(dockCapacity = seats)
}

/** SBHDefaultIconListLayoutProvider's miniature grid in the folder icon's local pixels. */
internal fun iosFolderSlots(size: IntSize, unit: Float, rtl: Boolean, pad: Boolean = false): List<Rect> {
    val count = if (pad) 4 else 3
    // configureFolderIconConfiguration selects 11+3 at 68/76 pt and 12+3.5 at 83.5 pt.
    val wide = pad && min(size.width, size.height) >= 80f * unit
    val side = if (!pad) 13f else if (wide) 12f else 11f
    val step = if (!pad) 16f else if (wide) 15.5f else 14f
    val scale = min(unit, min(size.width, size.height) / (side + step * (count - 1)))
    val edge = (side * scale).roundToInt().coerceAtLeast(1)
    val pitch = step * scale
    val midpoint = (count - 1) * .5f
    return List(count * count) { index ->
        val column = if (rtl) count - 1 - index % count else index % count
        val x = ((size.width - edge) * .5f + (column - midpoint) * pitch).roundToInt().toFloat()
        val y = ((size.height - edge) * .5f + (index / count - midpoint) * pitch).roundToInt().toFloat()
        Rect(x, y, x + edge, y + edge)
    }
}

/**
 * Assign the closed preview to the visible folder page. Reserve identity matches first:
 * a predicted icon may belong to another page, and a large preview may exceed nine slots.
 * Null entries are page-only icons. Trailing entries are preview-only icons.
 */
internal fun iosFolderPreviewIndices(preview: List<Long>, page: List<Long>): List<Int?> {
    val remaining = preview.indices.associateByTo(linkedMapOf()) { preview[it] }
    val matches = page.map { remaining.remove(it) }
    val unmatched = remaining.values.iterator()
    return buildList {
        for (slot in matches) {
            add(slot ?: if (unmatched.hasNext()) unmatched.next() else null)
        }
        for (slot in unmatched) add(slot)
    }
}

// Phone edge-scroll trigger zone along the leading and trailing screen borders (30 pt).
internal fun iosDragEdge(x: Float, width: Float, unit: Float): Int = when {
    x < 30f * unit -> -1
    x > width - 30f * unit -> 1
    else -> 0
}

internal fun iosDragPeek(progress: Float): Float {
    val t = progress.coerceIn(0f, 1f)
    return 40f * (.3f * t + .7f * t * t * t)
}

/** The primary coordinates stay in favorites. Only the themed copy is edited on this surface. */
internal fun HomeState.withIosLayout(padGrid: Grid? = null, rtl: Boolean = false): HomeState {
    val key = if (padGrid == null) "$appearance:$mode" else "$appearance:pad:$mode"
    if (layoutOverride != null || key !in Preference.appearanceLayouts) return this
    val saved = savedLayouts[key]
    val projected = when {
        padGrid != null -> (saved ?: workspace.compactIosIcons()).rotateTablet(padGrid, rtl)
        saved == null -> workspace.iosPhoneGrid()
        // The persistent grid format stores columns and rows only.
        saved.grid.columns == phoneGrid.columns && saved.grid.rows == phoneGrid.rows ->
            saved.copy(grid = phoneGrid).arrange()
        else -> saved
    }
    var updated = preferences
    if (saved == null) {
        val prefix = "widget_stack_top_id_${mode}_"
        for ((name, value) in preferences) {
            if (name.startsWith(prefix)) updated = updated + ("widget_stack_top_id_${key}_${name.removePrefix(prefix)}" to value)
        }
    }
    return copy(
        workspace = projected,
        preferences = updated,
        savedLayouts = savedLayouts - key + (mode to workspace),
        layoutOverride = key,
    )
}

private fun Workspace.compactIosIcons(): Workspace = copy(
    items = items.map { item ->
        when {
            item.expandedFolder -> item.copy(type = ItemType.FOLDER, spanX = 1, spanY = 1)
            item.isLargeIcon -> item.copy(spanX = 1, spanY = 1, attributes = item.attributes - "iconType")
            else -> item
        }
    },
)

private fun Workspace.iosPhoneGrid(): Workspace {
    // Keep bindings and container IDs intact, including legacy widgets that require a wider grid.
    if (items.any { it.isWidget && !it.isSyncClock && (it.spanX > phoneGrid.columns || it.spanY > phoneGrid.rows) }) {
        return this
    }
    val compact = compactIosIcons()
    val reflow = grid.columns != phoneGrid.columns || grid.rows != phoneGrid.rows || compact.items != items
    return compact.copy(grid = phoneGrid).arrange(compact = reflow).trimPages()
}

internal data class IosDesktopMetrics(
    val iconSize: Float,
    val cellWidth: Float,
    val rowHeight: Float,
    val gridLeft: Float,
    val gridTop: Float,
    val dockRect: Rect,
    val dockCornerRadius: Float,
    val dockInnerPadding: Float,
    val indicatorCenterY: Float,
    val labelSizePx: Float,
    val labelGapPx: Float,
    val firstIconTop: Float,
    val widgetOvershoot: Float,
    val widgetSide: Float = 0f,
    val floatingDock: IosFloatingDock? = null,
) {
    val iconCornerRadius: Float get() = iconSize * IOS_ICON_CORNER_RATIO
    // SBHDefaultWidgetContinuousCornerRadius always starts from the small widget canvas.
    val padWidgetCornerRadius: Float? get() = if (floatingDock == null) null else widgetSide * IOS_WIDGET_CORNER_RATIO
    val dockCenterY: Float get() = dockRect.center.y
    val firstIconLeft: Float get() = gridLeft + (cellWidth - iconSize) * .5f
    val smallWidgetWidth: Float get() = if (floatingDock == null) cellWidth + iconSize + widgetOvershoot else widgetSide

    fun desktopBounds(item: Item): Rect {
        if (floatingDock != null && (item.isWidget || item.spanX > 1 || item.spanY > 1)) {
            val left = gridLeft + (item.cell.x + .5f) * cellWidth - widgetSide * .5f
            val top = gridTop + (item.cell.y + .5f) * rowHeight - widgetSide * .5f
            return Rect(left, top, left + widgetSide + (item.spanX - 1) * cellWidth,
                top + widgetSide + (item.spanY - 1) * rowHeight)
        }
        val extra = if (item.spanX > 1) widgetOvershoot else 0f
        val x = firstIconLeft + item.cell.x * cellWidth - extra * .5f
        val y = firstIconTop + item.cell.y * rowHeight
        val width = (item.spanX - 1) * cellWidth + iconSize + extra
        val height = (item.spanY - 1) * rowHeight + iconSize
        return Rect(x, y, x + width, y + height)
    }

    fun dockIconX(index: Int, count: Int): Float {
        floatingDock?.let { return it.forCount(count).iconX(index) }
        val slots = max(count, phoneGrid.dockCapacity)
        val span = dockRect.width - dockInnerPadding * 2f - dockIconSize(count)
        val step = span.coerceAtLeast(0f) / (slots - 1)
        return dockRect.center.x + (index - (count - 1) / 2f) * step
    }

    fun dockIconSize(count: Int): Float {
        floatingDock?.let { return it.forCount(count).icon }
        if (count <= phoneGrid.dockCapacity) return iconSize
        return min(iconSize, (dockRect.width - dockInnerPadding * 2f) / count * .9f).coerceAtLeast(1f)
    }

    companion object {
        fun compute(
            size: IntSize,
            unit: Float,
            statusBar: Int,
            navigationBar: Int,
            columns: Int,
            rows: Int,
            displayCornerRadiusPx: Float = 44f * unit,
        ): IosDesktopMetrics {
            val safeUnit = unit.coerceAtLeast(.01f)
            val cols = columns.coerceAtLeast(1)
            val rowCount = rows.coerceAtLeast(1)
            val width = size.width.coerceAtLeast(1).toFloat()
            val height = (size.height - navigationBar).coerceAtLeast(1).toFloat()
            val widthDp = width / safeUnit
            val radiusDp = displayCornerRadiusPx / safeUnit
            val wideCorners = radiusDp >= 58f
            val modern = radiusDp >= 52f
            val iconDp = when {
                widthDp >= 418f -> 68f
                widthDp >= 374f -> 64f
                widthDp >= 350f -> 60f
                else -> 56f
            }
            val sideDp = when {
                wideCorners && widthDp >= 400f -> 17f
                widthDp >= 418f || modern && widthDp < 388f -> 14f
                widthDp >= 388f -> 12f
                widthDp < 350f -> 8f
                else -> 10f
            }
            val usable = (height - statusBar).coerceAtLeast(1f)
            // Short windows need a smaller vertical scale to reserve the label and search lanes.
            val verticalUnit = min(safeUnit, usable / ((iconDp + 22f) * rowCount + iconDp + 146f))
            val side = (sideDp * verticalUnit).roundToInt().toFloat()
            val maxByWidth = (width - (cols + 1) * 12f * safeUnit) / cols
            val icon = min(iconDp * verticalUnit, maxByWidth)
                .roundToInt().coerceAtLeast(1).toFloat()

            // SBHCalculateHorizontalInsetWithDynamicMargins and the pixel-rounded inter-column gap.
            val listInset = ((width - cols * icon) * 1.04f / (cols + 1)).roundToInt().toFloat()
            val gap = ((width - listInset * 2f - icon * cols) / (cols - 1).coerceAtLeast(1)).coerceAtLeast(0f)
            val cell = icon + gap
            val extraInset = if (wideCorners || modern && widthDp < 414f) (icon * .1f).roundToInt().toFloat() else 0f
            val pad = (listInset + extraInset - side).coerceIn(0f, 24f * verticalUnit)
            val dockBottom = height - side
            val dock = Rect(side, dockBottom - icon - 2f * pad, maxOf(side + 1f, width - side), dockBottom)
            val adjustment = when {
                wideCorners -> 6f
                modern -> 2f
                else -> 0f
            }
            val concentric = max(displayCornerRadiusPx - side, icon * IOS_ICON_CORNER_RATIO + listInset - side)
            val radius = (concentric - adjustment * safeUnit).coerceIn(0f, dock.height * .5f)
            val label = min(12f * verticalUnit, icon * .22f)
            val caption = label * 1.66f
            val topPadding = when {
                wideCorners -> 28f
                modern -> 21f
                widthDp < 388f -> 17f
                else -> 20f
            }
            val top = statusBar + topPadding * verticalUnit
            val pillMargin = if (wideCorners) 20f else 12.667f
            val indicator = dock.top - (15f + pillMargin) * verticalUnit

            // SBHDefaultWidgetOvershootForOrientation widens each edge by 6% of one icon.
            val fullOvershoot = (icon * .06f).roundToInt() * 2f
            val pitch = icon + floor(gap)
            val available = (dock.top - top).coerceAtLeast(1f)
            val occupancy = ((rowCount - 1) * (pitch + fullOvershoot) + icon) / available
            val overshoot = when {
                occupancy >= .95f -> 0f
                occupancy >= .90f -> (fullOvershoot * .25f).roundToInt() * 2f
                else -> fullOvershoot
            }
            val rowLimit = (indicator - 22f * verticalUnit - top - icon - caption) / (rowCount - 1).coerceAtLeast(1)
            // Distribute only the extra height of displays taller than the phone reference canvas.
            val surplus = (height - width * (874f / 402f)).coerceAtLeast(0f) / (rowCount + 1)
            val row = min(pitch + overshoot + surplus, rowLimit).coerceAtLeast(1f)
            val firstTop = top + min(surplus, (rowLimit - row).coerceAtLeast(0f))
            return IosDesktopMetrics(
                iconSize = icon,
                cellWidth = cell,
                rowHeight = row,
                gridLeft = listInset - gap * .5f,
                gridTop = firstTop - (row - icon - caption) * .5f,
                dockRect = dock,
                dockCornerRadius = radius.roundToInt().toFloat(),
                dockInnerPadding = pad,
                indicatorCenterY = indicator,
                labelSizePx = label,
                labelGapPx = label / 3f,
                firstIconTop = firstTop,
                widgetOvershoot = overshoot,
            )
        }
    }
}
