package com.miui.home.theme.ios

import android.annotation.SuppressLint
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kyant.capsule.ContinuousRoundedRectangle
import com.miui.home.R
import com.miui.home.launcher.badgeKey
import com.miui.home.model.AppEntry
import com.miui.home.model.Catalog
import com.miui.home.model.HomeState
import com.miui.home.model.Preference
import com.miui.home.ui.AppIcon
import com.miui.home.ui.DragSource
import com.miui.home.ui.Geometry
import com.miui.home.ui.IconLabel
import com.miui.home.ui.Interactions
import com.miui.home.ui.at
import com.miui.home.ui.drawerCategories
import com.miui.home.ui.pressScale
import io.github.neoruaa.glasmio.core.LocalGlassAppearance
import io.github.neoruaa.glasmio.glass.LocalBlurBackdrop
import io.github.neoruaa.glasmio.glass.LocalGlassBackdrop
import io.github.neoruaa.glasmio.glass.createProgressiveBackdropBlurRenderEffect
import io.github.neoruaa.glasmio.glass.render.backdrops.conditionalLayerBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberCombinedBackdrop
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop
import io.github.neoruaa.glasmio.glass.trackBackdropPosition
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.ui.GlasmioSectionIndex
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private data class AppLibraryPod(
    val id: String,
    val title: String,
    val apps: List<AppEntry>,
)

private class LibraryContent(val apps: List<AppEntry>, val pods: List<AppLibraryPod>)

private val LocalDockLibrary = compositionLocalOf<LibraryContent?> { null }
internal val LocalDockLibraryMotion = compositionLocalOf<IosLibraryMotion?> { null }

/** Both presentations and the Dock use the same first category, even on the opening frame. */
@Composable
private fun rememberLibraryContent(ui: Interactions, state: HomeState, catalog: Catalog): LibraryContent {
    val visibleApps = rememberIosApps(ui, state, catalog)
    val drawerGroups = drawerCategories(catalog)
    val suggestionsTitle = stringResource(R.string.ios_app_library_suggestions)
    val recentTitle = stringResource(R.string.ios_app_library_recently_added)
    val otherTitle = stringResource(R.string.ios_app_library_other)

    val recentlyAdded = remember(visibleApps) {
        visibleApps.sortedByDescending { it.firstInstallTime }.take(8)
    }
    val pods = remember(visibleApps, drawerGroups, suggestionsTitle, recentTitle, otherTitle) {
        val suggestions = visibleApps.take(4)
        val byKey = visibleApps.associateBy { it.categoryKey }
        val assigned = HashSet<String>(visibleApps.size)
        val categoryPods = drawerGroups.mapNotNull { group ->
            val members = group.members.mapNotNull { key ->
                byKey[key]?.also { assigned += key }
            }.sortedBy { it.title.lowercase() }
            if (members.isEmpty()) null else AppLibraryPod("cat_${group.id}", group.title, members)
        }
        val uncategorized = visibleApps.filterNot { it.categoryKey in assigned }
            .sortedBy { it.title.lowercase() }
        buildList {
            if (suggestions.isNotEmpty()) add(AppLibraryPod("suggestions", suggestionsTitle, suggestions))
            if (recentlyAdded.isNotEmpty()) add(AppLibraryPod("recent", recentTitle, recentlyAdded))
            addAll(categoryPods)
            if (uncategorized.isNotEmpty()) add(AppLibraryPod("other", otherTitle, uncategorized))
        }
    }
    return remember(visibleApps, pods) { LibraryContent(visibleApps, pods) }
}

@Composable
internal fun WithDockLibrary(
    ui: Interactions,
    state: HomeState,
    catalog: Catalog,
    enabled: Boolean,
    content: @Composable () -> Unit,
) {
    if (!enabled) {
        content()
        return
    }
    CompositionLocalProvider(
        LocalDockLibrary provides rememberLibraryContent(ui, state, catalog),
        LocalDockLibraryMotion provides remember(ui) { IosLibraryMotion() },
        content = content,
    )
}

/** SBHLibraryCategoryStackView.frameForStackedViewAtIndex, in logical leading coordinates. */
internal fun iosLibraryStackFrame(front: Rect, index: Int): Rect {
    val inset = front.height * .0625f * index.coerceIn(0, 2)
    return Rect(front.left - inset, front.top + inset, front.right - 3f * inset, front.bottom - inset)
}

@Composable
private fun LibraryIconFaces(apps: List<AppEntry>, side: Dp) {
    // _innerIconEdgeSpacingFraction = 2/15, _innerIconInterSpacingFraction = 1/15.
    val inset = side * (2f / 15f)
    val small = side / 3f
    val step = side - inset * 2 - small
    Box(Modifier.size(side).clearAndSetSemantics {}) {
        apps.take(4).forEachIndexed { index, entry ->
            AppIcon(entry, small, Modifier.offset(inset + step * (index % 2), inset + step * (index / 2)))
        }
    }
}

/** The floating Dock's accessory is separate from the pinned and recent lists. */
@Composable
internal fun IosLibraryDockIcon(ui: Interactions, state: HomeState, catalog: Catalog, metrics: Geometry, count: Int) {
    val dock = metrics.iosMetrics?.floatingDock?.forCount(count) ?: return
    if (LocalDockLibraryMotion.current?.visible == true) return
    val content = LocalDockLibrary.current ?: rememberLibraryContent(ui, state, catalog)
    val label = stringResource(R.string.ios_app_library)
    val apps = content.pods.firstOrNull()?.apps.orEmpty()
    val layers = content.pods.size.coerceIn(1, 3)
    Box(Modifier.at(dock.lastIcon, metrics).semantics { contentDescription = label }
        .clickable(enabled = !ui.editing, interactionSource = null, indication = null) {
            val window = ui.appDock
            if (window != null) window.openLibrary() else {
                ui.home.overviewMotion.close()
                ui.homePressed()
                ui.libraryOverlay = true
            }
        }) {
        val front = Rect(0f, 0f, dock.icon, dock.icon)
        for (index in layers - 1 downTo 0) {
            val frame = iosLibraryStackFrame(front, index)
            val side = (frame.width / metrics.density).dp
            IosDesktopGlass(
                modifier = Modifier.at(frame, metrics),
                shape = ContinuousRoundedRectangle(side * IOS_ICON_CORNER_RATIO),
                kind = IosGlass.Library,
            ) {
                if (index == 0) LibraryIconFaces(apps, side)
            }
        }
    }
}

/** Mutable in-place geometry holder updated during layout without Compose state churn or map copies. */
private class PodGeometryHolder {
    var layoutOrigin: Offset = Offset.Zero
    var podRect: Rect = Rect.Zero
    var cluster: Rect? = null
    val slotRects: Array<Rect?> = arrayOfNulls(7)

    fun snapshot(): PodSnapshotGeometry? {
        if (podRect.isEmpty) return null
        val map = HashMap<Int, Rect>(7)
        for (i in slotRects.indices) slotRects[i]?.let { map[i] = it }
        return PodSnapshotGeometry(podRect, map, cluster)
    }
}

private data class PodSnapshotGeometry(
    val podRect: Rect,
    val slotRects: Map<Int, Rect>,
    val cluster: Rect?,
)

/** SBHLibraryPodOpenSettings and CloseSettings use separate clocks for geometry and opacity. */
private class PodMotion {
    val zoom = Animatable(0f)
    val outerFade = Animatable(0f)
    val title = Animatable(0f)
    val crossfade = Animatable(0f)

    suspend fun play(opening: Boolean) = coroutineScope {
        val target = if (opening) 1f else 0f
        launch {
            if (!opening) delay(25L)
            zoom.animateTo(target, spring(1f, 157.91f, .0002f))
        }
        launch { crossfade.animateTo(target, tween(200, easing = libraryEaseIn)) }
        launch { outerFade.animateTo(target, tween(200, if (opening) 0 else 100, libraryEaseIn)) }
        launch {
            title.animateTo(target, if (opening) tween(300, 100, libraryEaseIn) else tween(200, easing = libraryEaseOut))
        }
    }
}

internal fun iosPodIconDelay(opening: Boolean, normalizedDistance: Float): Long {
    val edge = normalizedDistance.coerceIn(0f, 1f)
    return (50f * if (opening) 1f - edge else edge).roundToInt().toLong()
}

/**
 * Rightmost Home Screen page replicating iOS 27.2 App Library (`SBHLibraryViewController`,
 * `SBHLibraryPodIconZoomAnimator`, `SBHLibraryPodFolderView`, `SBHLibraryPodZoomSettings`):
 *
 * - Full-bleed edge-to-edge scrolling underneath the top progressive-blur Search Bar & nav bar
 * - The pod and library search share the homescreenAppLibraryPod glass subvariant.
 * - Expanded category view (`SBHLibraryPodFolderView`): NO glass container box behind apps — clean
 *   floating bold title & 4-column grid over blurred wallpaper, while background pods & search bar
 *   scale `1.0 -> 0.80` and fade out (`_updateLibraryScaleForZoomFraction:`) and each pod icon flies
 *   with uniform scale directly from its closed pod slot into its 4-column slot (`ζ = 1.0, k = 246.74`).
 */
@SuppressLint("RestrictedApi")
@Composable
internal fun IosAppLibraryPage(
    ui: Interactions,
    state: HomeState,
    catalog: Catalog,
    metrics: Geometry,
    modifier: Modifier = Modifier,
    presentation: IosLibraryMotion? = null,
) {
    val badges by ui.home.badges.collectAsStateWithLifecycle()
    val showBadges = state.enabled(Preference.IOS_LIBRARY_BADGES)
    val content = LocalDockLibrary.current ?: rememberLibraryContent(ui, state, catalog)
    val visibleApps = content.apps
    val pods = content.pods
    val activeLibrary = if (presentation == null) {
        !ui.libraryOverlay && LocalDockLibraryMotion.current?.visible != true
    } else ui.libraryOverlay && presentation.visible

    var expandedPod by remember { mutableStateOf<AppLibraryPod?>(null) }
    var presentedPod by remember { mutableStateOf<AppLibraryPod?>(null) }
    var presentedGeometry by remember { mutableStateOf<PodSnapshotGeometry?>(null) }
    val motion = remember { PodMotion() }
    val podGeometries = remember { HashMap<String, PodGeometryHolder>() }
    LaunchedEffect(pods) {
        val validIds = pods.mapTo(HashSet(pods.size)) { it.id }
        podGeometries.keys.retainAll(validIds)
    }
    LaunchedEffect(expandedPod?.id) {
        val target = expandedPod
        if (target != null) {
            presentedGeometry = podGeometries[target.id]?.snapshot()
            presentedPod = target
            motion.play(opening = true)
        } else if (presentedPod != null) {
            motion.play(opening = false)
            presentedPod = null
            presentedGeometry = null
        }
    }

    var searching by remember { mutableStateOf(false) }
    val searchField = rememberTextFieldState()
    val focusManager = LocalFocusManager.current
    val gridState = rememberLazyGridState()
    val listState = rememberLazyListState()
    // SBHHomeScreenSettings overrides the phone library spring to damping 1, response 0.4698 s.
    val searchProgress = animateFloatAsState(
        if (searching) 1f else 0f, spring(1f, 39.47842f / (.4698f * .4698f), .0005f), label = "Library search",
    )
    val showingResults by remember { derivedStateOf { searching || searchProgress.value > 0f } }
    val resultsInteractive by remember { derivedStateOf { searching && searchProgress.value > .3f } }
    LaunchedEffect(searching) {
        if (searching && gridState.canScrollBackward) gridState.animateScrollToItem(0)
    }
    LaunchedEffect(showingResults) {
        if (!showingResults) searchField.clearText()
    }
    fun dismissSearch() {
        focusManager.clearFocus()
        searching = false
    }

    LaunchedEffect(ui.inAppLibrary) {
        if (!ui.inAppLibrary) {
            ui.libraryLaunch = null
            expandedPod = null
            if (searching) dismissSearch()
        }
    }
    fun dismissLibraryContent() {
        when {
            ui.menu != null -> ui.menu = null
            expandedPod != null -> expandedPod = null
            searching -> dismissSearch()
            else -> ui.libraryOverlay = false
        }
    }
    if (ui.appDock == null) {
        BackHandler(enabled = activeLibrary && ui.menu == null && (expandedPod != null || searching)) {
            dismissLibraryContent()
        }
    } else {
        // The launcher activity is stopped while the modal window owns keyboard focus.
        val view = LocalView.current
        val onBack by rememberUpdatedState { dismissLibraryContent() }
        DisposableEffect(view) {
            val dispatcher = view.findOnBackInvokedDispatcher()
            val callback = OnBackInvokedCallback { onBack() }
            dispatcher?.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback)
            onDispose {
                dispatcher?.unregisterOnBackInvokedCallback(callback)
                ui.menu = null
                ui.menuAnchor = null
            }
        }
    }

    val page = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val onLaunchEntry: (AppEntry, LibraryIcon) -> Unit = remember(ui) {
        { entry, icon ->
            if (ui.appDock == null) {
                icon.page = page[0]
                ui.libraryLaunch = icon
            }
            ui.activity.launch(entry.item(), icon.returnBounds() ?: icon.bounds)
            ui.appDock?.close()
        }
    }
    val onExpandPod = remember { { pod: AppLibraryPod -> expandedPod = pod } }
    val badgeFor = remember(showBadges, badges) {
        { entry: AppEntry ->
            if (showBadges) badges[badgeKey(entry.packageName, entry.key.profile)] ?: 0 else 0
        }
    }

    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val desktop = metrics.iosMetrics ?: return
    val pad = metrics.tablet
    val largePad = pad && metrics.grid.dockCapacity == 26
    val mini = pad && metrics.grid.dockCapacity == 16
    val landscape = metrics.size.width > metrics.size.height
    val searchTop = when {
        !pad -> (desktop.firstIconTop / metrics.density).dp
        landscape && largePad -> 56.dp
        landscape && mini -> 26.dp
        landscape -> 36.dp
        largePad -> 84.dp
        else -> 66.dp
    }.coerceAtLeast(statusBarTop)
    val side = ((desktop.firstIconLeft - desktop.widgetOvershoot * .5f) / metrics.density).dp.coerceAtLeast(8.dp)
    val searchGap = when {
        !pad -> 32.dp
        largePad -> 80.dp
        landscape && mini -> 40.dp
        landscape -> 60.dp
        mini -> 72.dp
        else -> 80.dp
    }
    val topBarContentHeight = searchTop + 72.dp

    val parentBackdrop = LocalGlassBackdrop.current
    val bodyBackdrop = rememberLayerBackdrop()
    val combinedTopBackdrop = rememberCombinedBackdrop(parentBackdrop, bodyBackdrop)
    val usesBackdrop = LocalGlassAppearance.current.usesBackdrop

    val scrollContentBlurActive by remember(gridState, listState) {
        derivedStateOf {
            gridState.canScrollBackward || showingResults && listState.canScrollBackward
        }
    }

    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val overlay = if (presentation == null) Modifier else {
        DisposableEffect(presentation) {
            onDispose { presentation.reset() }
        }
        val opening = ui.libraryOverlay
        LaunchedEffect(presentation, opening) {
            if (!opening && searching) dismissSearch()
            val layout = snapshotFlow { gridState.layoutInfo }.first { it.viewportSize.height > 0 }
            val displayed = layout.visibleItemsInfo
            presentation.play(opening, displayed.firstOrNull()?.index ?: 0, displayed.size, state.durationScale.coerceAtLeast(.01f))
        }
        Modifier.clickable(interactionSource = null, indication = null) {
            dismissLibraryContent()
        }.draggable(
            state = rememberDraggableState { presentation.drag(it, metrics.unit) },
            orientation = Orientation.Horizontal,
            reverseDirection = rtl,
            enabled = ui.menu == null && presentedPod == null && opening,
            onDragStarted = {
                if (searching) dismissSearch()
                presentation.beginDrag(metrics.unit)
            },
            onDragStopped = { speed ->
                presentation.release(speed, metrics.size.width.toFloat(), metrics.unit) {
                    ui.libraryOverlay = false
                }
            },
        )
    }
    val floatingMenu = if (ui.appDock != null) ui.menuAnchor else null
    val menuScene = if (floatingMenu != null) rememberIosScene() else null
    Box(modifier = modifier.fillMaxSize().then(overlay).then(menuScene?.capture ?: Modifier)
        .onPlaced { page[0] = it }) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    if (presentedPod != null) {
                        val z = motion.zoom.value
                        val s = 1f - 0.20f * z
                        scaleX = s
                        scaleY = s
                        alpha = 1f - motion.outerFade.value
                    }
                }
                .conditionalLayerBackdrop(
                    backdrop = bodyBackdrop,
                    captureEnabled = usesBackdrop && scrollContentBlurActive,
                    maxCaptureHeight = topBarContentHeight + 36.dp,
                    reuseContent = true,
                )
                .trackBackdropPosition(bodyBackdrop)
                .then(if (scrollContentBlurActive && usesBackdrop) Modifier.libraryHeaderBlur(topBarContentHeight, showingResults) else Modifier),
        ) {
            // SBHLibrarySearchController keeps the pod scroll view behind the results.
            val filter = if (showingResults) Modifier.librarySearchBackdrop(searchProgress) else Modifier
            BoxWithConstraints(Modifier.fillMaxSize().then(filter)) {
                val columns = if (pad) 4 else 2
                val idealGap = when {
                    !pad -> 8.dp
                    largePad -> if (landscape) 42.dp else 36.dp
                    landscape -> 36.dp
                    mini -> 20.dp
                    else -> 26.dp
                }
                val edge = if (pad) 16.dp else side
                // _SBHEquivalentPhoneScreenTypeForScreenType uses a 375 or 428 pt canvas for pods.
                val idealSide = if (pad) remember(largePad) {
                    val canvas = if (largePad) IntSize(428, 926) else IntSize(375, 812)
                    IosDesktopMetrics.compute(canvas, 1f, 44, 0, 4, 6).smallWidgetWidth.dp
                } else (desktop.smallWidgetWidth / metrics.density).dp
                val podSize = minOf(idealSide, (maxWidth - edge * 2 - idealGap * (columns - 1)) / columns)
                    .coerceAtLeast(1.dp)
                val columnGap = if (pad) idealGap else (maxWidth - edge * 2 - podSize * 2).coerceAtLeast(0.dp)
                val horizontalPadding = ((maxWidth - podSize * columns - columnGap * (columns - 1)) / 2).coerceAtLeast(0.dp)
                LazyVerticalGrid(
                    columns = GridCells.Fixed(columns),
                    state = gridState,
                    userScrollEnabled = !showingResults && presentation?.wave == null,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = horizontalPadding,
                        end = horizontalPadding,
                        top = searchTop + 48.dp + searchGap,
                        bottom = navBarBottom + 32.dp,
                    ),
                    horizontalArrangement = Arrangement.spacedBy(columnGap),
                    verticalArrangement = Arrangement.spacedBy(if (!pad) 10.dp else if (largePad) 36.dp else 26.dp),
                ) {
                    itemsIndexed(pods, key = { _, pod -> pod.id }) { index, pod ->
                        val isSelected = presentedPod?.id == pod.id
                        val holder = remember(pod.id) {
                            podGeometries.getOrPut(pod.id) { PodGeometryHolder() }
                        }
                        LibraryPodTransition(presentation, index, holder, metrics, podSize, pods.firstOrNull()?.apps.orEmpty()) { flight ->
                            IosCategoryPodCard(
                                ui = ui,
                                interactive = activeLibrary && presentedPod == null && !showingResults,
                                pod = pod,
                                podSize = podSize,
                                badgeFor = badgeFor,
                                selected = isSelected,
                                geometryHolder = holder,
                                onLaunch = onLaunchEntry,
                                onExpand = onExpandPod,
                                flight = flight,
                            )
                        }
                    }
                }
            }
            if (showingResults) {
                Spacer(Modifier.fillMaxSize().drawBehind {
                    drawRect(Color.Black, alpha = .25f * searchProgress.value)
                })
                IosAppLibraryAlphabeticalList(
                    ui = ui.takeIf { activeLibrary && resultsInteractive },
                    apps = visibleApps,
                    query = searchField.text.toString().trim(),
                    listState = listState,
                    topPadding = topBarContentHeight,
                    bottomPadding = navBarBottom + 24.dp,
                    badgeFor = badgeFor,
                    onLaunch = onLaunchEntry,
                    modifier = Modifier.align(Alignment.TopCenter)
                        .then(if (pad) Modifier.width(556.dp) else Modifier)
                        .fillMaxSize().graphicsLayer {
                        alpha = ((searchProgress.value - .3f) / .7f).coerceIn(0f, 1f)
                    },
                )
            }
        }

        // Floating top Search Bar (`_updateSearchBarForZoomFraction:`): samples static wallpaper
        // pyramid directly at rest (`SharedStaticMipPyramid`), and combined top strip when scrolled.
        val searchBackdrop = if (usesBackdrop && scrollContentBlurActive) combinedTopBackdrop else parentBackdrop
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .graphicsLayer {
                    if (presentation != null) {
                        alpha = presentation.search
                        scaleX = .945f + .055f * alpha
                        scaleY = scaleX
                        translationX = if (rtl) -presentation.pan else presentation.pan
                    }
                    if (presentedPod != null) {
                        val z = motion.zoom.value
                        val s = 1f - 0.20f * z
                        scaleX = s
                        scaleY = s
                        translationY = s * (1f - s) * (metrics.size.height - size.height) * .5f
                        alpha = 1f - motion.outerFade.value
                    }
                },
            contentAlignment = Alignment.TopCenter,
        ) {
            CompositionLocalProvider(
                LocalGlassBackdrop provides searchBackdrop,
                LocalBlurBackdrop provides if (usesBackdrop && scrollContentBlurActive) combinedTopBackdrop else LocalBlurBackdrop.current,
            ) {
                IosAppLibrarySearchBar(
                    searching = searching,
                    transition = searchProgress,
                    field = searchField,
                    onActivate = { searching = true },
                    onCancel = ::dismissSearch,
                    modifier = if (pad) {
                        Modifier.padding(top = searchTop, bottom = 24.dp).layout { measurable, constraints ->
                            val width = (334.dp.toPx() + (556.dp.toPx() - 334.dp.toPx()) * searchProgress.value)
                                .roundToInt().coerceAtMost(constraints.maxWidth)
                            val bar = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
                            layout(width, bar.height) { bar.place(0, 0) }
                        }
                    } else Modifier.fillMaxWidth().padding(start = side, end = side, top = searchTop, bottom = 24.dp),
                )
            }
        }

        // Expanded category folder (`SBHLibraryPodFolderView` + `SBHLibraryPodIconZoomAnimator`):
        // NO glass box background when open — apps float directly over the blurred wallpaper.
        presentedPod?.let { pod ->
            IosExpandedPodSurface(
                ui = ui,
                pod = pod,
                sourceGeometry = presentedGeometry ?: podGeometries[pod.id]?.snapshot(),
                motion = motion,
                opening = expandedPod != null,
                statusBarTop = statusBarTop,
                navBarBottom = navBarBottom,
                metrics = metrics,
                badgeFor = badgeFor,
                onLaunch = onLaunchEntry,
                onDismiss = { expandedPod = null },
            )
        }
    }
    if (floatingMenu != null) key(floatingMenu) {
        WithIosScene(menuScene) { IosShortcutMenu(ui, floatingMenu, catalog) }
    }
}

// homeScreenOverlayLibrarySearch inherits the zoom and blur from homeScreenOverlay.
// Apply the 1.0->1.05 zoom on the blurred output rather than scaling the pod grid's own
// LayoutCoordinates so stationary pod cards retain their static glass caches throughout search.
private fun Modifier.librarySearchBackdrop(progress: State<Float>): Modifier {
    val matrix = ColorMatrix()
    var lastBias = Float.NaN
    var lastFilter: ColorFilter? = null
    val active = derivedStateOf { progress.value > 0f }
    return clearAndSetSemantics {}
        .graphicsLayer {}
        .iosSceneBlur(
            radius = { 30f * progress.value },
            filter = {
                val p = progress.value
                if (p < 0.01f) null else {
                    val bias = (-.025f * p * 255f * 4f).roundToInt() * 0.25f
                    if (bias != lastBias || lastFilter == null) {
                        lastBias = bias
                        matrix[0, 4] = bias
                        matrix[1, 4] = bias
                        matrix[2, 4] = bias
                        lastFilter = ColorFilter.colorMatrix(matrix)
                    }
                    lastFilter
                }
            },
            outputScale = { 1f + .05f * progress.value },
            active = active,
        )
}

/** Replace the scrolled header with its feathered pixels. Keep source alpha intact.
 * Matches Glasmio's ProgressiveBackdropBlur 0.5x sampling scale (8x fewer shader taps). */
private fun Modifier.libraryHeaderBlur(height: Dp, searching: Boolean) = drawWithCache {
    val band = IntSize(size.width.roundToInt(), minOf(height.roundToPx(), size.height.roundToInt()))
    if (band.width <= 0 || band.height <= 0) {
        return@drawWithCache onDrawWithContent { drawContent() }
    }
    val reduced = IntSize((band.width * 0.5f).roundToInt().coerceAtLeast(1), (band.height * 0.5f).roundToInt().coerceAtLeast(1))
    val sx = reduced.width.toFloat() / band.width.coerceAtLeast(1)
    val sy = reduced.height.toFloat() / band.height.coerceAtLeast(1)
    val content = obtainGraphicsLayer()
    val header = obtainGraphicsLayer().apply {
        clip = true
        renderEffect = createProgressiveBackdropBlurRenderEffect(
            size = Size(reduced.width.toFloat(), reduced.height.toFloat()),
            maxRadius = 8.dp.toPx() * sy,
            // SBFFeatherBlurView recipes 1 and 3 use different mask ramps.
            startYFraction = if (searching) .88f else .73f,
        )
    }
    onDrawWithContent {
        content.record { this@onDrawWithContent.drawContent() }
        header.record(size = reduced) {
            scale(sx, sy, Offset.Zero) { drawLayer(content) }
        }
        val edge = band.height.toFloat()
        clipRect(bottom = edge) {
            scale(1f / sx, 1f / sy, Offset.Zero) { drawLayer(header) }
        }
        clipRect(top = edge) { drawLayer(content) }
    }
}

private val LibrarySearchBarShape = ContinuousRoundedRectangle(24.dp)

@Composable
private fun IosAppLibrarySearchBar(
    searching: Boolean,
    transition: State<Float>,
    field: androidx.compose.foundation.text.input.TextFieldState,
    onActivate: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val requester = remember { FocusRequester() }
    LaunchedEffect(searching) {
        if (searching) requester.requestFocus()
    }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        IosDesktopGlass(
            modifier = Modifier.weight(1f).height(48.dp),
            shape = LibrarySearchBarShape,
            kind = IosGlass.Library,
            onClick = if (searching) null else onActivate,
        ) {
            Layout(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp), content = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SfIcon("magnifyingglass", null, size = 20.dp, tint = Color.White)
                    Spacer(Modifier.width(9.dp))
                    Text(
                        stringResource(R.string.ios_app_library),
                        color = Color.White,
                        fontSize = 20.sp,
                        maxLines = 1,
                        modifier = Modifier.graphicsLayer {
                            alpha = if (searching && field.text.isNotEmpty()) 0f else 1f - .4f * transition.value
                        },
                    )
                }
                if (searching) {
                    Row(Modifier.fillMaxWidth().padding(start = 29.dp), verticalAlignment = Alignment.CenterVertically) {
                        BasicTextField(
                            state = field,
                            modifier = Modifier.weight(1f).focusRequester(requester),
                            textStyle = TextStyle(color = Color.White, fontSize = 20.sp),
                            cursorBrush = SolidColor(Color.White),
                            lineLimits = TextFieldLineLimits.SingleLine,
                        )
                        if (field.text.isNotEmpty()) {
                            Box(
                                modifier = Modifier.size(36.dp).clickable(interactionSource = null, indication = null) { field.clearText() },
                                contentAlignment = Alignment.Center,
                            ) {
                                SfIcon("xmark.circle.fill", stringResource(R.string.clear), size = 16.dp, tint = Color.White.copy(.70f))
                            }
                        }
                    }
                }
            }) { children, constraints ->
                // The insertion point travels with the hint from the first frame of activation.
                val loose = constraints.copy(minWidth = 0, minHeight = 0)
                val hint = children.first().measure(loose)
                val editor = children.getOrNull(1)?.measure(loose)
                val width = constraints.maxWidth
                val height = constraints.maxHeight
                layout(width, height) {
                    val x = ((width - hint.width) * .5f * (1f - transition.value)).roundToInt()
                    hint.placeRelative(x, (height - hint.height) / 2)
                    editor?.placeRelative(x, (height - editor.height) / 2)
                }
            }
        }
        Text(
            text = stringResource(R.string.cancel),
            color = Color.White,
            fontSize = 17.sp,
            maxLines = 1,
            modifier = Modifier
                .then(if (!searching) Modifier.clearAndSetSemantics {} else Modifier)
                .layout { measurable, constraints ->
                    val button = measurable.measure(constraints)
                    layout((button.width * transition.value).roundToInt(), button.height) {
                        button.placeRelative(0, 0)
                    }
                }.graphicsLayer { alpha = transition.value }
                .clickable(enabled = searching, interactionSource = null, indication = null, onClick = onCancel)
                .padding(start = 16.dp, top = 6.dp, bottom = 6.dp),
        )
    }
}

/** SBHLibraryZoomAnimator moves X with layout, and Y with the depth transform. The unscaled
 * grid cell is the target so the moving content can never feed its projection back into layout. */
@Composable
private fun LibraryPodTransition(
    presentation: IosLibraryMotion?,
    index: Int,
    holder: PodGeometryHolder,
    metrics: Geometry,
    podSize: Dp,
    dockApps: List<AppEntry>,
    content: @Composable (LibraryPodFlight?) -> Unit,
) {
    if (presentation == null) {
        content(null)
        return
    }
    val flight = presentation.wave?.get(index)
    val dock = metrics.iosMetrics?.floatingDock ?: return
    val stackIndex = flight?.ordinal?.takeIf { it < 4 } ?: 0
    val origin = metrics.mirrorIosBounds(iosLibraryStackFrame(dock.lastIcon, stackIndex))
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Box(Modifier.zIndex(-index.toFloat()).onPlaced { holder.layoutOrigin = it.positionInRoot() }) {
        Box(Modifier.graphicsLayer {
            val pan = if (rtl) -presentation.pan else presentation.pan
            if (flight == null) {
                alpha = if (presentation.visible && presentation.wave == null) 1f else 0f
                translationX = pan
            } else {
                val side = size.width.coerceAtLeast(1f)
                val center = holder.layoutOrigin + Offset(side * .5f, side * .5f)
                val scale = origin.width / side
                transformOrigin = TransformOrigin(.5f, side * .5f / size.height.coerceAtLeast(1f))
                scaleX = scale + (1f - scale) * flight.depth
                scaleY = scaleX
                translationX = (origin.center.x - center.x) * (1f - flight.position) + pan * flight.position
                translationY = (origin.center.y - center.y) * (1f - flight.depth)
                alpha = flight.alpha
                outsets = iosLabelOutsets
            }
        }) {
            content(flight)
            if (flight != null && flight.ordinal < 3) {
                IosDesktopGlass(
                    modifier = Modifier.size(podSize).graphicsLayer { alpha = flight.source },
                    shape = ContinuousRoundedRectangle(podSize * IOS_ICON_CORNER_RATIO),
                    kind = IosGlass.Library,
                ) {
                    if (flight.ordinal == 0) LibraryIconFaces(dockApps, podSize)
                }
            }
        }
    }
}

@Composable
private fun IosCategoryPodCard(
    ui: Interactions,
    interactive: Boolean,
    pod: AppLibraryPod,
    podSize: Dp,
    badgeFor: (AppEntry) -> Int,
    selected: Boolean,
    geometryHolder: PodGeometryHolder,
    onLaunch: (AppEntry, LibraryIcon) -> Unit,
    onExpand: (AppLibraryPod) -> Unit,
    flight: LibraryPodFlight?,
) {
    val cornerRadius = podSize * IOS_WIDGET_CORNER_RATIO
    val podShape = remember(cornerRadius) { ContinuousRoundedRectangle(cornerRadius) }
    val expandThis = remember(pod, onExpand) { { onExpand(pod) } }
    val cellSize = minOf((ui.geometry.icon / ui.geometry.density).dp * .95f, podSize * .39f)
    val pad = (podSize - cellSize * 2) / 3f
    val gap = pad
    val miniGap = (cellSize * 0.09f).coerceAtLeast(3.dp)
    val miniSize = ((cellSize - miniGap) / 2f).coerceAtLeast(14.dp)
    val hasMore = pod.apps.size > 4
    SideEffect {
        if (!hasMore) geometryHolder.cluster = null
        val limit = if (hasMore) 7 else 4
        for (i in 0 until geometryHolder.slotRects.size) {
            if (i >= limit || pod.apps.getOrNull(i) == null) geometryHolder.slotRects[i] = null
        }
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(podSize),
    ) {
        IosDesktopGlass(
            modifier = Modifier
                .size(podSize)
                .semantics { contentDescription = pod.title }
                .then(if (flight != null && flight.ordinal < 4) Modifier.graphicsLayer {
                    alpha = flight.face
                } else Modifier)
                .onGloballyPositioned { coords ->
                    geometryHolder.podRect = Rect(coords.positionInRoot(), coords.size.toSize())
                },
            shape = podShape,
            kind = IosGlass.Library,
            clipForeground = false,
            preblurred = ui.inAppLibrary,
            onClick = expandThis.takeIf { interactive },
        ) {
            Column(
                modifier = Modifier.fillMaxSize().graphicsLayer {
                    // Cache the app faces together while the glass samples the moving wallpaper.
                    compositingStrategy = CompositingStrategy.Offscreen
                    alpha = if (selected && !hasMore) 0f else 1f
                    if (flight != null) {
                        scaleX = .875f + .125f * flight.position
                        scaleY = scaleX
                    }
                }.padding(pad),
                verticalArrangement = Arrangement.spacedBy(gap),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(gap),
                ) {
                    PodAppSlot(ui.takeIf { interactive }, pod.apps.getOrNull(0), cellSize, badgeFor, { geometryHolder.slotRects[0] = it }, onLaunch)
                    PodAppSlot(ui.takeIf { interactive }, pod.apps.getOrNull(1), cellSize, badgeFor, { geometryHolder.slotRects[1] = it }, onLaunch)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(gap),
                ) {
                    PodAppSlot(ui.takeIf { interactive }, pod.apps.getOrNull(2), cellSize, badgeFor, { geometryHolder.slotRects[2] = it }, onLaunch)
                    if (hasMore) {
                        Column(
                            modifier = Modifier
                                .size(cellSize)
                                .semantics { contentDescription = pod.title }
                                .onGloballyPositioned { coords ->
                                    geometryHolder.cluster = Rect(coords.positionInRoot(), coords.size.toSize())
                                }
                                .graphicsLayer { alpha = if (selected) 0f else 1f }
                                .then(if (interactive) Modifier.pressScale(expandThis) else Modifier),
                            verticalArrangement = Arrangement.spacedBy(miniGap),
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(miniGap)) {
                                PodMiniSlot(pod.apps.getOrNull(3), miniSize) { geometryHolder.slotRects[3] = it }
                                PodMiniSlot(pod.apps.getOrNull(4), miniSize) { geometryHolder.slotRects[4] = it }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(miniGap)) {
                                PodMiniSlot(pod.apps.getOrNull(5), miniSize) { geometryHolder.slotRects[5] = it }
                                PodMiniSlot(pod.apps.getOrNull(6), miniSize) { geometryHolder.slotRects[6] = it }
                            }
                        }
                    } else {
                        PodAppSlot(ui.takeIf { interactive }, pod.apps.getOrNull(3), cellSize, badgeFor, { geometryHolder.slotRects[3] = it }, onLaunch)
                    }
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        val title = if (flight == null) Modifier else Modifier.graphicsLayer {
            outsets = iosLabelOutsets
            alpha = flight.position.coerceIn(0f, 1f)
        }
        IosIconLabel(pod.title, 12.sp, Modifier.fillMaxWidth().then(title), Color.White)
    }
}

@Composable
private fun PodMiniSlot(entry: AppEntry?, size: Dp, onPositioned: (Rect) -> Unit) {
    if (entry != null) {
        Box(
            modifier = Modifier
                .size(size)
                .onGloballyPositioned { onPositioned(Rect(it.positionInRoot(), it.size.toSize())) },
        ) {
            AppIcon(entry, size, dynamic = false)
        }
    } else {
        Spacer(Modifier.size(size))
    }
}

@Composable
private fun PodAppSlot(
    ui: Interactions?,
    entry: AppEntry?,
    size: Dp,
    badgeFor: (AppEntry) -> Int,
    onPositioned: (Rect) -> Unit,
    onLaunch: (AppEntry, LibraryIcon) -> Unit,
) {
    if (entry == null) {
        Spacer(Modifier.size(size))
        return
    }
    val anchor = remember(entry) { LibraryIcon(entry) }
    Box(
        modifier = Modifier
            .size(size)
            .semantics { contentDescription = entry.title }
            .onGloballyPositioned { coords ->
                val b = coords.boundsInRoot()
                onPositioned(b)
                anchor.source.bounds = b
            }
            .onPlaced { anchor.slot = it }.libraryIcon(ui, anchor)
            .then(if (ui != null) Modifier.pressScale { onLaunch(entry, anchor) } else Modifier),
    ) {
        AppIcon(entry, size, Modifier.libraryFace(ui, anchor), badge = badgeFor(entry))
    }
}

/** Clip the moving list to the source mini-folder, then expand the viewport around its center. */
private fun Modifier.podAperture(source: Rect, motion: PodMotion) = drawWithCache {
    val mask = Path()
    onDrawWithContent {
        val zoom = motion.zoom.value.coerceIn(0f, 1f)
        if (zoom >= .999f) {
            drawContent()
        } else {
            val pivot = source.center + (center - source.center) * zoom
            val width = source.width + (size.width - source.width) * zoom
            val height = source.height + (size.height + 3f * source.height) * zoom
            val start = pivot - Offset(width, height) * .5f
            val radius = source.width * IOS_WIDGET_CORNER_RATIO * (1f - zoom)
            mask.reset()
            mask.addRoundRect(RoundRect(Rect(start, Size(width, height)), CornerRadius(radius)))
            clipPath(mask) { this@onDrawWithContent.drawContent() }
        }
    }
}

@Composable
private fun IosExpandedPodSurface(
    ui: Interactions,
    pod: AppLibraryPod,
    sourceGeometry: PodSnapshotGeometry?,
    motion: PodMotion,
    opening: Boolean,
    statusBarTop: Dp,
    navBarBottom: Dp,
    metrics: Geometry,
    badgeFor: (AppEntry) -> Int,
    onLaunch: (AppEntry, LibraryIcon) -> Unit,
    onDismiss: () -> Unit,
) {
    val density = metrics.density
    val desktop = metrics.iosMetrics ?: return
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val pad = metrics.tablet
    val columns = if (pad) 6 else 4
    val landscape = metrics.size.width > metrics.size.height
    val large = metrics.grid.dockCapacity == 26
    val mini = metrics.grid.dockCapacity == 16
    val icon = minOf(desktop.iconSize, metrics.size.width * .85f / columns)
    val side = (icon / density).dp
    val spacing = when {
        large -> 83f
        mini -> 54f
        else -> 55f
    }
    val pitch = if (pad) icon + spacing * density else desktop.rowHeight
    val rows = (pod.apps.size + columns - 1) / columns
    val rowHeight = (pitch / density).dp
    val inset = when {
        !pad -> desktop.firstIconLeft
        landscape -> (if (mini) 164.5f else if (large) 179f else 175f) * density
        else -> (if (mini) 79f else if (large) 98f else 97f) * density
    }
    val cell = ((metrics.size.width - 2 * inset - icon) / (columns - 1))
        .coerceIn(icon, metrics.size.width.toFloat() / columns)
    val left = (metrics.size.width - cell * columns) * .5f
    val sideMargin = (left.coerceAtLeast(0f) / density).dp
    val titleHeight = 66.dp
    val firstTop = run {
        val safeTop = statusBarTop.value * density
        val safeBottom = metrics.size.height - navBarBottom.value * density
        // Center the list and its navigation bar together inside the safe area.
        val listHeight = (rows - 1) * pitch + icon + metrics.caption
        val inset = (safeBottom - safeTop - listHeight + 114f * density) * .5f
        safeTop + inset.coerceAtLeast(titleHeight.value * density)
    }
    val cluster = sourceGeometry?.cluster?.takeIf { pod.apps.size > 4 }
    val source = cluster ?: sourceGeometry?.podRect
    val origin = source?.center ?: Offset(metrics.size.width * .5f, metrics.size.height * .5f)
    val apps = remember(pod) {
        pod.apps.sortedWith(compareBy<AppEntry> { it.initial == '#' }.thenBy { it.initial }.thenBy { it.title.lowercase() })
    }
    val slots = remember(pod, sourceGeometry, cluster) {
        buildMap {
            sourceGeometry?.slotRects.orEmpty().forEach { (index, rect) ->
                if (cluster == null || index >= 3) {
                    pod.apps.getOrNull(index)?.let { put(it.key, rect) }
                }
            }
        }
    }
    // The distance to the mini-folder determines each icon's delay. The edge
    // leads when opening, the center leads when returning to the library.
    val centers = remember(desktop, rtl, firstTop, apps.size, cell, columns, pitch) {
        List(apps.size) { index ->
            val column = if (rtl) columns - 1 - index % columns else index % columns
            Offset(left + cell * (column + .5f), firstTop + pitch * (index / columns) + icon * .5f)
        }
    }
    val delays = remember(centers, origin) {
        val distances = centers.map { (it - origin).getDistance() }
        val min = distances.minOrNull() ?: 0f
        val range = ((distances.maxOrNull() ?: min) - min).coerceAtLeast(1f)
        distances.map { (it - min) / range }
    }
    val state = rememberLazyGridState()
    val scrolled = { if (state.firstVisibleItemIndex == 0) state.firstVisibleItemScrollOffset.toFloat()
        else (state.firstVisibleItemIndex - 1) / columns * pitch + titleHeight.value * density + state.firstVisibleItemScrollOffset }
    Box(Modifier.fillMaxSize().clickable(interactionSource = null, indication = null, onClick = onDismiss)) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            state = state,
            modifier = Modifier.fillMaxSize().then(if (source != null) Modifier.podAperture(source, motion) else Modifier),
            contentPadding = PaddingValues(start = sideMargin, end = sideMargin,
                top = ((firstTop / density).dp - titleHeight).coerceAtLeast(0.dp), bottom = navBarBottom + 24.dp),
            userScrollEnabled = opening,
        ) {
            item(key = "heading", span = { GridItemSpan(columns) }) {
                Text(
                    text = pod.title,
                    color = Color.White,
                    fontSize = 34.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth().height(titleHeight)
                        .padding(horizontal = ((cell - icon) / 2f / density).dp)
                        .graphicsLayer {
                            alpha = motion.title.value
                            val firstApp = apps.firstOrNull()
                            val firstCenter = centers.firstOrNull()
                            if (firstApp != null && firstCenter != null) {
                                val start = slots[firstApp.key]?.center ?: origin
                                val delta = start - firstCenter
                                translationX = delta.x * (1f - motion.zoom.value)
                                translationY = delta.y * (1f - motion.zoom.value)
                            }
                        },
                )
            }
            itemsIndexed(apps, key = { _, entry -> entry.key.key }) { index, entry ->
                val slot = slots[entry.key]
                val flight = remember { Animatable(if (motion.zoom.value >= .999f) 1f else 0f) }
                LaunchedEffect(opening) {
                    delay(iosPodIconDelay(opening, delays[index]))
                    flight.animateTo(if (opening) 1f else 0f, spring(1f, 246.74f, .0002f))
                }
                val anchor = remember(entry) { LibraryIcon(entry) }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth().height(rowHeight).graphicsLayer {
                        val p = flight.value.coerceIn(0f, 1f)
                        val from = slot?.center ?: origin
                        val target = centers[index]
                        translationX = (from.x - target.x) * (1f - p)
                        translationY = (from.y - target.y + scrolled()) * (1f - p)
                        val scale = if (slot != null) slot.width / icon else .1f
                        scaleX = scale + (1f - scale) * p
                        scaleY = scaleX
                        transformOrigin = TransformOrigin(.5f, icon * .5f / size.height.coerceAtLeast(1f))
                        if (slot == null) outsets = iosLabelOutsets
                        alpha = if (slot == null) p else 1f
                    }.onPlaced { anchor.slot = it }.libraryIcon(ui.takeIf { opening }, anchor)
                        .pressScale { if (opening) onLaunch(entry, anchor) },
                ) {
                    AppIcon(entry, side, Modifier.libraryFace(ui, anchor).onGloballyPositioned {
                        anchor.side = it.size.width
                        val b = it.boundsInRoot()
                        anchor.source.bounds = b
                    }, badge = badgeFor(entry))
                    Spacer(Modifier.height((metrics.labelGap / density).dp))
                    IconLabel(entry.title, metrics.text, Modifier.graphicsLayer {
                        outsets = iosLabelOutsets
                        alpha = if (slot == null) flight.value else motion.crossfade.value
                    }, color = Color.White)
                }
            }
        }
    }
}

@Composable
private fun IosAppLibraryAlphabeticalList(
    ui: Interactions?,
    apps: List<AppEntry>,
    query: String,
    listState: LazyListState,
    topPadding: Dp,
    bottomPadding: Dp,
    badgeFor: (AppEntry) -> Int,
    onLaunch: (AppEntry, LibraryIcon) -> Unit,
    modifier: Modifier = Modifier,
) {
    val results = remember(apps, query) {
        apps.filter { it.matches(query) }.sortedWith(compareBy<AppEntry> { it.initial == '#' }
            .thenBy { it.initial }.thenBy { it.title.lowercase() })
    }
    val sections = remember(results) { results.map { it.initial.toString() }.distinct() }
    val scope = rememberCoroutineScope()
    LaunchedEffect(query) { listState.scrollToItem(0) }
    Box(modifier) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 30.dp, top = topPadding + 10.dp, bottom = bottomPadding),
        ) {
            if (results.isEmpty()) item {
                Text(stringResource(R.string.no_results), color = Color.White.copy(.8f),
                    textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp))
            }
            items(results, key = { it.key.key }) { entry ->
                IosAppResult(entry, badgeFor(entry), onLaunch, ui, enabled = ui != null)
            }
            item(key = "ime_clearance") {
                Spacer(Modifier.fillMaxWidth().imePadding())
            }
        }
        if (sections.size > 1 && query.isEmpty()) {
            Box(Modifier.align(Alignment.CenterEnd).fillMaxHeight().imePadding().padding(top = topPadding, bottom = 8.dp),
                contentAlignment = Alignment.Center) {
                GlasmioSectionIndex(
                    sections = sections,
                    onSectionSelected = { index ->
                        val label = sections.getOrNull(index) ?: return@GlasmioSectionIndex
                        val target = results.indexOfFirst { it.initial.toString() == label }
                        if (target >= 0) scope.launch { listState.scrollToItem(target) }
                    },
                )
            }
        }
    }
}

@Composable
internal fun IosAppResult(
    entry: AppEntry,
    badge: Int,
    onLaunch: (AppEntry, LibraryIcon) -> Unit,
    library: Interactions? = null,
    enabled: Boolean = true,
) {
    val anchor = remember(entry) { LibraryIcon(entry) }
    Row(
        Modifier.fillMaxWidth().height(72.dp)
            .libraryIcon(library, anchor)
            .clickable(enabled = enabled) { onLaunch(entry, anchor) }
            .drawBehind {
                val y = size.height - .5f
                val inset = 64.dp.toPx()
                val startX = if (layoutDirection == LayoutDirection.Rtl) 0f else inset
                val endX = if (layoutDirection == LayoutDirection.Rtl) size.width - inset else size.width
                drawLine(Color.White.copy(.22f), Offset(startX, y), Offset(endX, y))
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        AppIcon(entry, 48.dp, Modifier.libraryFace(library, anchor).onGloballyPositioned {
            anchor.slot = it
            val b = it.boundsInRoot()
            anchor.source.bounds = b
        }, badge = badge)
        Text(entry.title, color = Color.White, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f))
    }
}

// Resolve in page coordinates so workspace zoom and press feedback never move the endpoint.
internal class LibraryIcon(entry: AppEntry) {
    val source = DragSource(entry)
    val bounds get() = source.bounds.takeUnless { it.isEmpty }?.androidBounds()
    var page: LayoutCoordinates? = null
    var slot: LayoutCoordinates? = null
    var side = 0

    fun returnBounds(): android.graphics.Rect? {
        val root = page?.takeIf { it.isAttached } ?: return null
        val cell = slot?.takeIf { it.isAttached } ?: return null
        val width = side.takeIf { it > 0 } ?: cell.size.width
        val point = root.localPositionOf(cell, Offset((cell.size.width - width) * .5f, 0f))
        if (!point.x.isFinite() || !point.y.isFinite() || width <= 0) return null
        val x = point.x.roundToInt()
        val y = point.y.roundToInt()
        if (x < 0 || y < 0 || x + width > root.size.width || y + width > root.size.height) return null
        return android.graphics.Rect(x, y, x + width, y + width)
    }
}

private fun Modifier.libraryFace(ui: Interactions?, anchor: LibraryIcon): Modifier {
    if (ui == null || ui.appDock != null) return this
    return drawWithContent {
        if (!ui.home.transitions.motion.coversLibraryIcon(anchor)) drawContent()
    }
}

@Composable
private fun Modifier.libraryIcon(ui: Interactions?, anchor: LibraryIcon): Modifier {
    if (ui == null) return this
    val source = anchor.source
    DisposableEffect(ui, anchor) {
        ui.externalIcons.add(source)
        onDispose {
            ui.externalIcons.remove(source)
            if (ui.libraryLaunch === anchor) ui.libraryLaunch = null
        }
    }
    val hit = onGloballyPositioned { source.hitArea = it.boundsInRoot() }.semantics {
        onLongClick { ui.showDrawerMenu(source); true }
    }
    // The in-app window has no Home pager to dispatch a workspace long press.
    if (ui.appDock == null) return hit
    return hit.pointerInput(ui, source) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val held = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
            if (source.bounds.isEmpty || ui.menu != null) return@awaitEachGesture
            held.consume()
            ui.haptic()
            ui.showDrawerMenu(source)
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                event.changes.forEach { it.consume() }
            } while (event.changes.any { it.pressed })
        }
    }
}
