package com.miui.home.theme.ios

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.ShortcutInfo
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.miui.home.R
import com.miui.home.model.AppEntry
import com.miui.home.model.Catalog
import com.miui.home.model.Item
import com.miui.home.model.ItemType
import com.miui.home.model.appKey
import com.miui.home.model.parsedIntent
import com.miui.home.ui.AppIcon
import com.miui.home.ui.DragSource
import com.miui.home.ui.FloatingWidget
import com.miui.home.ui.FolderIcon
import com.miui.home.ui.Interactions
import com.miui.home.ui.Panel
import com.miui.home.ui.at
import com.miui.home.ui.editWidget
import com.miui.home.ui.isWeather
import com.miui.home.ui.itemTitle
import com.miui.home.ui.rememberVisibleChildren
import io.github.neoruaa.glasmio.glass.LocalGlassBackdrop
import io.github.neoruaa.glasmio.ui.GlasmioAlertButtonLayout
import io.github.neoruaa.glasmio.ui.GlasmioAlertButtonRole
import io.github.neoruaa.glasmio.ui.GlasmioAlertButtonSpec
import io.github.neoruaa.glasmio.ui.GlasmioAlertDialog
import io.github.neoruaa.glasmio.ui.GlasmioContextMenu
import io.github.neoruaa.glasmio.ui.GlasmioMenuItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private data class IosMenuAction(
    val title: String,
    val systemName: String? = null,
    val bitmap: Bitmap? = null,
    val destructive: Boolean = false,
    val shortcut: ShortcutInfo? = null,
    val onClick: () -> Unit,
)

private fun AppEntry.canUninstall(): Boolean =
    info.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM == 0

private fun Interactions.uninstall(entry: AppEntry) {
    menu = null
    val intent = Intent(Intent.ACTION_DELETE, Uri.fromParts("package", entry.packageName, null))
        .putExtra(Intent.EXTRA_USER, entry.user)
    if (!activity.open(intent)) home.toast(R.string.not_available)
}

/** The shortcut menu and the edit badge request the same reversible Home Screen action. */
@Composable
internal fun IosRemovalDialog(ui: Interactions, catalog: Catalog) {
    val request = ui.pendingRemoval
    val retained = remember(ui) { mutableStateOf<Item?>(null) }
    LaunchedEffect(request) {
        if (request != null) {
            retained.value = request
        } else if (retained.value != null) {
            kotlinx.coroutines.delay(350L)
            retained.value = null
        }
    }
    val item = request ?: retained.value ?: return
    val entry = remember(item, catalog) { catalog.resolve(item) }
    val title = itemTitle(item, entry)
    val remove = stringResource(when {
        item.isStack -> R.string.ios_remove_stack
        item.isWidget -> R.string.remove
        else -> R.string.ios_remove_from_home
    })
    val delete = stringResource(R.string.ios_delete_app)
    val cancel = stringResource(R.string.cancel)
    fun dismiss() { ui.pendingRemoval = null }
    GlasmioAlertDialog(
        visible = request != null,
        onDismissRequest = ::dismiss,
        title = stringResource(R.string.ios_remove_named_item, title),
        message = if (item.isWidget) stringResource(R.string.stack_remove_summary) else null,
        backdrop = LocalGlassBackdrop.current,
        buttonLayout = GlasmioAlertButtonLayout.Stacked,
        buttons = buildList {
            if (item.type == ItemType.APP && entry?.canUninstall() == true) {
                add(GlasmioAlertButtonSpec(delete, {
                    dismiss()
                    if (!ui.launcherState.locked) ui.uninstall(entry)
                }, GlasmioAlertButtonRole.Destructive))
            }
            add(GlasmioAlertButtonSpec(remove, {
                dismiss()
                if (!ui.launcherState.locked && ui.launcherState.workspace.items.any { it.id == item.id && it.type == item.type }) {
                    ui.remove(setOf(item.id))
                }
            }, GlasmioAlertButtonRole.Destructive))
            add(GlasmioAlertButtonSpec(cancel, ::dismiss, GlasmioAlertButtonRole.Cancel))
        },
    )
}

/**
 * iOS 27.2 Home Screen Long-Press Context Menu (`SBIconView` + Glasmio `GlasmioContextMenu`).
 *
 * Uses Glasmio's native Liquid Glass context menu surface & `GlasmioMenuItem` rows with iOS 27.2
 * presentation/dismissal spring curves (open: damping 0.75, response 0.35 s -> stiffness 322.3;
 * close: damping 0.80, response 0.49 s -> stiffness 164.4), lifting the anchor icon while hiding
 * its label (`_hideIconLabelForContextMenu`).
 */
@Composable
internal fun IosShortcutMenu(
    ui: Interactions,
    item: Item,
    catalog: Catalog,
) {
    val metrics = ui.geometry
    val rect = remember(ui, item, metrics.size) { ui.currentBounds(item.id) } ?: return
    val entry = remember(catalog, item) { catalog.resolve(item) }
    val apps = ui.home.apps
    val state = ui.launcherState
    val isApp = item.type == ItemType.APP && entry != null
    val external = item.id == -1L
    val fromLibrary = external && ui.inAppLibrary
    val canAddToHome = ui.desktop != null || fromLibrary && entry != null &&
        state.workspace.items.none { it.appKey() == entry.key }
    val widgets by produceState(false, entry, state.locked) {
        if (isApp && !external && !state.locked) {
            value = withContext(Dispatchers.IO) { ui.activity.widgets.offersWidgets(entry) }
        }
    }
    val shortcutData by produceState<List<Pair<ShortcutInfo, Bitmap?>>>(emptyList(), entry) {
        if (isApp) {
            value = withContext(Dispatchers.IO) { apps.shortcuts(entry).map { it to apps.shortcutIcon(it) } }
        }
    }
    val content = if (item.isStack) state.stackTop(item.id) ?: item else item
    val configurable by produceState(false, content, ui.activity.widgets.revision) {
        if (content.type == ItemType.WIDGET) {
            value = withContext(Dispatchers.IO) { ui.activity.widgets.editable(content) }
        }
    }
    val editable = configurable || content.type == ItemType.SERVICE_DELIVERY ||
        content.type == ItemType.MAML && (content.isWeather() || !ui.themeOptions[content.id].isNullOrEmpty() ||
            content.parsedIntent()?.getBooleanExtra("mamlEditable", false) == true)

    val editHomeLabel = stringResource(R.string.ios_edit_home_screen)
    val removeAppLabel = stringResource(R.string.ios_remove_app)
    val appInfoLabel = stringResource(R.string.app_info)
    val showWidgetsLabel = stringResource(R.string.show_widgets)
    val openFolderLabel = stringResource(R.string.open_app)
    val editLabel = stringResource(R.string.edit)
    val editWidgetLabel = stringResource(R.string.edit_widget)
    val editStackLabel = stringResource(R.string.ios_edit_stack)
    val removeStackLabel = stringResource(R.string.ios_remove_stack)
    val removeLabel = stringResource(R.string.remove)
    val addToHomeLabel = stringResource(R.string.ios_add_to_home_screen)
    val deleteAppLabel = stringResource(R.string.ios_delete_app)

    val actions = remember(
        item, entry, isApp, external, canAddToHome, state.locked, widgets, shortcutData, editable, content,
        editHomeLabel, removeAppLabel, appInfoLabel, showWidgetsLabel, openFolderLabel, editLabel,
        editWidgetLabel, editStackLabel, removeStackLabel, removeLabel, addToHomeLabel, deleteAppLabel,
    ) {
        buildList {
            when {
                item.isStack -> {
                    if (editable) {
                        add(IosMenuAction(editWidgetLabel, systemName = "slider.horizontal.3") { ui.editWidget(content) })
                    }
                    if (!state.locked) {
                        add(IosMenuAction(editStackLabel, systemName = "square.stack.3d.up") { ui.showStack(item, true) })
                        add(IosMenuAction(editHomeLabel, systemName = "apps.iphone") {
                            ui.menu = null
                            ui.edit()
                        })
                        add(IosMenuAction(removeStackLabel, systemName = "minus.circle", destructive = true) {
                            ui.requestRemoval(item)
                        })
                    }
                }
                item.isFolder -> {
                    add(IosMenuAction(openFolderLabel, systemName = "folder") {
                        ui.menu = null
                        ui.open(item)
                    })
                    if (!state.locked) {
                        add(IosMenuAction(editLabel, systemName = "pencil") {
                            ui.menu = null
                            ui.edit()
                            ui.open(item)
                        })
                        add(IosMenuAction(editHomeLabel, systemName = "apps.iphone") {
                            ui.menu = null
                            ui.edit()
                        })
                    }
                }
                item.isWidget -> {
                    if (editable) {
                        add(IosMenuAction(editWidgetLabel, systemName = "slider.horizontal.3") { ui.editWidget(item) })
                    }
                    if (!state.locked) {
                        add(IosMenuAction(editHomeLabel, systemName = "apps.iphone") {
                            ui.menu = null
                            ui.edit()
                        })
                        add(IosMenuAction(removeLabel, systemName = "minus.circle", destructive = true) {
                            ui.requestRemoval(item)
                        })
                    }
                }
                else -> {
                    shortcutData.forEach { (shortcut, bitmap) ->
                        val label = (shortcut.shortLabel ?: shortcut.longLabel)?.toString()?.takeIf { it.isNotBlank() }
                            ?: return@forEach
                        add(
                            IosMenuAction(
                                title = label,
                                systemName = if (bitmap == null) "arrow.up.forward.app" else null,
                                bitmap = bitmap,
                                shortcut = shortcut,
                                onClick = {
                                    ui.menu = null
                                    if (external && ui.showingDrawer) ui.homePressed()
                                    runCatching { apps.launchShortcut(shortcut, ui.bounds(item.id)) }
                                        .onFailure { ui.home.toast(R.string.not_available) }
                                },
                            ),
                        )
                    }
                    if (canAddToHome && !state.locked) {
                        add(IosMenuAction(addToHomeLabel, systemName = "plus") { ui.addToDesktop(item) })
                    }
                    if (widgets && entry != null) {
                        add(IosMenuAction(showWidgetsLabel, systemName = "square.stack.3d.up") {
                            ui.menu = null
                            val host = ui.desktop ?: ui
                            if (ui.desktop != null) host.homePressed()
                            if (!ui.activity.assistantWidgets.openPicker(entry.packageName, entry.title)) {
                                host.folderId = null
                                host.widgetFilter = entry
                                host.panel = Panel.WIDGETS
                            }
                        })
                    }
                    if (!external && !state.locked) {
                        add(IosMenuAction(editHomeLabel, systemName = "apps.iphone") {
                            ui.menu = null
                            ui.edit(keepFolder = true)
                        })
                        add(IosMenuAction(if (isApp) removeAppLabel else removeLabel,
                            systemName = "minus.circle", destructive = true) {
                            ui.requestRemoval(item)
                        })
                    }
                    if (external && !state.locked && entry?.canUninstall() == true) {
                        add(IosMenuAction(deleteAppLabel, systemName = "trash", destructive = true) {
                            ui.uninstall(entry)
                        })
                    }
                    if (entry != null && isEmpty()) {
                        add(IosMenuAction(appInfoLabel, systemName = "info.circle") {
                            ui.menu = null
                            runCatching { apps.details(entry, ui.bounds(item.id)) }
                                .onFailure { ui.home.toast(R.string.not_available) }
                        })
                    }
                }
            }
        }
    }

    val visible = ui.menu != null
    val progress = remember { Animatable(0f) }
    val alphaAnim = remember { Animatable(0f) }
    val liftScale = remember { Animatable(1f) }
    LaunchedEffect(visible) {
        val openSpring = spring<Float>(dampingRatio = 0.75f, stiffness = 322.3f, visibilityThreshold = 0.002f)
        val closeSpring = spring<Float>(dampingRatio = 0.80f, stiffness = 164.4f, visibilityThreshold = 0.002f)
        launch {
            alphaAnim.animateTo(if (visible) 1f else 0f, if (visible) openSpring else closeSpring)
        }
        launch {
            liftScale.animateTo(if (visible) 1.08f else 1f, if (visible) openSpring else closeSpring)
        }
        progress.animateTo(if (visible) 1f else 0f, if (visible) openSpring else closeSpring)
        if (!visible && ui.appDock != null && ui.menu == null) ui.menuAnchor = null
    }

    val anchorModifier = Modifier.at(metrics.mirrorIosBounds(rect), metrics).graphicsLayer {
        scaleX = liftScale.value
        scaleY = liftScale.value
    }
    val overlayClick = if (visible) {
        Modifier.clickable(interactionSource = null, indication = null) { ui.menu = null }
    } else Modifier

    Box(
        Modifier
            .fillMaxSize()
            .drawBehind {
                // iOS 27 Home Screen context menus dim the desktop without blurring it.
                drawRect(Color.Black.copy(alpha = 0.28f * alphaAnim.value.coerceIn(0f, 1f)))
            }
            .then(overlayClick),
    ) {
        // Lifted anchor icon / folder / widget (label hidden per `_hideIconLabelForContextMenu`)
        when {
            item.isFolder -> {
                val members = rememberVisibleChildren(state, catalog, item.id)
                FolderIcon(
                    item, members, catalog,
                    (rect.width / metrics.density).dp, (rect.height / metrics.density).dp,
                    metrics, anchorModifier,
                ) { ui.menu = null }
            }
            item.isWidget || item.isLargeIcon && item.onDesktop -> FloatingWidget(ui, item, anchorModifier)
            else -> AppIcon(entry, (rect.width / metrics.density).dp, anchorModifier, item)
        }

        val showMenu by remember(visible) { androidx.compose.runtime.derivedStateOf { visible || alphaAnim.value > 0.01f } }
        if (!showMenu) return@Box

        val density = metrics.density
        val menuWidthDp = 250.dp
        val leftAligned = rect.center.x <= metrics.size.width * 0.5f
        val menuHeight = (actions.size * 42f + 20f).dp
        val estimatedHeightPx = menuHeight.value * density
        val spaceBelow = metrics.size.height - metrics.navigation - rect.bottom
        val spaceAbove = rect.top - metrics.status
        val opensAbove = spaceBelow < estimatedHeightPx + 24f * density && spaceAbove > spaceBelow
        val rows = remember(actions, opensAbove, isApp, shortcutData.size) {
            if (opensAbove && isApp) {
                actions.drop(shortcutData.size).asReversed() + actions.take(shortcutData.size)
            } else actions
        }
        val origin = TransformOrigin(if (leftAligned) 0.12f else 0.88f, if (opensAbove) 1f else 0f)
        val backdrop = LocalGlassBackdrop.current

        Box(
            modifier = Modifier.align(AbsoluteAlignment.TopLeft).layout { measurable, constraints ->
                val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                val w = placeable.width
                val h = placeable.height
                val margin = (16f * density).roundToInt()
                val gap = (12f * density).roundToInt()
                val minX = margin
                val maxX = (metrics.size.width - w - margin).coerceAtLeast(minX)
                val x = (if (leftAligned) rect.left else rect.right - w)
                    .roundToInt()
                    .coerceIn(minX, maxX)
                val minY = metrics.status + gap
                val maxY = (metrics.size.height - metrics.navigation - h - gap).coerceAtLeast(minY)
                val y = if (opensAbove) {
                    (rect.top.roundToInt() - h - gap).coerceIn(minY, maxY)
                } else {
                    (rect.bottom.roundToInt() + gap).coerceIn(minY, maxY)
                }
                layout(w, h) { placeable.place(x, y) }
            },
        ) {
            IosShortcutMenuContent(
                ui = ui,
                entry = entry,
                rows = rows,
                backdrop = backdrop,
                progress = progress,
                alphaAnim = alphaAnim,
                opensAbove = opensAbove,
                menuHeight = menuHeight,
                menuWidth = menuWidthDp,
                origin = origin,
            )
        }
    }
}

@Composable
private fun IosShortcutMenuContent(
    ui: Interactions,
    entry: com.miui.home.model.AppEntry?,
    rows: List<IosMenuAction>,
    backdrop: io.github.neoruaa.glasmio.glass.render.Backdrop,
    progress: Animatable<Float, *>,
    alphaAnim: Animatable<Float, *>,
    opensAbove: Boolean,
    menuHeight: androidx.compose.ui.unit.Dp,
    menuWidth: androidx.compose.ui.unit.Dp,
    origin: TransformOrigin,
) {
    val p = progress.value
    val a = alphaAnim.value.coerceIn(0f, 1f)
    GlasmioContextMenu(
        visible = true,
        backdrop = backdrop,
        animationProgress = p.coerceIn(0f, 1.08f),
        transformOriginProgress = p.coerceIn(0f, 1f),
        menuAlpha = a,
        contentAlpha = a,
        shadowAlpha = a,
        opensAbove = opensAbove,
        itemCount = rows.size.coerceAtLeast(1),
        compact = true,
        heightOverride = menuHeight,
        menuWidth = menuWidth,
        initialTransformOrigin = origin,
    ) { menuBackdrop ->
        rows.forEach { action ->
            val source = remember(entry, action.shortcut, action.bitmap) {
                if (entry != null && action.shortcut != null) DragSource(entry, action.shortcut, action.bitmap) else null
            }
            DisposableEffect(source) {
                if (source != null) ui.externalIcons.add(source)
                onDispose { if (source != null) ui.externalIcons.remove(source) }
            }
            val rowModifier = if (source != null) {
                Modifier.onGloballyPositioned { source.bounds = it.boundsInRoot() }
            } else Modifier
            GlasmioMenuItem(
                title = action.title,
                onClick = {
                    action.onClick()
                    ui.appDock?.close()
                },
                modifier = rowModifier,
                systemName = action.systemName,
                destructive = action.destructive,
                backdrop = menuBackdrop,
                rowHeight = 42.dp,
                icon = action.bitmap?.let { bmp ->
                    {
                        val img = remember(bmp) { bmp.asImageBitmap() }
                        Image(img, null, Modifier.size(22.dp))
                    }
                },
            )
        }
    }
}
