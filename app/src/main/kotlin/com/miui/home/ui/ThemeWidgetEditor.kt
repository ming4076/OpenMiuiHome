package com.miui.home.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.capsule.ContinuousCapsule
import com.miui.home.R
import com.miui.home.model.Item
import com.miui.home.model.parsedIntent
import com.miui.home.theme.ios.rememberIosSheetGlass
import com.miui.home.widget.ThemeOption
import com.miui.home.widget.ThemeWidget
import com.miui.home.widget.SystemMamlWidget
import com.miui.home.widget.WidgetPhotos
import com.miui.home.widget.editsPhotos
import com.miui.home.widget.photoIndex
import com.miui.home.widget.widgetPhoto
import com.miui.home.widget.saveWidgetPhotos
import com.miui.home.widget.withAlbum
import com.miui.home.widget.widgetPhotos
import com.kyant.shapes.RoundedRectangle
import androidx.compose.ui.draw.clip
import com.miui.home.widget.Weather
import com.miui.home.widget.WeatherCard
import com.miui.home.widget.currentWeather
import com.miui.home.widget.themePackage
import com.miui.home.widget.mamlLocalId
import com.miui.home.widget.saveThemeChoices
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Add
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.symbol.toImageVector
import com.miui.home.widget.readVariables
import java.time.LocalDateTime
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun ThemeWidgetEditor(
    ui: Interactions, item: Item, fields: List<ThemeOption>, now: LocalDateTime, weather: Weather?,
) {
    val isWeather = item.isWeather()
    var values by remember(item, fields) { mutableStateOf(item.readVariables(fields)) }
    var previewRevision by remember { mutableIntStateOf(0) }
    val instance = item.profile to item.widgetId
    val local = fields.any { it.editor?.editsPhotos == true }
    val available by produceState<List<Uri>?>(if (local) ui.mamlHosts[item.id]?.photos else emptyList(), instance, local) {
        if (value == null) value = withContext(Dispatchers.IO) { item.widgetPhotos(ui.activity) }
    }
    val existing = available ?: return
    var photos by rememberSaveable(instance) { mutableStateOf(ArrayList(existing)) }
    var selected by rememberSaveable(instance) {
        val shown = ui.displayedPhotos[instance]?.takeIf { it.first == item.intent }?.second
        mutableIntStateOf((shown ?: item.photoIndex).coerceIn(0, photos.lastIndex.coerceAtLeast(0)))
    }
    val choosePhotos = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) {
        if (it.isNotEmpty()) {
            val first = photos.size
            photos = ArrayList((photos + it).distinct())
            selected = if (first < photos.size) first else photos.indexOf(it.first()).coerceAtLeast(0)
        }
    }
    fun addPhotos() {
        val pick = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        runCatching { choosePhotos.launch(pick) }.onFailure { ui.home.toast(R.string.not_available) }
    }
    val chooseContent = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        // The provider updates its data by local ID and can return an empty intent.
        previewRevision++
        ui.mamlHosts[item.id]?.refresh()
    }
    var localId by rememberSaveable(item.widgetId) {
        mutableStateOf(item.parsedIntent()?.getStringExtra(LOCATION_KEY))
    }
    val chooseCity = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            localId = result.data?.getStringExtra("localId") ?: result.data?.data?.getQueryParameter("localId")
                ?: item.widgetId.toString()
        }
    }
    val previewWeather = if (isWeather && localId != null) currentWeather(localId) else weather
    val host = if (item.onDesktop) item else ui.launcherState.workspace.items.firstOrNull {
        it.id == item.cell.container
    } ?: item
    val rect = ui.geometry.slotBounds(host, false)
    val scale = maxOf(ui.geometry.density, rect.height / 260f)
    var shown by remember(item.id) { mutableStateOf(true) }
    val height = (ui.geometry.size.height / ui.geometry.density).dp
    // The sheet hosts its content above the workspace. Capture the glass locals here,
    // before the preview's loading placeholder or MAML background can request them.
    val iosGlass = if (ui.geometry.ios) rememberIosSheetGlass() else null
    GlassBottomSheet(
        show = shown,
        title = stringResource(R.string.edit_widget),
        insideMargin = DpSize(0.dp, 0.dp),
        backdrop = LocalPanelBackdrop.current,
        onDismissRequest = { shown = false },
        onDismissFinished = { if (ui.customize?.id == item.id) ui.customize = null },
        startAction = {
            Icon(MiuixIcons.Symbol.Back.toImageVector(), stringResource(R.string.cancel),
                Modifier.padding(start = 10.dp).size(44.dp).pressScale { shown = false }.padding(10.dp),
                tint = MiuixTheme.colorScheme.onSurface)
        },
    ) { padding ->
        Column(Modifier.fillMaxWidth().height((height * .95f - 72.dp).coerceAtLeast(168.dp))
            .padding(padding).navigationBarsPadding()) {
            Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(15.dp)) {
                val preview = Modifier.align(Alignment.CenterHorizontally).padding(vertical = 16.dp)
                    .size((rect.width / scale).dp, (rect.height / scale).dp)
                if (isWeather) {
                    WeatherCard(previewWeather, preview)
                    Spacer(Modifier.height(22.dp))
                    PreferenceRow(stringResource(R.string.select_city)) {
                        val uri = Uri.parse("weather://details/edit").buildUpon()
                            .appendQueryParameter("localId", localId ?: item.widgetId.toString())
                            .appendQueryParameter("from", "home")
                            .appendQueryParameter("type", "${item.spanX}x${item.spanY}").build()
                        val request = Intent(Intent.ACTION_EDIT, uri).setPackage(item.themePackage() ?: "com.miui.weather2")
                        runCatching { chooseCity.launch(request) }.onFailure { ui.home.toast(R.string.not_available) }
                    }
                } else if (photos.isNotEmpty()) {
                    WidgetPhotos(ui, item, photos, 180000L, active = false, previewIndex = selected,
                        modifier = preview.clip(RoundedRectangle(24.dp)))
                    PhotoStrip(photos, selected, ::addPhotos, { selected = it }) { index ->
                        photos = ArrayList(photos).apply { removeAt(index) }
                        selected = when {
                            index < selected -> selected - 1
                            else -> selected.coerceAtMost(photos.lastIndex)
                        }
                    }
                } else key(previewRevision) {
                    val widget: @Composable () -> Unit = {
                        SystemMamlWidget(ui, item, preview, values) { surface, loading ->
                            ThemeWidget(ui, item, now, weather, surface, values, loading)
                        }
                    }
                    if (iosGlass != null) {
                        iosGlass.Provide(widget)
                    } else {
                        widget()
                    }
                }
                val actions = fields.filter {
                    it.choices.isNotEmpty() || it.editor != null && !isWeather && (!it.editor.editsPhotos || photos.isEmpty())
                }
                if (actions.isNotEmpty()) PreferencesGroup {
                    for (field in actions) {
                        val editor = field.editor
                        if (editor != null) {
                            PreferenceRow(field.title) {
                                if (editor.editsPhotos) {
                                    addPhotos()
                                    return@PreferenceRow
                                }
                                val request = Intent(editor.action)
                                val provider = editor.provider?.takeIf { it.isNotEmpty() } ?: item.themePackage()
                                if (provider != null) {
                                    if (editor.activity.isNullOrEmpty()) request.setPackage(provider)
                                    else request.setClassName(provider, editor.activity)
                                }
                                editor.uri?.let { uri ->
                                    val data = if (uri.endsWith("localId=", ignoreCase = true)) uri + item.mamlLocalId else uri
                                    request.data = Uri.parse(data)
                                }
                                request.putExtra("isLargeScreenMode", ui.activity.assistant.overlap ||
                                    ui.activity.resources.configuration.smallestScreenWidthDp >= 600)
                                request.putExtra("openSource", "home")
                                runCatching { chooseContent.launch(request) }
                                    .onFailure { ui.home.toast(R.string.not_available) }
                            }
                        } else {
                            val index = field.choices.indexOfFirst { it.first == values[field.name] }
                            GlassDropdownPreference(
                                backdrop = LocalPanelBackdrop.current,
                                title = field.title,
                                items = field.choices.map { it.second },
                                selectedIndex = index.coerceAtLeast(0),
                                onSelectedIndexChange = { values = values + (field.name to field.choices[it].first) },
                            )
                        }
                    }
                }
                for (field in fields) {
                    if (field.editor != null || field.choices.isNotEmpty()) continue
                    Text(field.title, fontSize = 14.sp, color = MiuixTheme.colorScheme.onSurfaceVariantActions)
                    if (field.colors.isNotEmpty()) {
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            for (color in field.colors) {
                                val selected = color == (values[field.name] ?: field.colors.first())
                                val ring = if (selected) MiuixTheme.colorScheme.primary else Color.Transparent
                                Box(Modifier.size(40.dp).selectable(selected, role = Role.RadioButton) {
                                    values = values + (field.name to color)
                                }.semantics { contentDescription = color }
                                    .border(2.dp, ring, ContinuousCapsule).padding(5.dp)
                                    .background(Color(android.graphics.Color.parseColor(color)), ContinuousCapsule)
                                    .border(.5.dp, Color.Black.copy(.1f), ContinuousCapsule))
                            }
                        }
                    } else PreferencesGroup {
                        val flags = values[field.name]?.takeIf { it.length == field.switches.size }
                            ?: "1".padEnd(field.switches.size, '0')
                        field.switches.forEachIndexed { index, label ->
                            ToggleRow(label, flags[index] == '1') { enabled ->
                                val updated = flags.replaceRange(index, index + 1, if (enabled) "1" else "0")
                                values = values + (field.name to updated)
                            }
                        }
                    }
                }
            }
            TextButton(
                text = stringResource(R.string.apply),
                onClick = {
                    val index = selected.takeIf { photos.isNotEmpty() }
                    ui.saveTheme(item, fields, values, localId, if (photos == existing) emptyList() else photos, index)
                    shown = false
                },
                modifier = Modifier.padding(horizontal = 26.dp, vertical = 13.dp).fillMaxWidth(),
                colors = ButtonDefaults.textButtonColorsPrimary(),
            )
        }
    }
}

internal const val LOCATION_KEY = "open_home.config.customEditLocalId"

@Composable
private fun PhotoStrip(
    photos: List<Uri>, selected: Int, add: () -> Unit, choose: (Int) -> Unit, remove: (Int) -> Unit,
) {
    val context = LocalContext.current
    val state = rememberLazyListState()
    LaunchedEffect(selected, photos.size) {
        val target = selected + 1
        val layout = state.layoutInfo
        val tile = layout.visibleItemsInfo.firstOrNull { it.index == target }
        if (tile == null || tile.offset < 0 || tile.offset + tile.size > layout.viewportEndOffset) {
            state.animateScrollToItem(maxOf(0, target - 2))
        }
    }
    val shape = RoundedRectangle(14.dp)
    LazyRow(
        Modifier.fillMaxWidth(), state = state, horizontalArrangement = Arrangement.spacedBy(7.dp),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        item {
            Box(Modifier.size(58.dp).clip(shape).background(MiuixTheme.colorScheme.surfaceContainer)
                .clickable(onClick = add), contentAlignment = Alignment.Center) {
                Icon(MiuixIcons.Symbol.Add.toImageVector(), stringResource(R.string.widget_add_photo),
                    Modifier.size(25.dp), tint = MiuixTheme.colorScheme.onSurface)
            }
        }
        itemsIndexed(photos, key = { _, uri -> uri.toString() }) { index, uri ->
            val photo by produceState<android.graphics.Bitmap?>(null, uri) {
                value = withContext(Dispatchers.IO) { runCatching { widgetPhoto(context, uri, 320) }.getOrNull() }
            }
            val active = index == selected
            val label = stringResource(R.string.widget_photo_position, index + 1, photos.size)
            val border = if (active) MiuixTheme.colorScheme.primary else Color.Transparent
            Box(Modifier.size(68.dp)) {
                Box(Modifier.fillMaxSize().selectable(active, role = Role.RadioButton) { choose(index) }
                    .semantics { contentDescription = label }
                    .border(2.5.dp, border, RoundedRectangle(17.dp)).padding(5.dp).clip(shape)
                    .background(MiuixTheme.colorScheme.surfaceContainer)) {
                    photo?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                }
                if (photos.size > 1) {
                    Box(Modifier.align(Alignment.TopEnd).offset(5.dp, (-5).dp).size(30.dp)
                        .clickable(interactionSource = null, indication = null) { remove(index) },
                        contentAlignment = Alignment.Center) {
                        Icon(MiuixIcons.Symbol.Close1.toImageVector(), stringResource(R.string.stack_remove_member, label),
                            Modifier.size(18.dp).background(Color.Black.copy(.64f), ContinuousCapsule).padding(4.dp),
                            tint = Color.White)
                    }
                }
            }
        }
    }
}

private fun Interactions.saveTheme(
    item: Item, fields: List<ThemeOption>, changes: Map<String, String>, location: String?,
    photos: List<Uri>, selected: Int?,
) {
    val app = home
    val mode = launcherState.mode
    app.scope.launch {
        var album: java.io.File? = null
        try {
            if (photos.isNotEmpty()) album = item.saveWidgetPhotos(app, photos)
            app.change { state ->
                check(!state.locked && state.mode == mode)
                val layout = state.workspace
                val original = layout.items.first {
                    it.id == item.id && it.widgetId == item.widgetId && it.profile == item.profile
                }
                check(original.intent == item.intent)
                val intent = requireNotNull(original.parsedIntent())
                if (item.isWeather() && location != null) intent.putExtra(LOCATION_KEY, location)
                for (field in fields) changes[field.name]?.let { intent.putExtra(field.key, it) }
                intent.withAlbum(album, selected)
                val updated = original.copy(intent = intent.toUri(Intent.URI_INTENT_SCHEME))
                state.copy(workspace = layout.copy(items = layout.items.map { if (it === original) updated else it }))
            }
        } catch (error: Exception) {
            album?.deleteRecursively()
            app.toast(R.string.save_failed)
            return@launch
        }
        if (selected != null) withContext(Dispatchers.Main.immediate) {
            val current = app.state.value?.workspace?.items?.firstOrNull {
                it.id == item.id && it.widgetId == item.widgetId && it.profile == item.profile
            }
            if (current != null) displayedPhotos[item.profile to item.widgetId] = current.intent to current.photoIndex
        }
        val selections = fields.filter { it.choices.isNotEmpty() }.mapNotNull { field ->
            changes[field.name]?.let { field.name to it }
        }.toMap()
        runCatching { item.saveThemeChoices(app, selections) }
            .onFailure { android.util.Log.w("HomeWidgets", "Cannot persist widget choices", it) }
    }
}
