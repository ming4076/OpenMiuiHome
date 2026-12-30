package com.miui.home.theme.ios

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.maxLengthTrim
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyant.capsule.ContinuousRoundedRectangle
import com.miui.home.R
import com.miui.home.launcher.badgeKey
import com.miui.home.model.Catalog
import com.miui.home.model.HomeState
import com.miui.home.model.Item
import com.miui.home.model.ItemType
import com.miui.home.model.Preference
import com.miui.home.ui.AppIcon
import com.miui.home.ui.FolderDropZone
import com.miui.home.ui.FolderMotion
import com.miui.home.ui.FolderSlots
import com.miui.home.ui.folderCellBounds
import com.miui.home.ui.Geometry
import com.miui.home.ui.IconLabel
import com.miui.home.ui.Interactions
import com.miui.home.ui.folderPreview
import com.miui.home.ui.itemBounds
import com.miui.home.ui.itemTitle
import com.miui.home.ui.rememberVisibleChildren
import com.miui.home.ui.shortcutPress
import com.miui.home.ui.workspaceRadius
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.ui.GlasmioPageControl
import io.github.neoruaa.glasmio.ui.GlasmioPageControlBackgroundStyle
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Compact 1x1 iOS 27.2 folder icon (`SBFolderIconImageView.applyGlass` +
 * `configureFolderIconConfiguration` uses the same grid for the resting icon and the flight).
 */
@Composable
internal fun IosFolderIcon(
    folder: Item,
    children: List<Item>,
    catalog: Catalog,
    width: Dp,
    height: Dp,
    metrics: Geometry,
    modifier: Modifier = Modifier,
    interaction: Interactions? = null,
    badges: Map<String, Int> = emptyMap(),
    onOpen: () -> Unit,
) {
    val density = LocalDensity.current.density
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val side = minOf(width, height)
    val radius = side * IOS_ICON_CORNER_RATIO
    val size = IntSize((width.value * density).roundToInt(), (height.value * density).roundToInt())
    val unit = metrics.unit
    val slots = remember(size, unit, rtl, metrics.tablet) { iosFolderSlots(size, unit, rtl, metrics.tablet) }
    val preview = remember(children, slots.size) { children.take(slots.size) }
    if (interaction != null) {
        DisposableEffect(interaction, folder.id, preview, slots) {
            val positions = preview.mapIndexed { index, item -> item.id to slots[index] }.toMap()
            interaction.folderPreviews[folder.id] = positions
            onDispose { interaction.folderPreviews.remove(folder.id, positions) }
        }
    }
    val totalBadges = remember(children, badges, catalog) {
        if (badges.isEmpty()) 0 else children.mapNotNull { catalog.resolve(it) }
            .distinctBy { it.packageName to it.key.profile }
            .sumOf { badges[badgeKey(it.packageName, it.key.profile)]?.coerceAtMost(1000) ?: 0 }
    }
    val iconShape = remember(radius) { ContinuousRoundedRectangle(radius) }
    Box(modifier.size(width, height)) {
        IosDesktopGlass(Modifier.fillMaxSize(), iconShape, IosGlass.Folder, clipForeground = false, onClick = onOpen) {
            preview.forEachIndexed { index, child ->
                val slot = slots[index]
                key(child.id) {
                    // The same full-resolution face and transform are used by the zoom animator.
                    AppIcon(catalog.resolve(child), side, Modifier.align(Alignment.Center).graphicsLayer {
                        translationX = slot.center.x - this.size.width / 2f
                        translationY = slot.center.y - this.size.height / 2f
                        scaleX = slot.width / this.size.width.coerceAtLeast(1f)
                        scaleY = scaleX
                    }, item = child)
                }
            }
        }
        if (totalBadges > 0) IosNotificationBadge(totalBadges, side)
    }
}

/**
 * Expanded iOS 27.2 `SBFloatyFolderView` (`0x1f8a0d1e8`, `SBFolderBackgroundView.updateGlass`):
 * - Continuous width / height / corner-radius morph of the Clear Liquid Glass card (NO non-uniform
 *   stretch and NO alpha fade discontinuity at close; `alpha = 1f` throughout `0..1`)
 * - Icons travel individually with strictly uniform scale (`scaleX == scaleY`) between their exact
 *   closed folder preview slots and expanded grid cells with ZERO inner clip (only the outer
 *   continuously morphing glass container clips them, both during open/close flight and page swipes)
 * - Page indicator centered inside the bottom `pageControlAreaHeight` strip of the folder card
 * - Centered `34 sp` editable folder title above the expanded card
 */
@Composable
internal fun IosFolderSurface(
    ui: Interactions,
    folder: Item,
    state: HomeState,
    catalog: Catalog,
    metrics: Geometry,
    motion: FolderMotion,
) {
    val children = rememberVisibleChildren(state, catalog, folder.id)
    val ordered = folderPreview(folder, children, catalog)
    val badges by ui.home.badges.collectAsStateWithLifecycle()
    val downloads by ui.home.downloads.collectAsStateWithLifecycle()
    val closing = folder.id != ui.folderId
    val density = metrics.density
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl

    val source = remember(folder.id, folder.cell, metrics.size, metrics.iosMetrics, rtl) {
        val slot = ui.workspaceBounds(folder)
        (slot ?: ui.bounds[folder.id])?.takeIf { !it.isEmpty }
            ?: metrics.mirrorIosBounds(metrics.desktopBounds(folder, metrics.showLabel(folder)))
    }
    val sourceWidthDp = (source.width / density).dp
    val sourceHeightDp = (source.height / density).dp
    val sourceRadiusDp = workspaceRadius(folder, sourceWidthDp, sourceHeightDp)

    val unit = metrics.unit / density
    val desktopIconDp = (metrics.icon / density).dp
    val pitch = (metrics.cellWidth / density).dp
    val screenWidth = (metrics.size.width / density).dp
    val screenHeight = (metrics.size.height / density).dp
    val pad = metrics.tablet
    val largePad = pad && metrics.grid.dockCapacity == 26
    val columns = if (pad) 4 else 3
    val capacity = columns * columns
    // configureFloatyFolderConfiguration overrides the calculated phone bounds with
    // a square on iPad. The caption and the page indicator live outside the icon rows.
    val reference = if (largePad) 617.dp else 487.dp
    val cardWidthDp = if (pad) {
        minOf(reference, screenWidth - 32.dp, screenHeight - (metrics.status / density + 116f).dp).coerceAtLeast(1.dp)
    } else minOf(pitch * 4f - desktopIconDp, screenWidth - (32f * unit).dp).coerceAtLeast(1.dp)
    val cardHeightDp = (if (pad) cardWidthDp else minOf(cardWidthDp + (51f * unit).dp, screenHeight * .72f)).coerceAtLeast(1.dp)
    val cardRadius = if (pad) cardWidthDp * (if (largePad) 79f else 55f) / reference.value else IOS_FOLDER_EXPANDED_RADIUS
    val titleInset = if (pad) 15f else 23f
    val pageControlStripDp = if (pad) 36.dp else (31f * unit).dp
    val horizontalPadDp = if (pad) 16.dp else ((cardWidthDp - pitch * 3f) / 2f).coerceAtLeast(0.dp)
    val topPadDp = if (pad) 16.dp else (9f * unit).dp
    val gridWidthDp = (cardWidthDp - horizontalPadDp * 2).coerceAtLeast(1.dp)
    val gridHeightDp = (cardHeightDp - topPadDp - pageControlStripDp).coerceAtLeast(1.dp)
    val cellWidthDp = (gridWidthDp / columns).coerceAtLeast(1.dp)
    val cellHeightDp = (gridHeightDp / columns).coerceAtLeast(1.dp)
    val iconDp = minOf(desktopIconDp, cellWidthDp * .82f, (cellHeightDp - (22f * unit).dp).coerceAtLeast(1.dp))
    val iconTopOffsetDp = ((cellHeightDp - iconDp - (7f * unit).dp) * .5f).coerceAtLeast(0.dp)
    val iconPx = iconDp.value * density
    val iconTopOffsetPx = iconTopOffsetDp.value * density
    val cellWidthPx = cellWidthDp.value * density
    val cellHeightPx = cellHeightDp.value * density
    val horizontalPadPx = horizontalPadDp.value * density
    val topPadPx = topPadDp.value * density
    val cardCenterX = metrics.size.width * .5f
    val cardCenterY = metrics.size.height * .5f
    val cardWidthPx = cardWidthDp.value * density
    val cardHeightPx = cardHeightDp.value * density
    val expandedLeftPx = cardCenterX - cardWidthPx * .5f
    val expandedTopPx = cardCenterY - cardHeightPx * .5f
    val gridBounds = Rect(
        expandedLeftPx + horizontalPadPx, expandedTopPx + topPadPx,
        expandedLeftPx + cardWidthPx - horizontalPadPx, expandedTopPx + topPadPx + columns * cellHeightPx,
    )
    var currentPage by remember(folder.id) { mutableIntStateOf(0) }
    // The moving clip only exposes part of a page. Drag ranks use the expanded grid.
    val zone = remember(folder.id, children, gridBounds, iconTopOffsetPx, currentPage, rtl) {
        FolderDropZone(folder.id, columns, cellHeightPx, children, rtl, iconTopOffsetPx,
            firstSlot = currentPage * capacity, initialBounds = gridBounds)
    }
    DisposableEffect(ui, zone) {
        ui.folderZone = zone
        onDispose { if (ui.folderZone === zone) ui.folderZone = null }
    }

    // Exact closed preview icon slots (in screen px) for continuous uniform-scale icon flight.
    val closedSlotRects = remember(folder.type, source, children.size, metrics.unit, metrics.tablet, metrics.icon, density, rtl) {
        if (folder.type == ItemType.FOLDER) {
            val size = IntSize(source.width.roundToInt(), source.height.roundToInt())
            iosFolderSlots(size, metrics.unit, rtl, pad).map { it.translate(source.topLeft) }
        } else {
            val slots = FolderSlots(
                folder.type, source.width, source.height, children.size,
                metrics.unit, metrics.tablet, metrics.icon,
            )
            List(slots.visible) { idx ->
                slots.placedIcon(idx, source.width.roundToInt(), rtl).translate(source.topLeft)
            }
        }
    }
    val moving = ui.draggingId
    val outside = ui.outsideFolder
    LaunchedEffect(moving, outside, closing) {
        if (moving != null && outside && !closing) {
            delay(250L)
            if (ui.draggingId == moving && ui.outsideFolder && ui.folderId == folder.id) ui.folderId = null
        }
    }
    val dropIndex by remember(zone, closing) {
        derivedStateOf {
            if (closing || ui.outsideFolder) null
            else ui.drag?.takeIf { it.item.isShortcut }?.let { zone.index(it.center, it.item) }
        }
    }
    val draggedItem by remember(ui) { derivedStateOf { ui.drag?.item } }
    val pages = remember(children, draggedItem, dropIndex, capacity) {
        val item = draggedItem
        val target = dropIndex
        val order = if (item == null || target == null) children else {
            children.filterNot { it.id == item.id }.toMutableList().apply { add(target.coerceAtMost(size), item) }
        }
        order.chunked(capacity).ifEmpty { listOf(emptyList()) }
    }
    val pageCount = pages.size
    val zoomPage = currentPage.coerceIn(pages.indices)
    val previewIndices = remember(ordered, closedSlotRects.size, pages[zoomPage]) {
        iosFolderPreviewIndices(ordered.take(closedSlotRects.size).map { it.id }, pages[zoomPage].map { it.id })
    }
    var pagePosition by remember(folder.id) { mutableFloatStateOf(0f) }
    var pageAnimJob by remember(folder.id) { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()
    DisposableEffect(folder.id) { onDispose { pageAnimJob?.cancel() } }
    fun animateToPage(dest: Int) {
        val target = dest.coerceIn(0, (pageCount - 1).coerceAtLeast(0))
        currentPage = target
        pageAnimJob?.cancel()
        pageAnimJob = scope.launch {
            animate(pagePosition, target.toFloat(), animationSpec = spring(dampingRatio = 0.90f, stiffness = 420f)) { v, _ ->
                pagePosition = v
            }
        }
    }
    LaunchedEffect(pageCount) {
        val clamped = currentPage.coerceIn(0, (pageCount - 1).coerceAtLeast(0))
        if (clamped != currentPage) {
            currentPage = clamped
            pageAnimJob?.cancel()
            pagePosition = clamped.toFloat()
        }
    }
    val title = itemTitle(folder)

    val dragEdge by remember(zone, cardWidthPx, rtl) {
        derivedStateOf {
            val x = ui.drag?.let { zone.localPoint(it.pointer).x }
            val direction = if (rtl) -1 else 1
            when {
                x == null || ui.outsideFolder -> 0
                x < gridBounds.left + cellWidthPx * .14f -> -direction
                x > gridBounds.right - cellWidthPx * .14f -> direction
                else -> 0
            }
        }
    }
    LaunchedEffect(dragEdge, currentPage, closing, pageCount) {
        if (!closing && dragEdge != 0 && currentPage + dragEdge in pages.indices) {
            delay(450L)
            animateToPage(currentPage + dragEdge)
        }
    }

    // Direct suspend snapTo inside awaitEachGesture avoids per-move coroutine allocation.
    val pageScrollInput = if (!closing && pageCount > 1 && moving == null) {
        Modifier.pointerInput(folder.id, pageCount, cardWidthPx, rtl) {
            val lastIndex = (pageCount - 1).toFloat()
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val tracker = VelocityTracker()
                var dragging = false
                var lastX = down.position.x
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (change.isConsumed || ui.drag != null) break
                    if (event.changes.size > 1) break
                    val dx = change.position.x - down.position.x
                    val dy = change.position.y - down.position.y
                    if (!dragging) {
                        if (!change.pressed) break
                        if (abs(dx) >= viewConfiguration.touchSlop && abs(dx) > abs(dy)) {
                            dragging = true
                            lastX = change.position.x
                            pageAnimJob?.cancel()
                        } else if (abs(dy) >= viewConfiguration.touchSlop) {
                            break
                        } else {
                            continue
                        }
                    }
                    val stepPx = change.position.x - lastX
                    lastX = change.position.x
                    tracker.addPosition(change.uptimeMillis, change.position)
                    if (stepPx != 0f) {
                        val delta = (if (rtl) stepPx else -stepPx) / cardWidthPx.coerceAtLeast(1f)
                        val cur = pagePosition
                        val resisted = if ((cur <= 0f && delta < 0f) || (cur >= lastIndex && delta > 0f)) {
                            delta * 0.30f
                        } else delta
                        pagePosition = (cur + resisted).coerceIn(-0.28f, lastIndex + 0.28f)
                    }
                    change.consume()
                    if (!change.pressed) break
                }
                if (dragging) {
                    val velocityPx = tracker.calculateVelocity().x
                    val signedVel = if (rtl) velocityPx else -velocityPx
                    val flingThreshold = 320f * density
                    val target = when {
                        signedVel > flingThreshold -> (currentPage + 1).coerceAtMost(pageCount - 1)
                        signedVel < -flingThreshold -> (currentPage - 1).coerceAtLeast(0)
                        else -> pagePosition.roundToInt().coerceIn(0, pageCount - 1)
                    }
                    animateToPage(target)
                }
            }
        }
    } else Modifier

    val visiblePageRange by remember(pageCount) {
        derivedStateOf {
            val pos = pagePosition
            val rounded = pos.roundToInt().coerceIn(0, (pageCount - 1).coerceAtLeast(0))
            if (abs(pos - rounded) <= 0.001f) {
                rounded..rounded
            } else {
                val start = floor(pos).toInt().coerceIn(0, (pageCount - 1).coerceAtLeast(0))
                val end = ceil(pos).toInt().coerceIn(start, (pageCount - 1).coerceAtLeast(0))
                start..end
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .drawBehind {
                // `folderExpandedBackgroundHome.materialrecipe`: tintAlpha = 0.25, white = 0.157
                drawRect(Color(0xFF282828).copy(alpha = 0.25f * motion.backdrop.coerceIn(0f, 1f)))
            }
            .onPlaced { zone.surface = it }
            .clickable(interactionSource = null, indication = null) {
                val finish = zone.finishRename
                if (finish != null) finish() else ui.folderId = null
            },
    ) {
        IosFolderTitle(
            ui = ui,
            zone = zone,
            metrics = metrics,
            title = title,
            closing = closing,
            modifier = Modifier
                .align(Alignment.TopStart)
                .width((cardWidthDp - (2f * titleInset * unit).dp).coerceAtLeast(1.dp))
                .offset {
                    val titleTop = (expandedTopPx - (if (pad) 58f else 69f) * metrics.unit).roundToInt()
                    IntOffset((expandedLeftPx + titleInset * metrics.unit).roundToInt(), titleTop)
                }
                .graphicsLayer {
                    val titleProgress = motion.titlePosition.coerceIn(0f, 1f)
                    alpha = motion.titleAlpha.coerceIn(0f, 1f)
                    translationY = (1f - titleProgress) * 18f * density
                },
        )

        // Keep plate-size reads out of the per-icon placement and label composition.
        IosFolderMorphShell(
            motion = motion,
            source = source,
            sourceWidthDp = sourceWidthDp,
            sourceHeightDp = sourceHeightDp,
            sourceRadiusDp = sourceRadiusDp,
            cardWidthDp = cardWidthDp,
            cardHeightDp = cardHeightDp,
            expandedRadius = cardRadius,
            cardCenterX = cardCenterX,
            cardCenterY = cardCenterY,
            expandedLeftPx = expandedLeftPx,
            expandedTopPx = expandedTopPx,
            density = density,
            modifier = Modifier.align(AbsoluteAlignment.TopLeft),
        ) {
            Column(modifier = Modifier.fillMaxSize().then(pageScrollInput)) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                ) {
                    pages.forEachIndexed { pageIndex, pageItems ->
                        val zooming = pageIndex == zoomPage
                        if (!zooming && pageIndex !in visiblePageRange) return@forEachIndexed
                        Box(Modifier.fillMaxSize().graphicsLayer {
                            // Resolve a partially swiped page back into one closed preview.
                            val position = zoomPage + (pagePosition - zoomPage) * motion.plate
                            val shift = (pageIndex - position) * cardWidthPx
                            translationX = if (rtl) -shift else shift
                            if (!zooming) alpha = motion.plate
                        }) {
                            val count = if (zooming && !motion.expanded) previewIndices.size else pageItems.size
                            for (index in 0 until count) {
                                val item = pageItems.getOrNull(index)?.takeUnless { it.id == moving }
                                val previewIndex = if (zooming) previewIndices[index] else null
                                val miniature = previewIndex?.let { ordered[it] }?.takeUnless { it.id == moving }
                                val face = item ?: miniature ?: continue
                                key(pageIndex, face.id) {
                                    val row = index / columns
                                    val col = index % columns
                                    val previewSlot = previewIndex?.let { closedSlotRects[it] }
                                    val destination = if (index < capacity) {
                                        folderCellBounds(gridBounds, index, columns, cellHeightPx, iconPx,
                                            scroll = 0f, rtl = rtl, iconInset = iconTopOffsetPx)
                                    } else {
                                        // Additional multi-cell thumbnails retain their own relative centers.
                                        Rect(requireNotNull(previewSlot).center.project(source, gridBounds), iconPx / 2)
                                    }
                                    val slot = previewSlot ?: Rect(destination.center.project(gridBounds, source),
                                        iconPx * .5f * minOf(
                                            source.width / gridBounds.width.coerceAtLeast(1f),
                                            source.height / gridBounds.height.coerceAtLeast(1f),
                                        ))
                                    val target = animateOffsetAsState(
                                        destination.topLeft, spring(.9f, 420f), label = "Folder placement",
                                    )
                                    val crossfade = zooming && miniature?.id != item?.id
                                    val entry = remember(catalog, face) { catalog.resolve(face) }
                                    val badge = if (state.enabled(Preference.BADGES) && entry != null) {
                                        badges[badgeKey(entry.packageName, face.profile)] ?: 0
                                    } else 0
                                    val tap = if (closing || item == null) Modifier else Modifier.itemBounds(ui, face).shortcutPress(ui, face)
                                        .semantics { onLongClick { ui.longPress(face); true } }
                                    val jiggle = if (!closing) Modifier.iosJiggle(face) else Modifier
                                    Column(
                                        modifier = Modifier
                                            .align(AbsoluteAlignment.TopLeft)
                                            .absoluteOffset {
                                                IntOffset(
                                                    (target.value.x + (iconPx - cellWidthPx) * .5f).roundToInt() - expandedLeftPx.roundToInt(),
                                                    target.value.y.roundToInt() - expandedTopPx.roundToInt(),
                                                )
                                            }
                                            .width(cellWidthDp)
                                            .graphicsLayer {
                                                val progress = if (zooming) motion.position(row, col) else 1f
                                                val centerX = (target.value.x + (iconPx - cellWidthPx) * .5f).roundToInt() + size.width * .5f
                                                val centerY = target.value.y.roundToInt() + iconPx * .5f
                                                translationX = (slot.center.x - centerX) * (1f - progress)
                                                translationY = (slot.center.y - centerY) * (1f - progress)
                                                transformOrigin = TransformOrigin(.5f, iconPx * .5f / size.height.coerceAtLeast(1f))
                                                val miniatureScale = slot.width / iconPx
                                                scaleX = miniatureScale + (1f - miniatureScale) * progress
                                                scaleY = scaleX
                                                alpha = if (ui.menuAnchor?.id == face.id) 0f else 1f
                                            }
                                            .then(jiggle),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        Box(Modifier.size(iconDp)) {
                                            if (crossfade && miniature != null && !motion.expanded) {
                                                AppIcon(catalog.resolve(miniature), iconDp,
                                                    Modifier.graphicsLayer { alpha = 1f - motion.plate },
                                                    item = miniature)
                                            }
                                            if (item != null) {
                                                val blend = if (crossfade) Modifier.graphicsLayer { alpha = motion.plate } else Modifier
                                                AppIcon(entry, iconDp, tap.then(blend), item, progress = downloads[entry?.packageName]?.percent)
                                                if (badge > 0) IosNotificationBadge(badge, iconDp,
                                                    Modifier.graphicsLayer { alpha = motion.plate })
                                                if (ui.editing && !closing) {
                                                    IosEditRemoveBadge(Modifier.align(Alignment.TopStart).offset((-10).dp, (-10).dp)) {
                                                        ui.requestRemoval(item)
                                                    }
                                                }
                                            }
                                        }
                                        if (item != null) {
                                            Spacer(Modifier.height(5.dp))
                                            IconLabel(itemTitle(item, entry), metrics.text,
                                                Modifier.graphicsLayer {
                                                    val a = motion.plate.coerceIn(0f, 1f)
                                                    outsets = iosLabelOutsets
                                                    alpha = a
                                                    compositingStrategy = if (a > 0.001f && a < 0.999f) {
                                                        CompositingStrategy.Offscreen
                                                    } else {
                                                        CompositingStrategy.Auto
                                                    }
                                                },
                                                color = Color.White, newInstall = item.isNewInstall)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                // `SBFloatyFolderView._layoutSubviews`: pageControl centered inside bottom strip of scalingView.
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(pageControlStripDp)
                        .graphicsLayer { alpha = motion.titleAlpha.coerceIn(0f, 1f) },
                    contentAlignment = Alignment.Center,
                ) {
                    if (pageCount > 1) {
                        IosFolderPageDots(
                            pageCount = pageCount,
                            pagePosition = { pagePosition },
                            onPageChange = ::animateToPage,
                        )
                    }
                }
            }
        }
    }
}

private fun Offset.project(from: Rect, to: Rect) = Offset(
    to.left + (x - from.left) / from.width.coerceAtLeast(1f) * to.width,
    to.top + (y - from.top) / from.height.coerceAtLeast(1f) * to.height,
)

@Composable
private fun IosFolderMorphShell(
    motion: FolderMotion,
    source: Rect,
    sourceWidthDp: Dp,
    sourceHeightDp: Dp,
    sourceRadiusDp: Dp,
    cardWidthDp: Dp,
    cardHeightDp: Dp,
    expandedRadius: Dp,
    cardCenterX: Float,
    cardCenterY: Float,
    expandedLeftPx: Float,
    expandedTopPx: Float,
    density: Float,
    modifier: Modifier = Modifier,
    interior: @Composable () -> Unit,
) {
    val plateBlock = remember(motion) { { motion.plate.coerceIn(0f, 1f) } }
    val morphShape = remember(motion, sourceRadiusDp, expandedRadius) {
        {
            val plate = motion.plate.coerceIn(0f, 1f)
            ContinuousRoundedRectangle((sourceRadiusDp.value + (expandedRadius.value - sourceRadiusDp.value) * plate).dp)
        }
    }
    val morphFrame = remember(motion, source, sourceWidthDp, sourceHeightDp, cardWidthDp, cardHeightDp, cardCenterX, cardCenterY, density) {
        Modifier.layout { measurable, _ ->
            val plate = motion.plate.coerceIn(0f, 1f)
            val wFloat = (sourceWidthDp.value + (cardWidthDp.value - sourceWidthDp.value) * plate) * density
            val hFloat = (sourceHeightDp.value + (cardHeightDp.value - sourceHeightDp.value) * plate) * density
            val wPx = wFloat.roundToInt().coerceAtLeast(1)
            val hPx = hFloat.roundToInt().coerceAtLeast(1)
            val cx = source.center.x + (cardCenterX - source.center.x) * plate
            val cy = source.center.y + (cardCenterY - source.center.y) * plate
            val leftPx = (cx - wFloat * 0.5f).roundToInt()
            val topPx = (cy - hFloat * 0.5f).roundToInt()
            val placeable = measurable.measure(Constraints.fixed(wPx, hPx))
            layout(wPx, hPx) { placeable.place(leftPx, topPx) }
        }
    }

    IosDesktopGlass(
        modifier = modifier.then(morphFrame).pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                down.consume()
            }
        },
        shape = morphShape,
        kind = IosGlass.Folder,
        expanded = plateBlock,
        clipForeground = false,
    )

    // Clipped folder interior: ONLY this outer morphing glass shape clips icons.
    Box(
        modifier = modifier
            .then(morphFrame)
            .graphicsLayer {
                clip = true
                shape = morphShape()
            },
    ) {
        Box(
            modifier = Modifier
                .wrapContentSize(AbsoluteAlignment.TopLeft, unbounded = true)
                .absoluteOffset {
                    val plate = motion.plate.coerceIn(0f, 1f)
                    val wPx = (sourceWidthDp.value + (cardWidthDp.value - sourceWidthDp.value) * plate) * density
                    val hPx = (sourceHeightDp.value + (cardHeightDp.value - sourceHeightDp.value) * plate) * density
                    val leftPx = source.center.x + (cardCenterX - source.center.x) * plate - wPx * 0.5f
                    val topPx = source.center.y + (cardCenterY - source.center.y) * plate - hPx * 0.5f
                    IntOffset(
                        expandedLeftPx.roundToInt() - leftPx.roundToInt(),
                        expandedTopPx.roundToInt() - topPx.roundToInt(),
                    )
                }
                .requiredSize(cardWidthDp, cardHeightDp),
        ) {
            interior()
        }
    }
}

@Composable
private fun IosFolderPageDots(
    pageCount: Int,
    pagePosition: () -> Float,
    onPageChange: (Int) -> Unit,
) {
    val clamped = pagePosition().coerceIn(0f, (pageCount - 1).toFloat())
    val base = clamped.toInt().coerceIn(0, pageCount - 1)
    GlasmioPageControl(
        numberOfPages = pageCount,
        currentPage = base,
        pageOffset = clamped - base,
        onPageChange = onPageChange,
        backgroundStyle = GlasmioPageControlBackgroundStyle.Minimal,
        currentPageIndicatorTintColor = Color.White,
        pageIndicatorTintColor = Color.White.copy(alpha = 0.36f),
    )
}

@Composable
private fun IosFolderTitle(
    ui: Interactions,
    zone: FolderDropZone,
    metrics: Geometry,
    title: String,
    closing: Boolean,
    modifier: Modifier = Modifier,
) {
    val input = rememberTextFieldState(title)
    val focus = LocalFocusManager.current
    var focused by remember { mutableStateOf(false) }
    val latestTitle by androidx.compose.runtime.rememberUpdatedState(title)
    fun commitRename() {
        val next = input.text.toString().trim()
        if (next.isBlank()) input.edit { replace(0, length, latestTitle) }
        else if (next != latestTitle) ui.layout { it.rename(zone.folder, next) }
    }
    LaunchedEffect(title, ui.editing) {
        if (!focused && input.text.toString() != title) {
            input.edit { replace(0, length, title) }
        }
    }
    val textStyle = TextStyle(
        fontSize = (34f * metrics.unit / metrics.density).sp,
        fontWeight = FontWeight.Bold,
        color = Color.White,
        textAlign = TextAlign.Start,
    )
    if (!ui.editing || closing) {
        Text(
            text = title,
            style = textStyle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = modifier,
        )
        return
    }
    DisposableEffect(zone) {
        onDispose {
            if (zone.finishRename != null) {
                zone.finishRename = null
                commitRename()
            }
        }
    }
    Row(
        modifier = modifier
            .background(Color.White.copy(alpha = if (focused) 0.18f else 0.12f), ContinuousRoundedRectangle(14.dp))
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicTextField(
            state = input,
            modifier = Modifier
                .weight(1f)
                .onFocusChanged { status ->
                    focused = status.isFocused
                    if (status.isFocused) {
                        zone.finishRename = { focus.clearFocus() }
                    } else if (zone.finishRename != null) {
                        zone.finishRename = null
                        commitRename()
                    }
                },
            textStyle = textStyle,
            cursorBrush = SolidColor(Color(0xFF0A84FF)),
            lineLimits = TextFieldLineLimits.SingleLine,
            inputTransformation = InputTransformation.maxLengthTrim(80),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            onKeyboardAction = { focus.clearFocus() },
        )
        if (focused && input.text.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clickable { input.edit { replace(0, length, "") } },
                contentAlignment = Alignment.Center,
            ) {
                SfIcon(
                    systemName = "xmark.circle.fill",
                    contentDescription = stringResource(R.string.clear),
                    size = 18.dp,
                    tint = Color.White.copy(alpha = 0.7f),
                )
            }
        }
    }
}
