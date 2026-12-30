package com.miui.home.ui

import android.content.pm.ShortcutInfo
import android.graphics.Bitmap
import android.graphics.Rect as AndroidRect
import android.os.SystemClock
import com.miui.home.HomeHaptics
import android.view.MotionEvent
import androidx.compose.animation.core.spring
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.LayoutCoordinates
import com.miui.home.R
import com.miui.home.home
import com.miui.home.launcher.Launcher
import com.miui.home.launcher.installAction
import com.miui.home.model.AppEntry
import com.miui.home.model.Cell
import com.miui.home.model.MAX_STACK_WIDGETS
import com.miui.home.model.HOTSEAT
import com.miui.home.model.LAPTOP_APPS
import com.miui.home.model.packApps
import com.miui.home.model.DESKTOP
import com.miui.home.model.Workspace
import com.miui.home.model.Item
import com.miui.home.model.Preference
import com.miui.home.model.ItemType
import com.miui.home.launcher.phonePin
import com.miui.home.model.isLauncherTablet
import com.miui.home.model.appKey
import com.miui.home.recents.HomeTransitions
import com.miui.home.theme.ios.IosSearchMotion
import com.miui.home.theme.ios.LibraryIcon
import com.miui.home.theme.ios.iosDragEdge
import com.miui.home.theme.ios.iosDragPeek
import com.miui.home.theme.ios.trackIosSearch
import com.miui.home.widget.SystemMaml
import com.miui.home.widget.themePackage
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

enum class Panel { NONE, SETTINGS, WIDGETS, PAGES, EFFECTS, DRAWER, SEARCH, SEARCH_MENU }

class DragSource(val entry: AppEntry, val shortcut: ShortcutInfo? = null, val icon: Bitmap? = null) {
    var bounds = Rect.Zero
    var hitArea: Rect? = null
}

data class Drag(val item: Item, val pointer: Offset, val grab: Offset, val bounds: Rect, val source: DragSource? = null) {
    val center get() = pointer - grab
}

data class DropTarget(val cell: Cell, val partner: Long? = null) {
    fun place(space: Workspace, source: Drag, selection: Set<Long>): Workspace {
        if (source.source != null) return space.place(source.item, cell, partner != null)
        if (cell.container == HOTSEAT && partner != null) {
            val ids = if (source.item.id in selection) selection else setOf(source.item.id)
            return space.makeFolder(ids + partner, partner)
        }
        return space.moveSelection(source.item.id, selection, cell, partner != null)
    }
}

@Stable
class Interactions internal constructor(
    val activity: Launcher,
    internal val desktop: Interactions? = null,
    internal val appDock: AppDock? = null,
) {
    val home = activity.home
    internal val tablet = activity.isLauncherTablet()
    val bounds = mutableMapOf<Long, Rect>()
    internal val coordinates = mutableMapOf<Long, LayoutCoordinates>()
    internal val labels = mutableMapOf<Long, LayoutCoordinates>()
    internal val folderPreviews = mutableMapOf<Long, Map<Long, Rect>>()
    val widgetLayers = mutableStateMapOf<Long, GraphicsLayer>()
    internal val mamlHosts = mutableMapOf<Long, SystemMaml.Host>()
    internal val displayedPhotos = mutableMapOf<Pair<Long, Int>, Pair<String?, Int>>()
    var editing by mutableStateOf(false)
    internal var dismissedSparePage by mutableStateOf(false)
    internal val showsSparePage get() = draggingId != null || editing && !dismissedSparePage
    internal val editZoom = EditZoom()
    internal val thumbnails = mutableStateMapOf<Long, Rect>()
    internal val thumbnailTarget by derivedStateOf {
        val pointer = drag?.pointer
        if (!editing || pointer == null) null else thumbnails.entries.firstOrNull { it.value.contains(pointer) }?.key
    }
    var widgetFilter by mutableStateOf<AppEntry?>(null)
    var panel by mutableStateOf(Panel.NONE)
    var previewEffect by mutableStateOf<String?>(null)
    private var openFolder by mutableStateOf<Long?>(null)
    internal var folderChangeNanos: Long? = null
        private set
    var folderId: Long?
        get() = openFolder
        set(value) {
            if (openFolder == value) return
            outsideFolder = false
            folderZone?.finishRename?.invoke()
            folderChangeNanos = System.nanoTime()
            if (activity.primary) home.transitions.finishIconReturns()
            openFolder = value
        }
    internal var stackPanel by mutableStateOf<StackPanel?>(null)
    internal val themeOptions = mutableStateMapOf<Long, List<com.miui.home.widget.ThemeOption>>()
    internal val stackContent = mutableMapOf<Long, @androidx.compose.runtime.Composable (StackCard) -> Unit>()
    var selected by mutableStateOf(emptySet<Long>())
    var menu by mutableStateOf<Item?>(null)
    internal var pendingRemoval by mutableStateOf<Item?>(null)
    internal var pressedId by mutableStateOf<Long?>(null)
    internal var holdingMenu by mutableStateOf(false)
    internal var menuAnchor by mutableStateOf<Item?>(null)
    var customize by mutableStateOf<Item?>(null)
    var drag by mutableStateOf<Drag?>(null)
    internal var resizing by mutableStateOf<CornerResize?>(null)
    var pagingDrag by mutableStateOf(false)
    val draggingId by derivedStateOf { drag?.item?.id }
    var folderZone: FolderDropZone? = null
    internal var outsideFolder by mutableStateOf(false)
        private set
    var displacement by mutableStateOf<Map<Long, Cell>>(emptyMap())
    var mergeTarget by mutableStateOf<Long?>(null)
    fun overRemoveArea(point: Offset): Boolean = !geometry.ios && point.y < geometry.status + 42f * geometry.density &&
        abs(point.x - geometry.size.width / 2f) < 56f * geometry.density
    private var enteredFolderAt: Offset? = null
    val externalIcons = mutableSetOf<DragSource>()
    var drawerMenu by mutableStateOf<AppEntry?>(null)
    var drawerTracking by mutableStateOf(false)
    var drawerVelocity = 0f
    var drawerReleaseNanos: Long? = null
    var drawerEditing by mutableStateOf(false)
    var drawerProgress by mutableFloatStateOf(0f)
    val showingDrawer by derivedStateOf { drawerProgress > 0f || panel == Panel.DRAWER }
    var drawerScrolled: () -> Boolean = { false }
    internal var drawerIndex = Rect.Zero
    var inAppLibrary by mutableStateOf(false)
    internal var libraryLaunch: LibraryIcon? = null
    var libraryOverlay by mutableStateOf(false)
    internal var homeSearch by mutableStateOf<IosSearchMotion?>(null)
    var workOnly by mutableStateOf(false)
    var activePage by androidx.compose.runtime.mutableLongStateOf(1L)
    internal var externalDock = false
    lateinit var geometry: Geometry
    val inModal get() = stackPanel != null || menu != null || pendingRemoval != null || customize != null ||
        panel != Panel.NONE || libraryOverlay
    val canGoBack get() = drag != null || inModal || folderId != null || editing
    val launcherState get() = requireNotNull(home.state.value).let { state ->
        val apps = if (desktop != null) state.savedLayouts[LAPTOP_APPS] else null
        if (apps == null) state else state.copy(workspace = apps)
    }

    internal fun layout(transform: (Workspace) -> Workspace) {
        if (desktop == null) {
            home.layout(transform)
            return
        }
        val rtl = activity.resources.configuration.layoutDirection == android.view.View.LAYOUT_DIRECTION_RTL
        home.edit { state ->
            val apps = state.savedLayouts[LAPTOP_APPS] ?: return@edit state
            if (!state.laptop || state.locked) return@edit state
            val next = transform(apps).packApps(rtl)
            state.copy(savedLayouts = state.savedLayouts + (LAPTOP_APPS to next))
        }
    }

    internal fun addToDesktop(item: Item) {
        menu = null
        if (inAppLibrary) {
            val key = item.appKey() ?: return
            home.edit(onSaved = { saved ->
                val page = saved.workspace.items.firstOrNull { it.onDesktop && it.appKey() == key }?.cell?.screen
                if (page != null) home.openPage.value = page
            }) { state ->
                if (state.locked || state.layoutOverride == null || state.workspace.items.any { it.appKey() == key }) state
                else state.copy(workspace = state.workspace.add(item, state.workspace.screens.last()))
            }
            return
        }
        val root = desktop ?: return
        val screen = root.activePage
        home.layout { workspace ->
            if (workspace.items.any { it.intent == item.intent && it.profile == item.profile }) {
                home.toast(R.string.phone_pin_exists)
                workspace
            } else workspace.add(item, screen)
        }
    }

    fun haptic() {
        home.haptics.play(HomeHaptics.Effect.HOLD)
    }

    // A graphics-layer flight can finish without another layout callback. Resolve the
    // current transform when a gesture starts, especially inside a moving folder.
    internal fun currentBounds(id: Long): Rect? {
        if (externalDock) launcherState.workspace.items.firstOrNull { it.id == id && it.inDock }
            ?.let { return workspaceBounds(it) }
        val layout = coordinates[id]
        if (layout != null && layout.isAttached) {
            val current = layout.boundsInRoot()
            if (!current.isEmpty) return current
        }
        val zone = folderZone?.takeIf { it.folder == folderId }
        return zone?.iconBounds(id, geometry.icon) ?: bounds[id]
    }

    fun bounds(id: Long): AndroidRect? = currentBounds(id)?.let {
        AndroidRect(it.left.roundToInt(), it.top.roundToInt(), it.right.roundToInt(), it.bottom.roundToInt())
    }

    internal fun workspaceBounds(item: Item): Rect? {
        if (geometry.split != null && !externalDock) return currentBounds(item.id)
        val state = launcherState
        val transitions = home.transitions
        if (item.inDock) {
            val dock = home.catalog.value.visibleChildren(state, HOTSEAT)
            val index = dock.indexOf(item)
            if (index < 0) return null
            val size = geometry.dockIcon(dock.size)
            val left = (geometry.dockX(index, dock.size) - size / 2f).roundToInt().toFloat()
            val top = (geometry.dockY - size / 2f).roundToInt().toFloat()
            return geometry.mirrorIosBounds(Rect(left, top, left + size, top + size))
        }
        if (!item.onDesktop || item.cell.screen != activePage) return null
        val base = geometry.slotBounds(item, false)
        val x = base.left.roundToInt().toFloat()
        val y = base.top.roundToInt().toFloat()
        val slot = geometry.mirrorIosBounds(Rect(x, y, x + base.width.roundToInt(), y + base.height.roundToInt()))
        return slot.translate(transitions.pageOrigin - transitions.scrollPixels, 0f)
    }

    internal fun returnIcon(pkg: String, user: Int, component: android.content.ComponentName?): HomeTransitions.IconTarget? {
        if (editing || activity.pickingGrid) return null
        // A workspace copy (especially the hidden Dock) cannot receive a Library return.
        if (inAppLibrary) {
            val icon = libraryLaunch ?: return null
            val entry = icon.source.entry
            if (entry.packageName != pkg || entry.userId != user) return null
            if (component != null && component != entry.key.component &&
                home.catalog.value.entries.any { it.key.component == component && it.userId == user }) return null
            val bounds = icon.returnBounds() ?: return null
            return HomeTransitions.IconTarget(bounds, null, true, entry = entry, libraryIcon = icon) { Offset.Zero }
        }
        if (inModal || activePage < 0) return null
        val state = launcherState
        val space = state.workspace
        val catalog = home.catalog.value
        val hidden = catalog.hidden(state)
        val folder = folderId
        val zone = folderZone?.takeIf { it.folder == folder }
        val scene = home.transitions.motion
        var alias: HomeTransitions.IconTarget? = null
        for (item in space.items) {
            if (item.type != ItemType.APP || !catalog.isVisible(item, hidden)) continue
            if (folder != null && item.cell.container != folder) continue
            val parent = if (item.cell.container > 0) space.items.firstOrNull { it.id == item.cell.container } else null
            val root = parent ?: item
            if (folder == null && !root.inDock && (!root.onDesktop || root.cell.screen != activePage)) continue
            val entry = catalog.resolve(item) ?: continue
            if (entry.packageName != pkg || entry.userId != user) continue
            // Input uses the on-screen (possibly pressed or scaled) rectangle. The
            // destination must be in the untransformed grid at the end of the return.
            val slot = when {
                folder != null -> zone?.iconBounds(item.id, geometry.icon)
                parent != null -> {
                    val local = folderPreviews[parent.id]?.get(item.id) ?: continue
                    workspaceBounds(parent)?.let { local.translate(it.topLeft) }
                }
                else -> workspaceBounds(item)
            } ?: continue
            if (slot.isEmpty || slot.left < 0 || slot.right > geometry.size.width ||
                slot.top < 0 || slot.bottom > geometry.size.height) continue
            val rect = AndroidRect(slot.left.roundToInt(), slot.top.roundToInt(), slot.right.roundToInt(), slot.bottom.roundToInt())
            val originX = scene.scrollPixels
            val originY = zone?.offset?.toInt() ?: 0
            val target = HomeTransitions.IconTarget(rect, item.id, root.inDock || zone != null, entry = entry) {
                when {
                    zone != null -> Offset(0f, (originY - zone.offset.toInt()).toFloat())
                    root.inDock -> Offset.Zero
                    else -> Offset(originX - scene.scrollPixels, 0f)
                }
            }
            if (component == null || entry.key.component == component) return target
            if (alias == null) alias = target
        }
        return alias
    }

    internal fun showStack(stack: Item, editing: Boolean, captured: Map<Long, StackPose> = emptyMap()) {
        menu = null
        stackPanel = StackPanel(stack.id, editing, captured)
    }

    fun extractWidget(stack: Item, member: Item) {
        menu = null
        home.layout { space ->
            val current = space.items.firstOrNull { it.id == member.id && it.cell.container == stack.id }
            if (current == null) space else space.moveOut(current.id, stack.cell.screen)
        }
    }

    fun homePressed() {
        libraryOverlay = false
        stackPanel = null
        pendingRemoval = null
        menu = null
        customize = null
        drag = null
        resizing = null
        folderId = null
        drawerMenu = null
        drawerTracking = false
        drawerVelocity = 0f
        drawerReleaseNanos = null
        drawerEditing = false
        panel = Panel.NONE
        widgetFilter = null
        selected = emptySet()
        editing = false
        workOnly = false
    }

    fun back() {
        when {
            pendingRemoval != null -> pendingRemoval = null
            resizing != null -> resizing = null
            drag != null -> drag = null
            customize != null -> customize = null
            stackPanel != null -> stackPanel?.close()
            menu != null -> menu = null
            drawerMenu != null -> drawerMenu = null
            libraryOverlay -> libraryOverlay = false
            panel != Panel.NONE -> panel = Panel.NONE
            folderZone?.finishRename != null -> folderZone?.finishRename?.invoke()
            folderId != null -> folderId = null
            else -> {
                selected = emptySet()
                editing = false
            }
        }
    }

    fun edit(keepFolder: Boolean = false) {
        if (desktop != null) return
        if (activePage < 0L || launcherState.simple && com.miui.home.BuildConfig.FLAVOR == "system") return
        if (launcherState.locked) home.toast(R.string.locked)
        else {
            if (!keepFolder) folderId = null
            menu = null
            editing = true
        }
    }

    fun openWidgetPicker() {
        if (!activity.assistantWidgets.openPicker()) panel = Panel.WIDGETS
    }

    fun select(item: Item) {
        home.haptics.play(HomeHaptics.Effect.SELECT)
        selected = if (item.id in selected) selected - item.id else selected + item.id
    }

    fun open(item: Item) {
        appDock?.let { return it.open(item) }
        when {
            editing && item.isShortcut -> select(item)
            item.isFolder -> folderId = item.id
            editing && item.isStack -> showStack(item, true)
            editing && item.isWidget -> customize = item
            item.isStack -> showStack(item, false)
            item.type == ItemType.PROGRESS -> home.installAction(item, remove = false)
            item.isClock() -> openWidget(item, "com.android.deskclock")
            item.isWeather() -> openWidget(item, "com.miui.weather2")
            item.type == ItemType.MAML -> openWidget(item, item.themePackage())
            else -> {
                desktop?.homePressed()
                activity.launch(item, bounds(item.id))
            }
        }
    }

    internal fun openWidget(item: Item, pkg: String?, intent: android.content.Intent? = null, animate: Boolean = true) {
        val target = intent ?: pkg?.let(activity.packageManager::getLaunchIntentForPackage)
        if (target == null) {
            home.toast(R.string.not_available)
            return
        }
        val host = activity.widgetLaunch
        if (animate && host != null) host.open(item, target) else activity.open(target)
    }

    fun remove(ids: Set<Long>) {
        if (launcherState.locked) return
        val pins = if (launcherState.drawer) emptyList() else launcherState.workspace.items
            .filter { it.id in ids }.mapNotNull { it.phonePin() }
        launcherState.workspace.items.filter { it.type == ItemType.PROGRESS && it.id in ids }
            .forEach { home.installAction(it, remove = true) }
        if (pins.isEmpty()) layout { it.remove(ids, false) } else home.mirror.remove(pins, ids)
        selected = emptySet()
        menu = null
        customize = null
    }

    internal fun requestRemoval(item: Item) {
        menu = null
        if (!launcherState.locked) pendingRemoval = item
    }

    fun longPress(item: Item?) {
        if (launcherState.simple && (item != null || com.miui.home.BuildConfig.FLAVOR == "system")) {
            if (item != null && !item.isWidget) haptic()
            return
        }
        if (item == null) home.haptics.play(HomeHaptics.Effect.EDIT) else haptic()
        if (item != null) {
            if (!editing) {
                if (launcherState.locked && (item.isFolder || item.isWidget)) home.toast(R.string.locked)
                else {
                    menu = item
                    menuAnchor = item
                }
            }
        } else if (!editing) edit(keepFolder = true)
    }

    fun beginExternalDrag(source: DragSource, down: Offset, current: Offset) {
        if (launcherState.locked) return
        val rect = source.bounds
        homePressed()
        menuAnchor = null
        drawerProgress = 0f
        val icon = if (source.shortcut == null) rect else {
            val radius = geometry.icon * .5f
            Rect(down.x - radius, down.y - radius, down.x + radius, down.y + radius)
        }
        drag = Drag(source.entry.item(-1), current, down - icon.center, icon, source)
        enteredFolderAt = null
    }

    fun showDrawerMenu(source: DragSource) {
        if (!activity.primary) {
            drawerMenu = source.entry
            return
        }
        val item = source.entry.item(-1L)
        bounds[item.id] = source.bounds
        menuAnchor = item
        menu = item
    }

    fun trackDrawer(fraction: Float) {
        drawerTracking = true
        drawerProgress = fraction.coerceIn(0f, 1f)
    }

    fun settleDrawer(open: Boolean, velocity: Float, releaseNanos: Long?) {
        drawerReleaseNanos = releaseNanos
        drawerVelocity = velocity
        drawerTracking = false
        panel = if (open) Panel.DRAWER else Panel.NONE
        if (!open) workOnly = false
    }

    fun beginDrag(item: Item, down: Offset, current: Offset) {
        if (launcherState.locked || launcherState.simple && item.isWidget) return
        val rect = currentBounds(item.id) ?: return
        menu = null
        menuAnchor = null
        if (geometry.ios && !editing) edit(keepFolder = true)
        drag = Drag(item, current, down - rect.center, rect)
        enteredFolderAt = null
        outsideFolder = false
    }

    fun dragTo(point: Offset) {
        val current = drag?.copy(pointer = point) ?: return
        drag = current
        val zone = folderZone?.takeIf { it.folder == folderId } ?: return
        val entry = enteredFolderAt
        if (entry != null && (entry - point).getDistance() < geometry.icon / 2) return
        enteredFolderAt = null
        outsideFolder = !zone.bounds.isEmpty &&
            !zone.bounds.inflate(geometry.icon * .4f).contains(zone.localPoint(current.center))
    }

    fun dropTarget(page: Long = activePage): DropTarget? {
        val current = drag ?: return null
        if (thumbnailTarget != null) return null
        val item = current.item
        val point = current.center
        val open = folderId
        if (open != null) {
            val zone = folderZone?.takeIf { it.folder == open }
            return DropTarget(Cell(-1, zone?.rank(point, item) ?: Int.MAX_VALUE, 0, open), open)
        }
        if (overRemoveArea(point)) return null
        val state = launcherState
        val space = state.workspace
        val dockCount = space.items.count { it.inDock && it.id != item.id }
        val hovered = geometry.target(point, page, dockCount, editing) ?: return null
        val calls = space.quickCallPage
        if (calls != null && (item.cell.screen == calls || hovered.screen == calls)) {
            if (item.cell.screen != calls || hovered.screen != calls || hovered.y == 0) return null
            return DropTarget(hovered, null)
        }
        val hit = if (hovered.container == HOTSEAT) {
            space.items.firstOrNull { it.inDock && it.id != item.id && bounds[it.id]?.contains(point) == true }
        } else space.items.firstOrNull { it.id != item.id && it.covers(hovered) }
        // Use the original grid slot for hit testing while other icons make room.
        if (hit != null) {
            val rect = if (hit.inDock) bounds[hit.id] else geometry.slotBounds(hit, editing)
            val inside = rect != null && rect.contains(point)
            if (item.isShortcut && inside && hit.isFolder) return DropTarget(Cell(-1, Int.MAX_VALUE, 0, hit.id), hit.id)
            if (item.isShortcut && hit.isShortcut && !(hit.inDock && item.inDock) && inside &&
                (point - rect.center).getDistance() < geometry.icon * .33f
            ) return DropTarget(hit.cell, hit.id)
            if (item.isWidget && hit.isWidget && rect != null && !item.isStack &&
                item.spanX == hit.spanX && item.spanY == hit.spanY && (item.spanX > 1 || item.spanY > 1) &&
                (!hit.isStack || space.children(hit.id).size < MAX_STACK_WIDGETS)
            ) {
                val bounds = Rect(point - Offset(rect.width, rect.height) / 2f, rect.size)
                val overlap = rect.intersect(bounds)
                if (!overlap.isEmpty && overlap.width * overlap.height >= rect.width * rect.height * .40f) {
                    return DropTarget(hit.cell, hit.id)
                }
            }
        }
        if (hovered.container == HOTSEAT || item.isShortcut) return DropTarget(hovered)
        return geometry.itemTarget(point, page, item, editing)?.let { DropTarget(it) }
    }

    fun preview(target: DropTarget) {
        val source = drag ?: return
        if (target.partner != null) {
            mergeTarget = target.partner
            displacement = emptyMap()
            return
        }
        val layout = launcherState.workspace
        val moved = target.place(layout, source, selected)
        val positions = moved.items.associate { it.id to it.cell }
        displacement = buildMap {
            for (item in layout.items) {
                if (!item.onDesktop || item.id == source.item.id) continue
                val next = positions[item.id] ?: continue
                if (next.container == DESKTOP && next.screen == item.cell.screen && next != item.cell) put(item.id, next)
            }
        }
        mergeTarget = null
    }

    fun enterFolder(id: Long) {
        val current = drag ?: return
        if (folderId != null || current.item.cell.container == id || dropTarget()?.cell?.container != id) return
        enteredFolderAt = current.pointer
        folderId = id
        haptic()
    }

    fun drop(page: Long = activePage) {
        val last = drag ?: return
        if (outsideFolder) folderId = null
        val batch = selected
        val target = dropTarget(page)
        val screen = thumbnailTarget
        drag = null
        if (desktop == null && screen != null && last.source == null) {
            val ids = if (last.item.id in batch) batch else setOf(last.item.id)
            home.scope.launch {
                val next = home.change { state ->
                    if (state.locked) state else state.copy(workspace = state.workspace.moveToScreen(ids, screen))
                }
                if (screen in next.workspace.screens) home.openPage.value = screen
            }
            selected = emptySet()
            return
        }
        if (target == null) {
            if (desktop == null && folderId == null && overRemoveArea(last.center) && !last.item.isFolder && last.source == null) {
                remove(if (last.item.id in batch) batch else setOf(last.item.id))
            }
            return
        }
        if (desktop != null) {
            if (target.cell.container == HOTSEAT) {
                if (!last.item.isFolder) home.layout { workspace ->
                    if (workspace.items.any { it.inDock && it.intent == last.item.intent && it.profile == last.item.profile }) workspace
                    else workspace.place(last.item, target.cell, false)
                }
            } else layout { target.place(it, last, batch) }
            return
        }
        val newPage = target.cell.screen.takeIf {
            target.cell.container == DESKTOP && it == launcherState.workspace.nextScreen
        }
        val shortcut = last.source?.shortcut
        if (shortcut != null) home.pinnedShortcuts.place(shortcut, target.cell, target.partner != null)
        else if (target.partner != null && last.item.isWidget) {
            home.edit { state ->
                if (state.locked) return@edit state
                val layout = target.place(state.workspace, last, batch)
                val member = layout.items.firstOrNull { it.id == last.item.id } ?: return@edit state
                state.copy(workspace = layout).selectStackWidget(member.cell.container, member.id)
            }
        } else home.layout { target.place(it, last, batch) }
        if (newPage != null) home.scope.launch {
            if (newPage in home.load().workspace.screens) home.openPage.value = newPage
        }
        selected = emptySet()
    }

    fun showSearch() {
        when {
            homeSearch != null -> panel = Panel.SEARCH
            appDock == null -> activity.search.open()
            else -> activity.search.openFromDock()
        }
    }

    fun searchMenu() {
        home.transitions.finishIconReturns()
        haptic()
        panel = Panel.SEARCH_MENU
    }

    fun swipe(up: Boolean) {
        if (editing || inModal || folderId != null) return
        if (desktop != null) {
            if (!up) desktop.homePressed()
            return
        }
        val state = launcherState
        if (state.simple) {
            if (!up) activity.showNotifications()
            return
        }
        if (up && (state.drawer || state.laptop)) {
            workOnly = false
            panel = Panel.DRAWER
            return
        }
        when (state.get(if (up) Preference.UP else Preference.DOWN)) {
            "global_search", "pull_down_global_search" -> showSearch()
            "notification_bar" -> activity.showNotifications()
            "content_center" -> if (!activity.open(android.content.Intent("com.miui.newhome.MAIN_FEED")
                    .setPackage("com.miui.newhome"))) home.toast(R.string.not_available)
        }
    }

    fun hit(point: Offset): Item? {
        val folder = folderId
        if (folder != null) {
            val zone = folderZone?.takeIf { it.folder == folder } ?: return null
            if (geometry.ios) return zone.memberAt(point)
            if (!zone.bounds.contains(zone.localPoint(point))) return null
        }
        return launcherState.workspace.items.lastOrNull { item ->
            val current = if (folder != null) item.cell.container == folder
                else (item.inDock && (!editing || geometry.ios)) || item.onDesktop && item.cell.screen == activePage
            current && (currentBounds(item.id)?.contains(point) == true ||
                labels[item.id]?.takeIf { it.isAttached }?.boundsInRoot()?.contains(point) == true ||
                item.isStack && item.onDesktop && !editing && geometry.cellBounds(item).contains(point))
        }
    }

    // During close the moving glass view can own the Android hit path.
    // Route a short tap through the same desktop slot that will receive it
    // once the layer is gone, including directly launchable preview icons.
    internal fun closingFolderTarget(folder: Item, point: Offset): Item {
        if (!folder.expandedFolder || editing) return folder
        return launcherState.workspace.items.firstOrNull {
            it.cell.container == folder.id &&
                coordinates[it.id]?.takeIf(LayoutCoordinates::isAttached)?.boundsInRoot()?.contains(point) == true
        } ?: folder
    }
}

@Composable
fun Modifier.itemBounds(state: Interactions, item: Item, label: Boolean = false): Modifier {
    // Labels accept the same gestures, but window transitions and menus always use the icon.
    val target = if (label) state.labels else state.coordinates
    val latest = remember(state, item.id, label) { arrayOfNulls<LayoutCoordinates>(1) }
    DisposableEffect(state, item.id, label) {
        onDispose {
            if (latest[0] != null && target[item.id] === latest[0]) {
                target.remove(item.id)
                if (!label) state.bounds.remove(item.id)
            }
        }
    }
    return onGloballyPositioned {
        latest[0] = it
        target[item.id] = it
        if (!label) state.bounds[item.id] = it.boundsInRoot()
    }
}

/** A second pointer scrolls the workspace while the original pointer keeps the grab offset. */
private class DragPager(
    private val state: Interactions,
    private val pager: PagerState,
    private val firstPage: Int,
    private val direction: Float,
    private val scope: CoroutineScope,
) {
    private var pointer: PointerId? = null
    private var start = Offset.Zero
    private var lastX = 0f
    private val velocity = VelocityTracker()
    private var scrolling = false
    private var animation: Job? = null
    private var destination: Int? = null
    private var origin = pager.currentPage
    private val position get() = pager.currentPage + pager.currentPageOffsetFraction
    private var edge = 0
    private var peeking: Job? = null
    private var peekOffset = 0f

    private fun changeEdge(next: Int) {
        if (next == edge) return
        edge = next
        peeking?.cancel()
        peeking = null
        if (peekOffset != 0f) {
            pager.dispatchRawDelta(-peekOffset)
            peekOffset = 0f
        }
        state.pagingDrag = pointer != null || animation?.isActive == true
        if (next == 0) return
        peeking = scope.launch {
            animation?.join()
            while (edge == next && state.drag != null && state.folderId == null) {
                val to = pager.currentPage + next
                if (to !in firstPage until pager.pageCount) break
                state.pagingDrag = true
                val startTime = withFrameNanos { it }
                do {
                    val progress = withFrameNanos { (it - startTime) / 1_000_000_000f }
                    val distance = next * iosDragPeek(progress) * state.geometry.unit
                    peekOffset += pager.dispatchRawDelta(distance - peekOffset)
                } while (progress < 1f)
                peekOffset = 0f
                state.home.haptics.play(HomeHaptics.Effect.SELECT)
                scrollTo(to)
                animation?.join()
            }
        }
    }

    fun update(others: List<PointerInputChange>, slop: Float) {
        for (change in others) change.consume()
        val drag = state.drag
        if (state.geometry.ios && drag != null) {
            val side = if (others.isEmpty() && pointer == null && state.folderId == null) {
                iosDragEdge(drag.pointer.x, state.geometry.size.width.toFloat(), state.geometry.unit)
            } else 0
            changeEdge(side * direction.toInt())
        }
        val active = pointer
        if (active == null) {
            val next = others.firstOrNull { it.pressed } ?: return
            pointer = next.id
            start = next.position
            lastX = start.x
            velocity.resetTracking()
            velocity.addPosition(next.uptimeMillis, start)
            origin = destination ?: pager.currentPage
            state.pagingDrag = true
            return
        }
        val change = others.firstOrNull { it.id == active }
        if (change == null) {
            settle()
            return
        }
        velocity.addPosition(change.uptimeMillis, change.position)
        val delta = change.position - start
        if (!scrolling) {
            if (abs(delta.x) <= slop || abs(delta.x) < abs(delta.y)) {
                if (!change.pressed) settle()
                return
            }
            scrolling = true
            animation?.cancel()
            destination = null
        }
        val width = pager.layoutInfo.pageSize.coerceAtLeast(1)
        val maxPage = pager.pageCount - 1
        val remaining = (lastX - change.position.x) * direction
        pager.dispatchRawDelta(remaining.coerceIn((firstPage - position) * width, (maxPage - position) * width))
        lastX = change.position.x
        if (!change.pressed) settle()
    }

    private fun settle() {
        pointer = null
        if (!scrolling) {
            state.pagingDrag = animation?.isActive == true
            return
        }
        scrolling = false
        val speed = -direction * velocity.calculateVelocity().x
        val to = dragPageTarget(origin, position, speed / state.geometry.density, firstPage, pager.pageCount - 1)
        scrollTo(to)
    }

    private fun scrollTo(to: Int) {
        destination = to
        animation = scope.launch {
            try {
                pager.animateScrollToPage(to, animationSpec = spring(.9f, 420f))
            } finally {
                if (destination == to && pointer == null) {
                    state.pagingDrag = false
                    destination = null
                }
            }
        }
    }

    fun finish() {
        changeEdge(0)
        if (pointer != null) settle()
    }

    fun dropPage(): Long {
        finish()
        val page = destination ?: if (state.geometry.ios) pager.currentPage else return state.activePage
        val space = state.launcherState.workspace
        return space.screens.getOrNull(page - firstPage) ?: space.nextScreen
    }
}

internal fun dragPageTarget(origin: Int, position: Float, speedDp: Float, first: Int, last: Int): Int {
    val nearest = position.roundToInt()
    val target = when {
        speedDp > 480f -> maxOf(origin + 1, nearest)
        speedDp < -480f -> minOf(origin - 1, nearest)
        else -> nearest
    }
    return target.coerceIn(first, last)
}

// Observe the initial pass so a press can turn into a drag without giving the
// pager, embedded widget, and shortcut menu conflicting ownership of the stream.
/** CellScaleGetxController uses a signed cubic resistance on the span ratio. */
internal fun dampedPinchScale(zoom: Float): Float {
    val distance = abs(zoom - 1f).coerceAtMost(1f)
    val resisted = distance * (1f - distance + distance * distance / 3f)
    return 1f + kotlin.math.sign(zoom - 1f) * .9f * resisted
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
fun Modifier.homeGestures(
    state: Interactions, pager: PagerState, firstPage: Int, direction: Float, scope: CoroutineScope,
): Modifier = pointerInput(state, pager, firstPage, direction) {
    val slop = viewConfiguration.touchSlop
    val assistantSlop = minOf(slop, 5.dp.roundToPx().toFloat())
    var lastTap = 0L
    var lastPoint = Offset.Zero
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val start = down.position
        if (state.drawerEditing || state.homeSearch != null && state.panel == Panel.SEARCH) {
            return@awaitEachGesture
        }
        val inDrawer = state.showingDrawer || state.panel == Panel.SEARCH
        val library = state.inAppLibrary
        if (inDrawer && state.launcherState.laptop) return@awaitEachGesture
        if (inDrawer && state.drawerIndex.contains(start)) return@awaitEachGesture
        val source = if (inDrawer || library || state.menu != null) state.externalIcons.lastOrNull {
            (it.hitArea ?: it.bounds).contains(start) && (state.menu == null || it.shortcut != null)
        } else null
        if (library && source == null) return@awaitEachGesture
        val shortcut = source?.shortcut != null
        if (state.folderZone?.finishRename != null || state.menu != null && !shortcut) return@awaitEachGesture
        // A Dock presentation owns the pointer, but its app icons still use the workspace
        // long-press and external drag path, just like the last library page.
        val libraryIcon = library && state.libraryOverlay && source != null
        if (state.inModal && !inDrawer && !shortcut && !libraryIcon ||
            state.activePage < 0 || state.drawerMenu != null) return@awaitEachGesture
        val corner = if (inDrawer || library || shortcut) null else state.cornerAt(start)
        if (corner != null) {
            resizeItem(state, corner, down, direction)
            return@awaitEachGesture
        }
        val item = if (inDrawer || library || shortcut) null else state.hit(start)
        val closingFolder = item?.takeIf {
            it.isFolder && state.folderId == null && state.folderZone != null && !pager.isScrollInProgress
        }
        if (state.launcherState.simple && item?.isClock() == true) return@awaitEachGesture
        val metrics = state.geometry
        val searchBar = !inDrawer && !state.canGoBack && metrics.fullSearch && metrics.searchBounds.contains(start) &&
            (metrics.search == "1" || state.home.quickSearchWidgets.binding.value?.info?.provider?.packageName ==
                com.miui.home.widget.GOOGLE_SEARCH)
        val assistant = state.activity.assistant
        val atAssistantEdge = if (metrics.ios) firstPage == 1 && pager.currentPage == firstPage
            else firstPage == 0 && !pager.canScrollBackward
        val canOpenAssistant = atAssistantEdge && state.activity.primary && assistant.ready &&
            state.launcherState.enabled(Preference.ASSISTANT) && !state.canGoBack && !state.showingDrawer &&
            !state.home.overview.value && !pager.isScrollInProgress &&
            start.y < metrics.size.height - metrics.navigation
        var assistantDrag = false
        if (state.editing && !metrics.ios && (start.y > metrics.size.height * .84f || start.y < metrics.status + 68.dp.toPx())) {
            return@awaitEachGesture
        }
        if (metrics.ios && state.editing && start.y < (metrics.iosMetrics?.firstIconTop ?: metrics.top) - 12f * metrics.unit) {
            return@awaitEachGesture
        }
        var zoom = 1f
        var horizontal = false
        var vertical = false
        var moved = false
        var multi = false
        var released = false
        var point = start
        val configured = viewConfiguration.longPressTimeoutMillis
        val timeout = when {
            shortcut || searchBar -> configured
            metrics.ios && state.editing && item != null -> 100L
            metrics.ios -> 500L
            item == null && source == null -> maxOf(600L, configured)
            else -> maxOf(300L, configured)
        }
        val deadline = down.uptimeMillis + timeout
        state.pressedId = item?.id
        val finished = try {
            withTimeoutOrNull((deadline - SystemClock.uptimeMillis()).coerceAtLeast(1L)) {
                while (!released && !moved) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    point = change.position
                    released = !change.pressed
                    if (event.changes.count { it.pressed } > 1) {
                        multi = true
                        zoom *= event.calculateZoom()
                        event.changes.forEach { it.consume() }
                        moved = true
                    } else {
                        val delta = point - start
                        if (canOpenAssistant && !multi && !released && delta.x * direction > assistantSlop &&
                            abs(delta.x) > abs(delta.y)) {
                            assistantDrag = assistant.startScroll()
                            if (assistantDrag) change.consume()
                        }
                        if (assistantDrag || delta.getDistance() > slop) {
                            moved = true
                            vertical = abs(delta.y) > abs(delta.x) && state.folderId == null
                            horizontal = !vertical
                        }
                    }
                }
                true
            }
        } finally {
            state.pressedId = null
        }
        if (assistantDrag) {
            val initial = if (!metrics.ios && assistant.overlap) .5f else 0f
            try {
                while (!released) {
                    val distance = (point.x - start.x) * direction - assistantSlop
                    assistant.scroll(initial + distance / metrics.size.width)
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    event.changes.forEach { it.consume() }
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    point = change.position
                    released = !change.pressed
                }
            } finally {
                // Release at pointer-up, before a pager fling can erase the pane's velocity.
                assistant.endScroll()
            }
            return@awaitEachGesture
        }
        if (multi) {
            if (metrics.ios || inDrawer || shortcut || state.folderId != null || state.desktop != null || state.launcherState.simple ||
                state.activity.isInMultiWindowMode || state.home.overview.value || assistant.active) return@awaitEachGesture
            val editing = state.editing
            var maximum = 1f
            var inward = false
            var readyToEdit = false
            state.home.transitions.finishIconReturns()
            try {
                while (currentEvent.changes.count { it.pressed } > 1) {
                    if (currentEvent.changes.count { it.pressed } != 2) return@awaitEachGesture
                    maximum = maxOf(maximum, zoom)
                    val ratio = if (!editing && maximum - zoom > .01f) zoom / maximum else zoom
                    val scale = dampedPinchScale(ratio)
                    if (scale < 1f) inward = true
                    if (scale > 1.1f) {
                        if (editing) state.homePressed()
                        else if (!inward) state.activity.showHiddenApps()
                        return@awaitEachGesture
                    }
                    val next = !editing && scale <= metrics.editScale
                    if (next && !readyToEdit && !state.launcherState.locked) {
                        state.home.haptics.play(HomeHaptics.Effect.EDIT)
                    }
                    readyToEdit = next
                    // The threshold uses the full damped span. Only the rendered
                    // grid halves the displacement, in updateEditScale.
                    if (!editing) state.editZoom.follow(scale.coerceAtMost(1f), metrics)
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (event.motionEvent?.actionMasked == MotionEvent.ACTION_CANCEL) return@awaitEachGesture
                    zoom *= event.calculateZoom()
                    event.changes.forEach { it.consume() }
                }
                if (readyToEdit) state.edit()
            } finally {
                state.editZoom.release()
            }
            return@awaitEachGesture
        }
        if (!moved && released && !inDrawer && !library && !shortcut &&
            currentEvent.motionEvent?.actionMasked == MotionEvent.ACTION_UP) {
            val last = currentEvent.changes.firstOrNull { it.id == down.id }
            // FolderCling.handleTapBlank ignores the unused padding of a
            // populated cell. Empty slots still dismiss the folder.
            val zone = state.folderZone
            if (item == null && zone != null && state.folderId == zone.folder && zone.populated(point)) {
                last?.consume()
                return@awaitEachGesture
            }
            if (last != null && last.uptimeMillis >= deadline) {
                last.consume()
                if (searchBar) state.searchMenu() else state.longPress(item)
                return@awaitEachGesture
            }
            if (last != null && closingFolder != null && state.folderId == null && !pager.isScrollInProgress &&
                state.hit(point)?.id == closingFolder.id) {
                last.consume()
                state.open(state.closingFolderTarget(closingFolder, point))
                return@awaitEachGesture
            }
        }
        // A pan that crosses touch slop before the editing lift delay belongs to the pager.
        if (finished == null && !released) {
            if (searchBar) {
                state.searchMenu()
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    event.changes.forEach { it.consume() }
                } while (event.changes.any { it.pressed })
                return@awaitEachGesture
            }
            if (shortcut) state.haptic()
            else if (inDrawer || library) {
                if (source == null) return@awaitEachGesture
                state.showDrawerMenu(source)
                state.haptic()
            } else state.longPress(item)
            state.holdingMenu = state.menu != null
            val pageDrag = DragPager(state, pager, firstPage, direction, scope)
            val originalPage = state.activePage
            var displaced = false
            if (item != null && (state.editing || state.launcherState.simple)) state.beginDrag(item, start, point)
            try {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (event.motionEvent?.actionMasked == MotionEvent.ACTION_CANCEL) break
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    point = change.position
                    change.consume()
                    val others = event.changes.filterNot { it.id == down.id }
                    displaced = displaced || (point - start).getDistance() > slop * 1.4f
                    if (state.drag == null && (displaced || others.any { it.pressed })) {
                        if (source != null) {
                            state.beginExternalDrag(source, start, point)
                            if (library && state.drag != null) {
                                val last = state.launcherState.workspace.screens.lastIndex
                                pager.requestScrollToPage(last + firstPage)
                            }
                        }
                        else if (item != null) state.beginDrag(item, start, point)
                    }
                    state.dragTo(point)
                    if (state.drag != null && state.folderId == null) pageDrag.update(others, slop)
                    if (!change.pressed) {
                        // A cancelled Compose stream can end in a synthetic, unpressed change.
                        val action = event.motionEvent?.actionMasked
                        if (action != MotionEvent.ACTION_UP && action != MotionEvent.ACTION_POINTER_UP) break
                        released = true
                        val page = pageDrag.dropPage()
                        if (displaced || page != originalPage) state.drop(page)
                        break
                    }
                }
            } finally {
                pageDrag.finish()
                if (!released && state.menu == item) state.menu = null
                state.holdingMenu = false
                state.drag = null
                state.pagingDrag = false
                state.displacement = emptyMap()
                state.mergeTarget = null
            }
        } else if (library) {
            return@awaitEachGesture
        } else if (inDrawer || shortcut) {
            if (state.panel == Panel.SEARCH || !vertical || state.drawerScrolled() ||
                point.y <= start.y && state.drawerProgress >= 1f) return@awaitEachGesture
            val swipe = DrawerSwipe(start.y, down.uptimeMillis, state.drawerProgress, metrics)
            currentEvent.changes.firstOrNull { it.id == down.id }?.let { swipe.update(state, it) }
            try {
                while (!released) {
                    val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                    point = change.position
                    released = !change.pressed
                    change.consume()
                    swipe.update(state, change)
                }
            } finally {
                swipe.settle(state, released)
            }
        } else if (moved && !state.editing && state.folderId == null && !item.isHostedWidget()) {
            val search = state.homeSearch
            if (search != null && vertical && start.y >= metrics.status) {
                if (point.y > start.y && start.y < metrics.size.height - metrics.navigation && !state.home.overview.value) {
                    trackIosSearch(down, search, metrics.unit) { state.showSearch() }
                }
                return@awaitEachGesture
            }
            if (vertical || horizontal && start.x < 48.dp.toPx()) {
                val canPullShade = vertical && state.activity.display?.displayId == android.view.Display.DEFAULT_DISPLAY &&
                    (state.launcherState.simple || state.launcherState.get(Preference.DOWN) == "notification_bar") &&
                    start.y < metrics.size.height - metrics.navigation
                val canOpenDrawer = vertical && state.desktop == null &&
                    (state.launcherState.drawer || state.launcherState.laptop) && point.y < start.y
                val swipe = if (canOpenDrawer) DrawerSwipe(start.y, down.uptimeMillis, state.drawerProgress, metrics) else null
                if (swipe != null) {
                    currentEvent.changes.firstOrNull { it.id == down.id }?.let { swipe.update(state, it) }
                }
                var forwarded = false
                try {
                    while (!released) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.motionEvent?.actionMasked == MotionEvent.ACTION_CANCEL) return@awaitEachGesture
                        val change = event.changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
                        point = change.position
                        released = !change.pressed
                        if (!vertical) continue
                        change.consume()
                        if (swipe != null) {
                            swipe.update(state, change)
                            continue
                        }
                        if (!forwarded && canPullShade && !released && event.changes.size == 1 &&
                            point.y - start.y > maxOf(slop * 2f, abs(point.x - start.x))) {
                            forwarded = state.activity.beginShadePull()
                        }
                    }
                } finally {
                    swipe?.settle(state, released)
                }
                val delta = point - start
                if (!canOpenDrawer && !forwarded && vertical && abs(delta.y) > 48.dp.toPx()) state.swipe(delta.y < 0)
            }
        } else if (!moved && released && item == null && state.folderId == null && !state.editing) {
            if (down.uptimeMillis - lastTap < viewConfiguration.doubleTapTimeoutMillis &&
                (start - lastPoint).getDistance() < 36.dp.toPx() && !metrics.ios && state.launcherState.enabled(Preference.DOUBLE_TAP)
            ) {
                state.activity.lockScreen()
                lastTap = 0L
            } else {
                lastTap = down.uptimeMillis
                lastPoint = start
            }
        }
    }
}

private class DrawerSwipe(
    private val startY: Float, time: Long, private val initial: Float, metrics: Geometry,
) {
    private val distance = metrics.size.height.coerceAtLeast(1).toFloat()
    private val slop = 5f * metrics.unit
    private val minimumFling = 300f * metrics.unit / distance
    private val tracker = VelocityTracker().apply { addPosition(time, Offset(0f, startY)) }
    private var releasedAt: Long? = null
    private var lastY = startY
    private var speed = 0f

    private fun sample(time: Long, position: Offset) {
        if (lastY == position.y) return
        lastY = position.y
        tracker.addPosition(time, position)
    }

    @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
    fun update(ui: Interactions, change: PointerInputChange) {
        if (change.pressed) {
            for (point in change.historical) sample(point.uptimeMillis, point.position)
            sample(change.uptimeMillis, change.position)
            val delta = startY - change.position.y
            val offset = delta - delta.coerceIn(-slop, slop)
            ui.trackDrawer(initial + offset / distance)
        } else {
            releasedAt = change.uptimeMillis * 1_000_000L
            speed = (-tracker.calculateVelocity().y / distance).coerceIn(-5f, 5f)
        }
    }

    fun settle(ui: Interactions, released: Boolean) {
        val open = when {
            !released -> initial > .5f
            abs(speed) > minimumFling -> speed > 0f
            else -> ui.drawerProgress >= .5f
        }

        ui.settleDrawer(open, if (released) speed else 0f, releasedAt)
    }
}


private fun Item?.isHostedWidget() = this?.type == ItemType.WIDGET || this?.type == ItemType.SERVICE_DELIVERY ||
    this?.isStack == true
