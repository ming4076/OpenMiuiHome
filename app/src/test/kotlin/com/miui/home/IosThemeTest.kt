package com.miui.home

import androidx.compose.ui.unit.IntSize
import com.miui.home.model.Cell
import com.miui.home.model.Grid
import com.miui.home.model.HOTSEAT
import com.miui.home.model.HomeState
import com.miui.home.model.Item
import com.miui.home.model.ItemType
import com.miui.home.model.Preference
import com.miui.home.model.Workspace
import com.miui.home.recents.RecentFling
import com.miui.home.recents.HomeHoldMotion
import com.miui.home.recents.PadTaskGrid
import com.miui.home.recents.RecentLayout
import com.miui.home.recents.TransitionMotion
import com.miui.home.recents.WallpaperSpring
import com.miui.home.recents.WindowCorners
import com.miui.home.recents.WindowPose
import com.miui.home.recents.WindowSample
import com.miui.home.recents.WorkspaceSpring
import com.miui.home.recents.surfaceParameters
import com.miui.home.theme.ios.IOS_DECK_CARD_SCALE
import com.miui.home.theme.ios.IOS_DECK_CENTER_Y_RATIO
import com.miui.home.theme.ios.IOS_DECK_HEADER_HEIGHT_DP
import com.miui.home.theme.ios.IOS_DECK_STYLE
import com.miui.home.theme.ios.IOS_ICON_CORNER_RATIO
import com.miui.home.theme.ios.GenieAnimation
import com.miui.home.theme.ios.IosDeckDrag
import com.miui.home.theme.ios.IosDeckHome
import com.miui.home.theme.ios.IosGridSwitcher
import com.miui.home.theme.ios.IosGlass
import com.miui.home.theme.ios.IosStackPosition
import com.miui.home.theme.ios.GenieRect
import com.miui.home.theme.ios.IOS_GENIE_CLOSING_RESPONSE
import com.miui.home.theme.ios.IOS_GENIE_OPENING_RESPONSE
import com.miui.home.theme.ios.IosDesktopMetrics
import com.miui.home.theme.ios.IosUnlockProjection
import com.miui.home.theme.ios.iosUnlockResponse
import com.miui.home.ui.Geometry
import com.miui.home.theme.ios.genieHostViewportForIcon
import com.miui.home.theme.ios.genieParametersForIcon
import com.miui.home.theme.ios.iosCloseLayoutResponse
import com.miui.home.theme.ios.iosClosePositionDamping
import com.miui.home.theme.ios.iosClosePositionResponse
import com.miui.home.theme.ios.iosDeckMagnification
import com.miui.home.theme.ios.iosDeckDimming
import com.miui.home.theme.ios.iosDeckDismisses
import com.miui.home.theme.ios.iosDeckHeaderOpacity
import com.miui.home.theme.ios.iosDeckTitleAlpha
import com.miui.home.theme.ios.iosGenieAmountY
import com.miui.home.theme.ios.iosGenieRowResponse
import com.miui.home.theme.ios.iosGestureCardScale
import com.miui.home.theme.ios.iosOpenResponse
import com.miui.home.theme.ios.iosPadGrid
import com.miui.home.theme.ios.iosPadMetrics
import com.miui.home.theme.ios.iosLibraryStackFrame
import com.miui.home.theme.ios.iosLibraryShouldDismiss
import com.miui.home.theme.ios.IosLibraryWave
import com.miui.home.theme.ios.IosLibraryMotion
import com.miui.home.theme.ios.iosFolderSlots
import com.miui.home.theme.ios.iosFolderPreviewIndices
import com.miui.home.theme.ios.iosDragEdge
import com.miui.home.theme.ios.iosDragPeek
import com.miui.home.theme.ios.iosPodIconDelay
import com.miui.home.theme.ios.iosSearchCommits
import com.miui.home.theme.ios.iosSearchOffset
import com.miui.home.theme.ios.iosSearchFrame
import com.miui.home.theme.ios.iosSearchSpring
import com.miui.home.theme.ios.iosStackStep
import com.miui.home.theme.ios.iosStackEditorTarget
import com.miui.home.theme.ios.iosStackEditorFrame
import com.miui.home.theme.ios.IOS_STACK_ZOOM_DURATION
import com.miui.home.ui.StackFrame
import com.miui.home.theme.ios.iosStackWidgetScale
import com.miui.home.theme.ios.optics
import com.miui.home.theme.ios.withIosLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class IosThemeTest {

    @Test
    fun appearanceSwitchDefaultsToMiuixAndPreservesWorkspaceAndHyperOsPrefs() {
        val workspace = Workspace(
            grid = Grid(4, 7),
            screens = listOf(1L, 2L),
            items = listOf(
                Item(1L, "Browser", cell = Cell(1L, 0, 0)),
                Item(2L, "Folder", type = ItemType.FOLDER, cell = Cell(1L, 1, 0)),
                Item(3L, "Note", cell = Cell(1L, 0, 0, container = 2L)),
                Item(4L, "Stack", type = ItemType.STACK, cell = Cell(2L, 0, 0), spanX = 2, spanY = 2),
                Item(5L, "Phone", cell = Cell(0L, 0, 0, container = HOTSEAT)),
            ),
            defaultScreen = 1L,
        )
        val initial = HomeState(
            workspace = workspace,
            preferences = mapOf(
                Preference.RECENTS to "vertical",
                Preference.SPEED to "fast",
                Preference.SEARCH to "false",
                Preference.FILL to "true",
                Preference.LOCK to "false",
            ),
        )
        assertEquals("miuix", initial.appearance)
        assertFalse(initial.iosAppearance)
        assertTrue(initial.enabled(Preference.IOS_SHOW_SEARCH))
        assertFalse(initial.enabled(Preference.IOS_LIBRARY_BADGES))

        assertEquals(null, initial.setting(Preference.APPEARANCE, "invalid"))

        val iosState = requireNotNull(initial.setting(Preference.APPEARANCE, "ios"))
            .let { requireNotNull(it.setting(Preference.IOS_SHOW_SEARCH, "false")) }
            .let { requireNotNull(it.setting(Preference.IOS_LIBRARY_BADGES, "true")) }

        assertEquals("ios", iosState.appearance)
        assertTrue(iosState.iosAppearance)
        assertFalse(iosState.enabled(Preference.IOS_SHOW_SEARCH))
        assertTrue(iosState.enabled(Preference.IOS_LIBRARY_BADGES))
        assertEquals(workspace, iosState.workspace)
        assertEquals("vertical", iosState.get(Preference.RECENTS))
        assertEquals("fast", iosState.get(Preference.SPEED))
        assertEquals("false", iosState.get(Preference.SEARCH))
        assertEquals("true", iosState.get(Preference.FILL))

        val restored = requireNotNull(iosState.setting(Preference.APPEARANCE, "miuix"))
        assertEquals("miuix", restored.appearance)
        assertFalse(restored.iosAppearance)
        assertEquals(workspace, restored.workspace)
        assertEquals("vertical", restored.get(Preference.RECENTS))
        assertEquals("fast", restored.get(Preference.SPEED))
    }

    @Test
    fun iosLayoutRoundTripsOverflowAndEditsWithoutChangingTheProviderLayout() {
        val primary = Workspace(
            Grid(5, 7), listOf(1L),
            listOf(
                Item(1L, "Folder", type = ItemType.LARGE_FOLDER, spanX = 2, spanY = 2),
                Item(2L, "Child", cell = Cell(-1, 0, 0, 1L)),
                Item(3L, "Stack", type = ItemType.STACK, cell = Cell(1, 3, 5), spanX = 2, spanY = 2),
                Item(4L, "Clock", type = ItemType.WIDGET, widgetId = 42, cell = Cell(-1, 0, 0, 3)),
                Item(5L, "Weather", type = ItemType.WIDGET, widgetId = 45, cell = Cell(-1, 1, 0, 3)),
            ) + (0..4).map { Item(6L + it, "Dock", cell = Cell(0, it, 0, HOTSEAT)) } +
                (0..29).map { Item(11L + it, "App") },
        ).arrange()
        val state = HomeState(primary, mapOf(Preference.APPEARANCE to "ios", Preference.SPEED to "2"))
            .selectStackWidget(3, 5)
        val ios = state.withIosLayout()
        val layout = ios.workspace
        assertEquals(Grid(4, 6, 4), layout.grid)
        assertEquals(4, layout.children(HOTSEAT).size)
        assertEquals(primary.items.map { it.id }.sorted(), layout.items.map { it.id }.sorted())
        assertTrue(layout.items.filter { it.onDesktop }.all { it.fits(layout.grid) })
        assertEquals(ItemType.FOLDER, layout.items.single { it.id == 1L }.type)
        assertEquals(primary.children(1), layout.children(1))
        assertEquals(primary.children(3), layout.children(3))
        assertEquals(5L, ios.stackTop(3)?.id)
        assertEquals(1f, ios.durationScale)
        val changed = ios.copy(workspace = layout.rename(1, "Work")).selectStackWidget(3, 4)
        val stored = changed.primaryLayout()
        assertEquals(primary, stored.workspace)
        assertEquals(changed, stored.withIosLayout())
        val restored = requireNotNull(changed.setting(Preference.APPEARANCE, "miuix"))
        assertEquals(primary, restored.workspace)
        assertEquals(5L, restored.stackTop(3)?.id)
        assertEquals(.75f, restored.durationScale)
        assertEquals("Work", restored.savedLayouts.getValue("ios:desktop").items.single { it.id == 1L }.title)
        val libraryOnly = requireNotNull(changed.setting(Preference.IOS_ADD_TO_HOME, "false"))
        assertFalse(libraryOnly.addsNewApps())
        assertTrue(libraryOnly.addsNewApps("desktop"))
        assertTrue(libraryOnly.addsNewApps("drawer"))
    }

    @Test
    fun tabletProjectionRotatesWidgetsAndKeepsPrimaryAndPhoneLayoutsSeparate() {
        val landscape = iosPadGrid(1133f, 744f)
        val portrait = iosPadGrid(744f, 1133f)
        assertEquals(Grid(6, 4, 16), landscape)
        assertEquals(Grid(4, 6, 16), portrait)
        assertEquals(20, iosPadGrid(820f, 1180f).dockCapacity)
        assertEquals(26, iosPadGrid(1366f, 1024f).dockCapacity)
        val widget = Item(1, "Widget", type = ItemType.WIDGET, widgetId = 52, cell = Cell(1, 0, 0))
        val wide = Item(2, "Wide", type = ItemType.MAML, cell = Cell(1, 0, 1), spanX = 2)
        val original = Workspace(Grid(6, 4, 9), listOf(1L), listOf(widget, wide,
            Item(3, "Folder", type = ItemType.LARGE_FOLDER, cell = Cell(1, 4, 2), spanX = 2, spanY = 2),
            Item(4, "Child", cell = Cell(-1, 0, 0, 3L)), Item(5, "App", cell = Cell(1, 2, 0)),
        )).arrange()
        val phone = Workspace(Grid(4, 6, 4))
        val state = HomeState(original, mapOf(Preference.APPEARANCE to "ios"), mapOf("ios:desktop" to phone))
        val pad = state.withIosLayout(landscape)
        val display = Geometry(IntSize(1133, 744), 1f, 24, 0, pad, padIcon = 68f, rtl = true)
        val folderSlot = display.slotBounds(pad.workspace.items.first { it.id == 3L }, false)
        val flight = display.mirrorIosBounds(folderSlot)
        assertEquals(1133f - folderSlot.right, flight.left, .001f)
        assertEquals(folderSlot, display.mirrorIosBounds(flight))
        val accessory = requireNotNull(display.iosMetrics?.floatingDock).lastIcon
        assertEquals(1133f - accessory.right, display.mirrorIosBounds(accessory).left, .001f)
        assertEquals(1, pad.workspace.items.first { it.id == 3L }.spanX)
        assertEquals(52, pad.workspace.items.first { it.id == 1L }.widgetId)
        val rotated = pad.primaryLayout().withIosLayout(portrait)
        assertEquals(portrait, rotated.workspace.grid)
        assertEquals(pad.workspace.children(3), rotated.workspace.children(3))
        val restored = rotated.primaryLayout().withIosLayout(landscape)
        assertEquals(pad.workspace.items.toSet(), restored.workspace.items.toSet())
        assertEquals(original, restored.primaryLayout().workspace)
        assertEquals(phone, restored.savedLayouts["ios:desktop"])
        val normal = requireNotNull(restored.setting(Preference.APPEARANCE, "miuix"))
        assertEquals(original, normal.workspace)
        assertEquals(landscape, normal.savedLayouts.getValue("ios:pad:desktop").grid)
    }

    @Test
    fun dockLibraryWavesUseVisibleTiersAndPreserveInterruptedPositions() {
        val opening = IosLibraryWave(opening = true, first = 0, count = 11)
        val front = requireNotNull(opening[0])
        val last = requireNotNull(opening[10])
        assertEquals(.503769f, front.duration, .00001f)
        assertEquals(.12f, last.delay, .00001f)
        assertEquals(opening[2]?.delay, opening[4]?.delay)
        opening.sample(.058f)
        assertTrue(front.depth > front.position)
        assertEquals(0f, last.position, 0f)
        assertEquals(1f, front.face, .0001f)
        assertEquals(0f, front.source, .0001f)
        assertEquals(0f, last.alpha, 0f)
        val reverse = IosLibraryWave(false, 0, 11, previous = opening)
        assertEquals(front.position, requireNotNull(reverse[0]).position, 0f)
        assertEquals(front.depth, requireNotNull(reverse[0]).depth, 0f)
        assertEquals(0f, requireNotNull(reverse[4]).delay, 0f)
        assertEquals(opening.background, reverse.background, 0f)
        reverse.sample(.025f)
        assertEquals(0f, requireNotNull(reverse[10]).position, 0f)
        assertEquals(0f, requireNotNull(reverse[10]).depth, 0f)
        assertTrue(requireNotNull(reverse[0]).position > front.position)
        reverse.sample(reverse.duration)
        assertEquals(0f, requireNotNull(reverse[0]).position, .0001f)
        assertEquals(0f, reverse.search, 0f)

        val closing = IosLibraryWave(opening = false, first = 4, count = 9)
        assertEquals(null, closing[3])
        assertEquals(0, closing[4]?.ordinal)
        assertEquals(.503602f, requireNotNull(closing[4]).duration, .00001f)
        assertEquals(.10f, requireNotNull(closing[4]).delay, .00001f)
        assertEquals(0f, requireNotNull(closing[11]).delay, 0f)
        closing.sample(.21f)
        assertEquals(0f, closing.search, 0f)
        assertTrue(closing.background > 0f)
        val panned = IosLibraryWave(false, 4, 9, translating = true)
        assertEquals(.582732f, requireNotNull(panned[4]).duration, .00001f)
        assertEquals(.165623f, requireNotNull(panned[11]).duration, .00001f)
        assertFalse(iosLibraryShouldDismiss(250f, 900f, 1000f, 2f))
        assertFalse(iosLibraryShouldDismiss(300f, -75f, 1000f, 2f))
        assertTrue(iosLibraryShouldDismiss(251f, 0f, 1000f, 2f))
        assertTrue(iosLibraryShouldDismiss(50f, 901f, 1000f, 2f))
        val pan = IosLibraryMotion()
        pan.beginDrag(2f)
        pan.drag(-134f, 2f)
        val displayed = pan.pan
        pan.beginDrag(2f)
        pan.drag(0f, 2f)
        assertEquals(displayed, pan.pan, .0001f)
    }

    @Test
    fun tabletMetricsUseWidgetCentersAndFitTheFloatingDockToItsContents() {
        fun metrics(width: Float, height: Float, count: Int, large: Boolean = false) =
            iosPadMetrics(width, height, 1f, 24, iosPadGrid(width, height), large, width / 2, height,
                count, first = 0, trailing = 4, divider = true)
        val mini = metrics(1133f, 744f, 7)
        assertEquals(68f, mini.iconSize, 0f)
        assertEquals(68f, mini.firstIconTop, .5f)
        assertEquals(182.5f, mini.firstIconLeft, .5f)
        assertEquals(140f, mini.cellWidth, .5f)
        assertEquals(603.5f, mini.indicatorCenterY, 1f)
        assertEquals(87.5f, mini.dockIconX(1, 7) - mini.dockIconX(0, 7), .5f)
        assertEquals(108f, mini.dockIconX(7, 7) - mini.dockIconX(6, 7), .5f)
        val front = requireNotNull(mini.floatingDock).lastIcon
        assertEquals(front, iosLibraryStackFrame(front, 0))
        val middle = iosLibraryStackFrame(front, 1)
        val back = iosLibraryStackFrame(front, 2)
        assertEquals(front.center.y, middle.center.y, 0f)
        assertEquals(4.25f, front.left - middle.left, 0f)
        assertEquals(51f, back.width, 0f)
        assertEquals(8.5f, front.left - back.left, 0f)
        assertEquals(back, iosLibraryStackFrame(front, 3))
        val clock = Item(1, "Clock", type = ItemType.WIDGET, cell = Cell(1, 0, 0))
        val bounds = mini.desktopBounds(clock)
        assertEquals(120f, bounds.width, .1f)
        assertEquals(mini.desktopBounds(clock.copy(type = ItemType.APP)).center, bounds.center)
        assertEquals(260f, mini.desktopBounds(clock.copy(spanX = 2)).width, .1f)
        assertEquals(20.4f, requireNotNull(mini.padWidgetCornerRadius), .01f)
        assertEquals(23.12f, requireNotNull(metrics(1180f, 820f, 4).padWidgetCornerRadius), .01f)
        val portrait = metrics(744f, 1133f, 7)
        assertEquals(49f, portrait.dockIconSize(7), 1f)
        assertEquals(63f, portrait.dockIconX(1, 7) - portrait.dockIconX(0, 7), 1f)
        assertEquals(980f, portrait.indicatorCenterY, 1f)
        val slots = iosFolderSlots(IntSize(136, 136), 2f, false, pad = true)
        assertEquals(16, slots.size)
        assertEquals(22f, slots.first().width, 0f)
        assertEquals(28f, slots[4].top - slots[0].top, 0f)
        assertEquals(slots[3], iosFolderSlots(IntSize(136, 136), 2f, true, pad = true).first())
        assertEquals(24f, iosFolderSlots(IntSize(167, 167), 2f, false, pad = true).first().width, 0f)
        assertEquals(76f, metrics(744f, 1133f, 7, true).iconSize, 0f)
        assertEquals(84f, metrics(1024f, 1366f, 7, true).iconSize, 1f)
        for (width in listOf(470f, 600f, 744f, 834f, 1024f)) {
            val count = iosPadGrid(width, 1366f).dockCapacity
            val full = metrics(width, 1366f, count)
            assertTrue(full.dockRect.left >= 7.5f && full.dockRect.right <= width - 7.5f)
            assertTrue(full.dockIconX(count + 3, count) + full.dockIconSize(count) / 2 <= full.dockRect.right)
        }
    }

    @Test
    fun padGridSwitcherPlacesTheSameTwoRowsAboveTheDockInBothOrientations() {
        fun grid(width: Float, height: Float, dock: Float, single: Boolean = false): PadTaskGrid {
            val metrics = IosGridSwitcher(width, height, 1f, 24, dock)
            return PadTaskGrid(width, height, 1f, 24, 0, single, metrics)
        }
        val mini = grid(1133f, 744f, 115f)
        assertEquals(340f, mini.cardWidth, .01f)
        assertEquals(48f, mini.gap, .01f)
        assertEquals(45f, mini.header, .01f)
        assertEquals(10f, mini.radius, 0f)
        assertEquals(mini.left(0), mini.left(1), .01f)
        assertEquals(mini.cardWidth + 48f, mini.left(0) - mini.left(2), .01f)
        assertEquals(68.5f, mini.imageTop(1) - mini.imageTop(0) - mini.cardHeight, .01f)
        assertEquals(mini.top + 115f, mini.bottom, .01f)
        val upright = grid(744f, 1133f, 85f, single = true)
        assertEquals(2, upright.rows)
        assertEquals(223f, upright.cardWidth, .01f)
        assertEquals(44.5f, upright.gap, .01f)
        assertEquals(74f, upright.rowGap + upright.header, .01f)
        assertEquals(58.5f, grid(1366f, 1024f, 115f).gap, .01f)
        val hold = HomeHoldMotion(0f, ios = true, grid = true)
        hold.aim(.3f, true)
        repeat(90) { hold.advance(1f / 120f) }
        assertEquals(1f, hold.left, .001f)
        hold.aim(0f, false)
        repeat(90) { hold.advance(1f / 120f) }
        assertEquals(0f, hold.left, .001f)
    }

    @Test
    fun folderZoomReservesSharedIconsBeforePairingUnmatchedFaces() {
        val first = (1L..9L).toList()
        val predicted = listOf(12L, 15L, 1L, 10L, 11L, 13L, 14L)
        assertEquals(
            listOf(2, 0, 1, 3, 4, 5, 6, null, null),
            iosFolderPreviewIndices(predicted, first),
        )
        val ranked = predicted + (1L..24L).filterNot { it in predicted }
        for (size in listOf(0, 3, 6, 7, 9, 12, 13, 21)) {
            val preview = ranked.take(size)
            for (page in (1L..24L).chunked(9)) {
                val slots = iosFolderPreviewIndices(preview, page)
                assertEquals(maxOf(size, page.size), slots.size)
                assertEquals(preview.indices.toList(), slots.filterNotNull().sorted())
                for ((index, id) in page.withIndex()) {
                    if (id in preview) assertEquals(preview.indexOf(id), slots[index])
                }
            }
        }
    }

    @Test
    fun iosDesktopMetricsFollowsIconBucketsAndConcentricDock() {
        assertEquals(-1, iosDragEdge(72f, 1125f, 3f))
        assertEquals(0, iosDragEdge(90f, 1125f, 3f))
        val editable = IosDesktopMetrics.compute(IntSize(1125, 2436), 3f, 150, 0, 4, 6)
        assertTrue(editable.firstIconTop - 10f * 3f > (10f + 44f) * 3f)
        assertEquals(1, iosDragEdge(1065f, 1125f, 3f))
        assertEquals(9.5f, iosDragPeek(.5f), .001f)
        assertEquals(40f, iosDragPeek(1f), .001f)
        val unit = 3f
        val compact = IosDesktopMetrics.compute(
            size = IntSize((375 * unit).toInt(), (812 * unit).toInt()),
            unit = unit, statusBar = (50 * unit).toInt(), navigationBar = 0,
            columns = 4, rows = 6, displayCornerRadiusPx = 44f * unit,
        )
        assertEquals(64f * unit, compact.iconSize, 0.5f)
        val slots = iosFolderSlots(IntSize(192, 192), unit, false)
        assertEquals(39f, slots.first().width, 0f)
        assertEquals(48f, slots[1].left - slots[0].left, 0f)
        assertEquals(29f, slots.first().left, 0f)
        assertEquals(slots[2], iosFolderSlots(IntSize(192, 192), unit, true).first())
        assertEquals(.75f, IosGlass.Dock.optics(93.33f, false).radius, 0f)
        assertEquals(60f, IosGlass.Dock.optics(93.33f, false).amount, 0f)
        assertEquals(12f, IosGlass.Search.optics(30f, false).amount, .001f)
        assertEquals(13.2f, IosGlass.Search.optics(30f, true).amount, .001f)
        assertEquals(41.6f, IosGlass.Folder.optics(64f, false).amount, .001f)
        assertEquals(17.28f, IosGlass.Library.optics(48f, true).height, .001f)
        assertEquals(50L, iosPodIconDelay(opening = true, normalizedDistance = 0f))
        assertEquals(0L, iosPodIconDelay(opening = true, normalizedDistance = 1f))
        assertEquals(50L, iosPodIconDelay(opening = false, normalizedDistance = 1f))
        assertEquals(201f, compact.firstIconTop, .5f)
        assertEquals(285f, compact.rowHeight, .5f)
        assertEquals(477f, compact.smallWidgetWidth, 1f)
        assertEquals(2043f, compact.indicatorCenterY, 1f)
        assertEquals(2126f, compact.dockRect.top, 1f)
        assertEquals(compact.iconSize * IOS_ICON_CORNER_RATIO, compact.iconCornerRadius, 0.01f)

        val standard = IosDesktopMetrics.compute(
            size = IntSize((393 * unit).toInt(), (852 * unit).toInt()),
            unit = unit, statusBar = (54 * unit).toInt(), navigationBar = (24 * unit).toInt(),
            columns = 4, rows = 6, displayCornerRadiusPx = 55f * unit,
        )
        assertEquals(64f * unit, standard.iconSize, 0.5f)
        assertEquals(41f * unit, standard.dockCornerRadius, .5f)

        val large = IosDesktopMetrics.compute(
            size = IntSize((430 * unit).toInt(), (932 * unit).toInt()),
            unit = unit, statusBar = (59 * unit).toInt(), navigationBar = (24 * unit).toInt(),
            columns = 4, rows = 6, displayCornerRadiusPx = 55f * unit,
        )
        assertEquals(68f * unit, large.iconSize, 0.5f)

        // Gesture mode (navigationBar = 0): Dock left, right, and bottom margins are equal.
        val gesture = IosDesktopMetrics.compute(
            size = IntSize((393 * unit).toInt(), (852 * unit).toInt()),
            unit = unit, statusBar = (54 * unit).toInt(), navigationBar = 0,
            columns = 4, rows = 6, displayCornerRadiusPx = 55f * unit,
        )
        assertEquals(gesture.dockRect.left, (393 * unit) - gesture.dockRect.right, 0.5f)
        assertEquals(gesture.dockRect.left, (852 * unit) - gesture.dockRect.bottom, 0.5f)

        // The modern dock keeps its additional icon inset even with empty slots.
        val x0 = standard.dockIconX(0, 4)
        val x3 = standard.dockIconX(3, 4)
        assertEquals(standard.dockRect.center.x, (x0 + x3) * 0.5f, 0.1f)
        assertEquals(standard.dockRect.center.x, standard.dockIconX(0, 1), 0.01f)
        assertEquals(standard.firstIconLeft + 19f + standard.iconSize / 2, x0, .5f)
        assertTrue(standard.dockIconSize(5) <= standard.iconSize)

        val phone = IosDesktopMetrics.compute(IntSize(1206, 2622), 3f, 186, 0, 4, 6, 186f)
        assertEquals(91f, phone.firstIconLeft, .5f)
        assertEquals(270f, phone.firstIconTop, .5f)
        assertEquals(301f, phone.rowHeight, .5f)
        assertEquals(493f, phone.smallWidgetWidth, 1f)
        assertEquals(51f, phone.dockRect.left, .5f)
        assertEquals(2261f, phone.dockRect.top, .5f)
        assertEquals(117f, phone.dockCornerRadius, .5f)
        assertEquals(471f, phone.dockIconX(0, 2), .5f)
        assertEquals(2156f, phone.indicatorCenterY, .5f)
    }

    @Test
    fun unlockProjectsIconsFromTheCoverSheetCenterAndMovesTheDockAsOneLayer() {
        val center = Item(1, "Center", cell = Cell(1, 2, 3))
        val outer = Item(2, "Corner", cell = Cell(1, 0, 5))
        val dock = Item(3, "Dock", cell = Cell(0, 0, 0, HOTSEAT))
        val workspace = Workspace(Grid(4, 6, 4), listOf(1), listOf(center, outer, dock))
        val state = HomeState(workspace, mapOf(Preference.APPEARANCE to "ios"))
        val geometry = Geometry(IntSize(1125, 2436), 3f, 150, 0, state)
        val flight = IosUnlockProjection(geometry, workspace.items, rtl = false)
        assertEquals(.42, iosUnlockResponse(0f), 1e-6)
        assertEquals(.586, iosUnlockResponse(225f), .001)
        assertEquals(iosUnlockResponse(366f), iosUnlockResponse(460f), 1e-6)
        assertEquals(0f, flight.scale(center.id))
        assertEquals(1f, flight.scale(dock.id))
        assertEquals(1240f, flight.dockOffset, .5f)
        flight.update(.155f)
        assertEquals(1.94f, flight.scale(center.id), .04f)
        assertTrue(flight.scale(outer.id) > flight.scale(center.id))
        flight.update(.255f)
        assertEquals(1.44f, flight.scale(outer.id), .04f)
        assertEquals(30f, flight.dockOffset / 3f, 1f)
        flight.update(.405f)
        assertEquals(-13f, flight.dockOffset / 3f, .5f)
        flight.update(flight.durationMillis / 1000f)
        assertEquals(1f, flight.scale(outer.id), .002f)
        assertEquals(0f, flight.dockOffset, .5f)
    }

    @Test
    fun pullToSearchUsesProjectedPointTravelAndCancelsWhenReversed() {
        assertEquals(0f, iosSearchOffset(18.5f, 812f))
        assertEquals(24f, iosSearchOffset(42.5f, 812f))
        assertFalse(iosSearchCommits(iosSearchOffset(103f, 812f), 0f))
        assertTrue(iosSearchCommits(iosSearchOffset(191f, 812f), 0f))
        assertFalse(iosSearchCommits(74f, 0f))
        assertTrue(iosSearchCommits(76f, 0f))
        assertTrue(iosSearchCommits(35f, 600f))
        assertFalse(iosSearchCommits(100f, -700f))
        assertFalse(iosSearchCommits(-5f, 1500f))
        val viewport = IntSize(1125, 2436)
        val pill = IntSize(184, 90)
        val interactive = iosSearchFrame(viewport, pill, 2043f, 1014, 3f, .65f, 1f, 0f)
        assertEquals(1077, interactive.width)
        assertTrue(interactive.center.y > 2043)
        val frames = (0..100).map {
            iosSearchFrame(viewport, pill, 2043f, 1014, 3f, 0f, it / 100f)
        }
        assertEquals(pill, frames.first().size)
        assertEquals(2043, frames.first().center.y)
        assertEquals(24, frames.last().left)
        assertEquals(144, frames.last().height)
        assertEquals(2436 - 1014 - 24, frames.last().bottom)
        assertTrue(frames.zipWithNext().all { (a, b) -> a.width < b.width && a.height <= b.height && a.top > b.top })

        // iPhone 13 mini, tap and dismiss. Both the width and center pass the endpoint.
        val peak = iosSearchSpring.progress(.392f)
        val wide = iosSearchFrame(viewport, pill, 2043f, 1014, 3f, 0f, peak)
        val narrow = iosSearchFrame(viewport, pill, 2043f, 1014, 3f, 0f, 1f - peak)
        assertEquals(363f, wide.width / 3f, 1f)
        assertEquals(56.5f, narrow.width / 3f, 1f)
        assertEquals(438.5f, wide.center.y / 3f, .5f)
        assertEquals(684.5f, narrow.center.y / 3f, .5f)

        val withoutPill = iosSearchFrame(viewport, IntSize.Zero, 2043f, 1014, 3f, .75f, 0f)
        assertEquals(viewport.height, withoutPill.top)
        assertEquals(frames.last().size, withoutPill.size)
        assertEquals(frames.last(), iosSearchFrame(viewport, IntSize.Zero, 2043f, 1014, 3f, 0f, 1f))
    }

    @Test
    fun iosStackWidgetScaleMatchesIos27Law() {
        assertEquals(1, iosStackEditorTarget(180f, 49f, 180f, 1f, 4))
        assertEquals(2, iosStackEditorTarget(180f, 50f, 180f, 1f, 4))
        assertEquals(0, iosStackEditorTarget(180f, -60f, 180f, 1f, 4))
        assertEquals(0, iosStackEditorTarget(0f, -650f, 180f, 1f, 4))
        assertEquals(4, iosStackEditorTarget(720f, 650f, 180f, 1f, 4))
        val opening = iosStackEditorFrame(StackFrame(), .11f, closing = false)
        val reverse = iosStackEditorFrame(opening, 0f, closing = true)
        assertEquals(opening.style, reverse.style, 0f)
        assertEquals(0f, iosStackEditorFrame(reverse, IOS_STACK_ZOOM_DURATION, closing = true).style, 0f)
        val position = IosStackPosition(listOf(11L, 12L, 13L), 11L)
        for (expected in listOf(12L, 13L, 11L)) {
            position.offset = -100f
            val step = iosStackStep(position.offset, 0f, 160f, 1f)
            assertEquals(expected, position.select(step, 160f))
            assertEquals(60f, position.offset, 0f)
        }
        assertEquals(13L, position.select(-1, 160f))
        assertEquals(-100f, position.offset, 0f)
        assertEquals(0, iosStackStep(15f, 0f, 160f, 1f))
        assertEquals(-1, iosStackStep(30f, 1200f, 160f, 1f))
        val widthDp = 158f
        val heightDp = 158f
        assertEquals(1f, iosStackWidgetScale(widthDp, heightDp, 0f, tracking = false), 1e-4f)
        assertEquals(1f - 6f / widthDp, iosStackWidgetScale(widthDp, heightDp, 0f, tracking = true), 1e-4f)
        assertEquals(1f - 46f / widthDp, iosStackWidgetScale(widthDp, heightDp, heightDp, tracking = false), 1e-4f)
        val half = iosStackWidgetScale(widthDp, heightDp, heightDp * 0.5f, tracking = false)
        val full = iosStackWidgetScale(widthDp, heightDp, heightDp, tracking = false)
        assertTrue(half in full..1f)
        assertEquals(
            half * (1f - 6f / widthDp),
            iosStackWidgetScale(widthDp, heightDp, heightDp * 0.5f, tracking = true),
            1e-4f,
        )
    }

    @Test
    fun iosDeckRecentLayoutMatchesSpringBoardDeckParameters() {
        val unit = 3f
        val width = 393f * unit
        val height = 852f * unit
        val deck = RecentLayout(IOS_DECK_STYLE, width, height, unit, buttons = true)
        assertTrue(deck.iosDeck)
        assertTrue(deck.stack)
        assertFalse(deck.vertical)
        assertEquals(IOS_DECK_CARD_SCALE, deck.scale, 1e-4f)
        assertEquals(height * IOS_DECK_CENTER_Y_RATIO, deck.centerY, 0.5f)
        assertEquals(IOS_DECK_HEADER_HEIGHT_DP * unit, deck.header, 0.01f)

        val d0 = deck.depth(0f, 0f, 4)
        val d1 = deck.depth(1f, 0f, 4)
        val d2 = deck.depth(2f, 0f, 4)
        assertEquals(0f, deck.shift(0f, 0f, d0), 0.5f)
        assertTrue(deck.shift(1f, 0f, d1) < 0f)
        assertTrue(deck.shift(2f, 0f, d2) < deck.shift(1f, 0f, d1))
        assertEquals(iosDeckMagnification(d1), deck.magnification(d1), 1e-4f)
        assertEquals(1f, deck.titleAlpha(d0, index = 0), 1e-4f)
        assertEquals(0f, deck.titleAlpha(d1, index = 1), 1e-4f)
        assertTrue(iosDeckTitleAlpha(-0.15f, index = 1) > 0.99f)
        assertEquals(0f, iosDeckTitleAlpha(-0.01f, index = 0), 1e-4f)

        val mini = RecentLayout(IOS_DECK_STYLE, 1125f, 2436f, 3f)
        val page = mini.pageForIndex(mini.firstPage(false, 3), 3)
        assertEquals(0f, mini.pageForIndex(mini.firstPage(true, 3), 3))
        assertEquals(page, mini.restingPage(page, 2))
        assertEquals(2f, mini.restingPage(2f, 2))
        assertEquals(1f, mini.pageForIndex(1, 2))
        assertEquals(31f, mini.headerInset)
        assertEquals(42f, mini.header / unit, .01f)
        assertEquals(398f, mini.deckExitDistance(0f, 3) / unit, 1f)
        // At the oldest task, the second preloaded neighbor would cross the screen during exit.
        val last = 7f
        val exit = mini.deckExitDistance(last, 8)
        fun visibleAtExit(index: Int, translation: Float = 0f): Boolean {
            val depth = mini.depth(index.toFloat(), last, 8)
            val shift = mini.shift(index.toFloat(), last, depth, 8)
            return mini.deckCardVisible(shift + translation, mini.magnification(depth), mini.cardAlpha(index, depth))
        }
        assertTrue(visibleAtExit(7))
        assertTrue(visibleAtExit(6))
        assertFalse(visibleAtExit(5))
        assertTrue(visibleAtExit(5, -exit))
        assertFalse(visibleAtExit(6, -exit - 1f))
        assertFalse(mini.deckCardVisible(0f, 1f, .01f))
        val hold = HomeHoldMotion(24f / 375f, ios = true)
        hold.aim(427f / 812f, true, 187f / 375f, 190f / 375f)
        repeat(90) { hold.advance(1f / 120f) }
        assertEquals(65f, hold.left * 375f, 1f)
        assertEquals(479f, hold.scale * 812f, 2f)
        assertEquals(398f, hold.centerY * 812f, 1f)
        assertEquals(1f, iosGestureCardScale(0f, fromHome = false), 0f)
        hold.aim(0f, false)
        repeat(180) { hold.advance(1f / 120f) }
        assertEquals(0f, hold.left, 0f)
        assertEquals(26f, mini.headerIcon)
        val left = listOf(278f, 81.6f, 15.5f)
        for (index in left.indices) {
            val depth = mini.depth(index.toFloat(), page, left.size)
            val scale = mini.magnification(depth)
            val offset = mini.shift(index.toFloat(), page, depth)
            val x = (mini.width - mini.cardWidth * scale) * .5f + offset
            assertEquals(left[index], x / 3, .6f)
        }
        assertEquals(0f, mini.cardAlpha(3, -.54f))
        assertEquals(1f, iosDeckHeaderOpacity(-.285f))
        assertEquals(.55f, iosDeckHeaderOpacity(-.385f), .001f)
        assertEquals(0f, iosDeckDimming(0, -.31f))
        assertEquals(.158f, iosDeckDimming(1, -.31f), .001f)

        // Default HyperOS stack layout remains unchanged.
        val hyper = RecentLayout("stack", width, height, unit, buttons = true)
        assertFalse(hyper.iosDeck)
        assertTrue(hyper.stack)
        assertEquals(.68f, hyper.scale, 1e-4f)
        assertEquals(height * .485f, hyper.centerY, 0.5f)
        assertEquals(37f * unit, hyper.header, 0.01f)

        // Fling projection is finite and stays within valid page bounds.
        val fling = RecentFling(deck, start = 1f, pixelsPerSecond = 2600f, lastPage = 3)
        assertTrue(fling.target in 0f..3f)
        assertEquals(fling.target, fling.position(fling.duration), 1e-3f)
    }

    @Test
    fun deckKeepsTheGrabbedCardUnderTheFingerAndQuantizesAfterRelease() {
        val deck = RecentLayout(IOS_DECK_STYLE, 375f, 812f, 1f)
        fun edge(index: Int, page: Float): Float {
            val depth = deck.depth(index.toFloat(), page, 8)
            return (deck.width - deck.cardWidth * deck.magnification(depth)) / 2f +
                deck.shift(index.toFloat(), page, depth)
        }

        // Same home entry, pan, hold and reversal as the phone recording.
        val drag = IosDeckDrag(deck, 7, 0f, 80f, 95f, 0L)
        assertEquals(0f, drag.move(95f, 0L), .001f)
        val mid = drag.move(196f, 275L)
        assertEquals(158f, edge(0, mid), 3f)
        val held = drag.move(300f, 560L)
        assertEquals(262.5f, edge(0, held), 3f)
        assertEquals(76.5f, edge(1, held), 2f)
        assertEquals(0f, drag.releaseSpeed(300f, 920L))
        assertEquals(mid, drag.move(196f, 1210L), .001f)
        val reversed = drag.move(80f, 1530L)
        assertTrue(reversed < 0f)
        assertEquals(0f, RecentFling(deck, reversed, 0f, 7).target)

        // The partially exposed second card has much higher scroll gain.
        val exposed = IosDeckDrag(deck, 7, 0f, 34f, 48f, 0L)
        val back = exposed.move(275f, 460L)
        assertEquals(231f, edge(1, back), 4f)
        assertTrue(back > held)

        val short = IosDeckDrag(deck, 7, 0f, 140f, 151f, 0L)
        val after = short.move(180f, 260L)
        val forward = RecentFling(deck, after, 0f, 7, short.direction)
        assertEquals(deck.pageForIndex(1, 8), forward.target, .001f)
        assertEquals(after, forward.position(0f), .001f)
        assertEquals(209.5f, edge(0, forward.position(.2f)), 8f)
        assertEquals(forward.target, forward.position(forward.duration), .001f)
        assertEquals(0f, RecentFling(deck, after, 0f, 7, -1f).target)
        val single = IosDeckDrag(deck, 0, 0f, 100f, 112f, 0L).move(200f, 220L)
        assertTrue(single > .05f && single < .2f)
        assertEquals(0f, RecentFling(deck, single, 1200f, 0).target)

        // The kill scroll view targets a whole page. Slow, short lifts must settle back.
        assertFalse(iosDeckDismisses(155f, 0f, 676f, .7f))
        assertFalse(iosDeckDismisses(40f, 1250f, 676f, .7f))
        assertTrue(iosDeckDismisses(155f, 900f, 676f, .7f))
        assertTrue(iosDeckDismisses(349f, 0f, 676f, .7f))
        assertFalse(iosDeckDismisses(349f, -800f, 676f, .7f))
        assertEquals(0f, deck.pageAfterDeckRemoval(deck.pageForIndex(1, 8), 0, 8))
        assertEquals(6f, deck.pageAfterDeckRemoval(7f, 7, 8))
        assertEquals(deck.shift(1f, 0f, deck.depth(1f, 0f, 8)) * .5f,
            deck.interpolatedDeckShift(1f, 0f, -.5f, 8), .001f)
    }

    @Test
    fun swipeHomeSeparatesBothNeighborsFromTheCenteredTaskAndCanCancel() {
        val deck = RecentLayout(IOS_DECK_STYLE, 393f, 852f, 1f)
        val page = deck.pageForIndex(2, 7)
        val swipe = IosDeckHome(deck, page, 7, 1f, deck.width / 2f, 32f)
        val center = requireNotNull(swipe.selected)
        assertEquals(2, center.index)
        val newer = swipe.cards.first { it.index == 1 }
        val older = swipe.cards.first { it.index == 3 }
        swipe.move(0f, 116f)
        repeat(30) { swipe.advance(1f / 120f) }
        assertTrue(newer.pose.x - newer.pose.width / 2f > newer.origin.x - newer.origin.width / 2f)
        assertTrue(older.pose.x < older.origin.x)
        assertTrue(center.pose.width < center.origin.width)
        assertEquals(deck.width / 2f, center.pose.x, 1f)
        assertEquals((deck.width + 24f) * newer.pose.width / deck.width, newer.pose.x - center.pose.x, 2f)
        swipe.move(0f, 25f)
        repeat(18) { swipe.advance(1f / 120f) }
        assertTrue(newer.pose.x - center.pose.x > deck.width * .6f)
        assertFalse(swipe.release(0f, 0f, 6.3f))
        repeat(58) { swipe.advance(1f / 120f) }
        assertEquals(newer.origin.x, newer.pose.x, .5f)
        assertEquals(older.origin.x, older.pose.x, .5f)

        val mirrored = IosDeckHome(deck, page, 7, -1f, deck.width / 2f, 32f)
        mirrored.move(0f, 140f)
        repeat(12) { mirrored.advance(1f / 120f) }
        assertTrue(mirrored.release(30f, 800f, 6.3f))
        mirrored.flyOutNeighbors(.32f)
        assertTrue(mirrored.cards.first { it.index == 1 }.pose.x < 0f)
        assertTrue(mirrored.cards.first { it.index == 3 }.pose.x > deck.width)
    }

    @Test
    fun iosTransitionAndSceneSpringsSettleCleanlyWithoutAffectingHyperOs() {
        assertEquals(0.24, iosOpenResponse(0.5), 1e-4)
        assertEquals(0.24, iosOpenResponse(0.0), 1e-4)
        assertEquals(0.24, iosOpenResponse(1.0), 1e-4)
        assertEquals(0.425, iosCloseLayoutResponse(0.0), 1e-4)
        assertEquals(0.375, iosCloseLayoutResponse(1.0), 1e-4)
        assertEquals(0.80, iosClosePositionDamping(0.0), 1e-4)
        assertEquals(0.86, iosClosePositionDamping(1.0), 1e-4)
        assertEquals(0.45, iosClosePositionResponse(0.0), 1e-4)
        assertEquals(0.55, iosClosePositionResponse(1.0), 1e-4)

        // iOS 27.2 Genie warp direction & per-row spring asymmetry
        assertEquals(-1.0, iosGenieAmountY(1.0, opening = true), 1e-4)
        assertEquals(1.0, iosGenieAmountY(1.0, opening = false), 1e-4)
        assertEquals(-0.75, iosGenieAmountY(0.0, opening = false), 1e-4)
        val topRespOpen = iosGenieRowResponse(0.24, -1.0, 0.0, opening = true)
        val botRespOpen = iosGenieRowResponse(0.24, -1.0, 1.0, opening = true)
        assertTrue(topRespOpen < botRespOpen)

        val icon = WindowPose(200f, 2100f, 180f, 180f, 1f, WindowCorners(0.26f), 0f)
        val screen = WindowPose(540f, 1200f, 1080f, 2400f, 2400f / 1080f, WindowCorners(0.08f), 1f)
        val openIos = TransitionMotion(opening = true, relativeY = 0.88f, ios = true)
        val openMid = openIos.travel(0.08f, WindowSample(icon, 0f), screen)
        val openEnd = openIos.travel(openIos.duration, WindowSample(icon, 0f), screen)
        assertTrue(openMid.width in icon.width..screen.width * 1.15f)
        assertTrue(openMid.cornerRatios.topLeft != openMid.cornerRatios.bottomLeft)
        assertEquals(screen, openEnd)

        val closeIos = TransitionMotion(opening = false, relativeY = 0.9f, ios = true)
        val closeMid = closeIos.travel(0.14f, WindowSample(screen, 1f), icon)
        val closeEnd = closeIos.travel(closeIos.duration, WindowSample(screen, 1f), icon)
        assertTrue(closeMid.cornerRatios.topLeft != closeMid.cornerRatios.bottomLeft)
        assertEquals(icon, closeEnd)

        val overviewIos = TransitionMotion(opening = true, relativeY = 0.5f, overview = true, ios = true)
        assertTrue(overviewIos.size(overviewIos.duration * 0.5f) in 0f..1f)
        assertEquals(overviewIos.center(.16f), overviewIos.size(.16f), .0001f)
        val card = TransitionMotion(opening = true, relativeY = .5f, ios = true, fromTask = true)
        val source = screen.copy(width = screen.width * .7f, height = screen.height * .7f)
        val growing = card.travel(.15f, WindowSample(source, 0f), screen)
        assertEquals(.77f, card.center(.15f), .01f)
        assertEquals(card.center(.15f), card.size(.15f), .0001f)
        assertEquals(growing.cornerRatios.topLeft, growing.cornerRatios.bottomLeft, 0f)
        assertEquals(1f, growing.alpha, 0f)
        assertEquals(screen, card.travel(card.duration, WindowSample(source, 0f), screen))

        val workspaceIos = WorkspaceSpring(0f, fromTask = false, ios = true)
        workspaceIos.aim(away = true, overview = true)
        repeat(120) { workspaceIos.advance(0.016f) }
        assertEquals(0.95f, workspaceIos.scale, 0.01f)
        assertEquals(1f, workspaceIos.blur, 0.01f)

        val wallpaperIos = WallpaperSpring { true }
        wallpaperIos.aim(0.7f, following = false)
        repeat(180) { wallpaperIos.advance(0.016f) }
        assertEquals(.5f, wallpaperIos.position, .001f)
        wallpaperIos.aim(.3f)
        repeat(180) { wallpaperIos.advance(.016f) }
        assertEquals(1f, wallpaperIos.position, 0f)
        wallpaperIos.aim(.5f, following = true)
        repeat(30) { wallpaperIos.advance(.016f) }
        assertEquals(.75f, wallpaperIos.position, .001f)
        val reversed = wallpaperIos.position
        wallpaperIos.aim(1f)
        assertEquals(reversed, wallpaperIos.position, 0f)
        repeat(180) { wallpaperIos.advance(.016f) }
        assertEquals(1f, wallpaperIos.position, 0f)

        val sfParams = surfaceParameters(
            WindowSample(icon, 0f), screen, side = 180, opening = true, speed = 1f, ios = true, relativeY = 0.5f,
        )
        assertEquals(170, sfParams.size)
        assertTrue(sfParams.all { it.isFinite() })

        // Exact 19-spring hyperGenie model: open, close, host viewport, and velocity-preserving mid-flight retarget
        val winRect = GenieRect(0.0, 0.0, 1224.0, 2912.0)
        val phoneRect = GenieRect(84.0, 2628.0, 199.0, 199.0)
        val params = requireNotNull(genieParametersForIcon(phoneRect, winRect))
        val hostMin = requireNotNull(genieHostViewportForIcon(phoneRect, winRect))
        assertTrue("Host viewport must have full window aspect", abs(hostMin.height / hostMin.width - winRect.height / winRect.width) < 1e-4)

        val anim = GenieAnimation()
        assertTrue(anim.reset(params.copy(response = IOS_GENIE_OPENING_RESPONSE), minimized = true))
        val startMesh = FloatArray(18)
        anim.writeContourMesh(startMesh)
        // Minimized contour placed inside hostMin must match the exact physical icon bounds
        val mappedLeft = hostMin.left + startMesh[0] * hostMin.width
        val mappedTop = hostMin.top + startMesh[1] * hostMin.height
        val mappedW = (startMesh[4] - startMesh[0]) * hostMin.width
        val mappedH = (startMesh[13] - startMesh[1]) * hostMin.height
        assertEquals(phoneRect.left, mappedLeft, 0.5)
        assertEquals(phoneRect.top, mappedTop, 0.5)
        assertEquals(phoneRect.width, mappedW, 0.5)
        assertEquals(phoneRect.height, mappedH, 0.5)

        // Open animation: top edge races ahead of bottom edge -> true Genie funnel!
        assertTrue(anim.retarget(params.copy(response = IOS_GENIE_OPENING_RESPONSE), minimized = false))
        anim.advance(0.08)
        val midMesh = FloatArray(18)
        anim.writeContourMesh(midMesh)
        val topSpan = midMesh[4] - midMesh[0]
        val botSpan = midMesh[16] - midMesh[12]
        assertTrue("Top row must expand wider than bottom row on open ($topSpan vs $botSpan)", topSpan > botSpan * 1.15f)

        // Mid-flight reversal: retarget preserves ALL 19 positions & velocities continuously with zero jump!
        val beforeValues = DoubleArray(19) { anim.scalars[it].value }
        val beforeVels = DoubleArray(19) { anim.scalars[it].velocity }
        assertTrue(anim.retarget(params.copy(response = IOS_GENIE_CLOSING_RESPONSE), minimized = true))
        for (i in 0 until 19) {
            assertEquals(beforeValues[i], anim.scalars[i].value, 1e-12)
            assertEquals(beforeVels[i], anim.scalars[i].velocity, 1e-12)
        }
        // Advancing to settle returns cleanly to minimized endpoint
        repeat(60) { anim.advance(0.016) }
        assertTrue(anim.settled())
    }

    @Test
    fun appearanceNormalizationPrimaryLayoutAndRestoreIsolation() {
        val primary = Workspace(
            grid = Grid(5, 6),
            screens = listOf(1L, 2L),
            items = listOf(
                Item(1L, "Browser", cell = Cell(1L, 0, 0)),
                Item(2L, "Camera", cell = Cell(1L, 1, 0)),
                Item(3L, "Clock", type = ItemType.STACK, cell = Cell(2L, 0, 0), spanX = 2, spanY = 2),
                Item(4L, "Phone", cell = Cell(0L, 0, 0, container = HOTSEAT)),
            ),
            defaultScreen = 1L,
        )
        // Unknown or legacy appearance values fall back cleanly to miuix.
        val unknown = HomeState(primary, preferences = mapOf(Preference.APPEARANCE to "legacy_theme"))
        assertEquals("miuix", unknown.appearance)
        assertFalse(unknown.iosAppearance)
        assertFalse(unknown.iosHome)

        // Simple and Workbench (laptop) modes keep HyperOS behavior even when appearance is ios.
        val simple = HomeState(primary, preferences = mapOf(Preference.APPEARANCE to "ios", Preference.MODE to "elderlyMan"))
        assertTrue(simple.iosAppearance)
        assertFalse(simple.iosHome)
        assertEquals(1f, simple.durationScale, 0f)
        val laptop = HomeState(primary, preferences = mapOf(Preference.APPEARANCE to "ios", Preference.MODE to com.miui.home.model.LAPTOP))
        assertTrue(laptop.iosAppearance)
        assertFalse(laptop.iosHome)

        // restoreOrganization restores the matching iOS layout from savedLayouts when layoutOverride is active,
        // without mutating the primary HyperOS workspace or throwing on grid mismatch.
        val iosProjected = HomeState(primary, preferences = mapOf(Preference.APPEARANCE to "ios")).withIosLayout()
        assertEquals("ios:desktop", iosProjected.layoutOverride)
        val snapshot = iosProjected.primaryLayout()
        val modifiedIos = iosProjected.copy(
            workspace = iosProjected.workspace.copy(items = iosProjected.workspace.items.reversed()),
        )
        val restored = modifiedIos.restoreOrganization(snapshot)
        assertEquals("ios:desktop", restored.layoutOverride)
        assertEquals(iosProjected.workspace, restored.workspace)
        assertEquals(primary, restored.primaryLayout().workspace)
        // A snapshot taken before any iOS layout existed leaves the active iOS layout untouched.
        val preIosSnapshot = HomeState(primary)
        assertEquals(modifiedIos, modifiedIos.restoreOrganization(preIosSnapshot))

        // A widget added only in the themed iOS layout stays owned in the primary-serialized snapshot.
        val iosOnlyWidget = Item(99L, "Weather", type = ItemType.WIDGET, widgetId = 777, cell = Cell(1L, 0, 1), spanX = 2, spanY = 2)
        val withIosWidget = iosProjected.copy(workspace = iosProjected.workspace.copy(items = iosProjected.workspace.items + iosOnlyWidget))
        val serializedSnapshot = withIosWidget.primaryLayout()
        assertFalse(serializedSnapshot.workspace.items.any { it.widgetId == 777 })
        assertTrue(serializedSnapshot.ownsWidget(777))

        // primaryLayout() degrades safely even if savedLayouts is missing the active mode.
        val orphaned = HomeState(primary, layoutOverride = "ios:desktop", savedLayouts = emptyMap())
        assertEquals(primary, orphaned.primaryLayout().workspace)
        assertEquals(null, orphaned.primaryLayout().layoutOverride)
    }

    @Test
    fun iosMathAndGeometryStayFiniteOnDegenerateAndBoundaryInputs() {
        // Zero / ultra-narrow / zero-unit phone and tablet geometry never produces NaN or inverted dock bounds.
        val tinyPhone = IosDesktopMetrics.compute(IntSize.Zero, unit = 0f, statusBar = 100, navigationBar = 100, columns = 0, rows = 0)
        assertTrue(tinyPhone.iconSize.isFinite() && tinyPhone.iconSize >= 1f)
        assertTrue(tinyPhone.dockRect.width >= 1f && tinyPhone.dockRect.height >= 1f)
        assertTrue(tinyPhone.dockCornerRadius.isFinite())

        val tinyPad = iosPadMetrics(
            width = 0f, height = 0f, unit = 0f, status = 48, grid = Grid(2, 2, 16),
            largeIcons = false, center = 0f, dockBottom = 0f, pinned = 0, first = 0, trailing = 0, divider = false,
        )
        assertTrue(tinyPad.iconSize.isFinite() && tinyPad.iconSize >= 1f)
        assertTrue(tinyPad.dockRect.width.isFinite() && tinyPad.dockRect.height.isFinite())

        val tinySwitcher = IosGridSwitcher(width = 0f, height = 0f, unit = 0f, statusBar = 48, dockHeight = 120f)
        assertTrue(tinySwitcher.scale.isFinite() && tinySwitcher.scale > 0f)
        assertTrue(tinySwitcher.top.isFinite() && tinySwitcher.top >= 0f)

        // IosDeckHome handles empty task count and clamps blurProgress.
        val phoneDeck = RecentLayout(IOS_DECK_STYLE, 1080f, 2400f, 3f)
        val emptyHome = IosDeckHome(phoneDeck, page = 0f, count = 0, direction = 1f, downX = 540f, radius = 48f)
        assertEquals(null, emptyHome.selected)
        emptyHome.move(20f, 300f)
        emptyHome.advance(0.016f)
        emptyHome.flyOutNeighbors(0.016f)
        assertTrue(emptyHome.blurProgress in 0f..1f)

        // IosDeckDrag handles deep stacks (depth far below -layout.scale / slope) and single/empty decks without NaN.
        val deepDrag = IosDeckDrag(phoneDeck, last = 60, start = 58f, downX = 540f, firstX = 550f, timeMillis = 100L)
        val moved = deepDrag.move(200f, 132L)
        assertTrue(moved.isFinite())
        val emptyFling = com.miui.home.theme.ios.IosDeckFling(phoneDeck, start = 0f, speed = 500f, last = -1, direction = 1f)
        assertEquals(0f, emptyFling.target, 0f)
        assertTrue(emptyFling.position(Float.NaN).isFinite())
        assertTrue(emptyFling.position(-1f).isFinite())

        // IosStackEditor target & IosStackPosition sync / bounds.
        assertEquals(0, iosStackEditorTarget(offset = 100f, velocity = 500f, step = 0f, unit = 3f, last = 3))
        assertEquals(0, iosStackEditorTarget(offset = Float.NaN, velocity = 0f, step = 100f, unit = 3f, last = 3))
        assertEquals(0, iosStackEditorTarget(offset = 50f, velocity = 0f, step = 100f, unit = 3f, last = 0))
        assertEquals(0, iosStackStep(offset = 100f, velocity = 1000f, height = 0f, unit = 3f))
        val stackPos = IosStackPosition(listOf(10L, 20L, 30L), initial = 999L)
        assertEquals(10L, stackPos.selected)
        stackPos.sync(30L)
        assertEquals(30L, stackPos.selected)
        assertEquals(2, stackPos.index)

        // Genie model guards near-critical overdamped springs, invalid rects, and oversized icons.
        val win = GenieRect(0.0, 0.0, 1080.0, 2400.0)
        assertEquals(null, genieParametersForIcon(GenieRect(0.0, 0.0, 600.0, 600.0), win))
        assertEquals(null, genieParametersForIcon(GenieRect(0.0, 0.0, 0.0, 100.0), win))
        val scalar = com.miui.home.theme.ios.GenieScalar(value = 0.0, velocity = 5.0, target = 1.0, response = 0.3)
        assertTrue(com.miui.home.theme.ios.advanceGenieScalar(scalar, 0.016, 1.0 + 1e-12))
        assertTrue(scalar.value.isFinite() && scalar.velocity.isFinite())
        val uninitialized = GenieAnimation()
        val mesh = FloatArray(18)
        uninitialized.writeContourMesh(mesh)
        assertTrue(mesh.all { it.isFinite() })

        // IosLibraryMotion reset and rubber band non-positive range guards.
        assertEquals(0f, com.miui.home.theme.ios.iosRubberBand(-10f, 100f), 0f)
        assertEquals(0f, com.miui.home.theme.ios.iosRubberBand(10f, 0f), 0f)
        val libMotion = IosLibraryMotion()
        libMotion.beginDrag(0f)
        libMotion.drag(-50f, 0f)
        assertTrue(libMotion.pan.isFinite())
        libMotion.reset()
        assertFalse(libMotion.visible)
        assertEquals(0f, libMotion.pan, 0f)
    }
}
