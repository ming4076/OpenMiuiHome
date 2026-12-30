package com.miui.home.theme.ios

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.core.view.WindowCompat
import androidx.navigation3.runtime.NavEntry
import com.kyant.capsule.ContinuousRoundedRectangle
import com.miui.home.BuildConfig
import com.miui.home.R
import com.miui.home.model.HomeState
import com.miui.home.model.Preference
import com.miui.home.ui.settingLabel
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.core.IosCardGroupSpacing
import io.github.neoruaa.glasmio.core.IosPageHorizontalPadding
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.glass.GlasmioBackdropHost
import io.github.neoruaa.glasmio.glass.render.backdrops.rememberLayerBackdrop
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.icons.SfSymbol
import io.github.neoruaa.glasmio.preference.GlasmioPreferenceEntry
import io.github.neoruaa.glasmio.preference.GlasmioPreferenceGroupTitle
import io.github.neoruaa.glasmio.preference.GlasmioSwitchPreference
import io.github.neoruaa.glasmio.scaffold.GlasmioHeaderAction
import io.github.neoruaa.glasmio.scaffold.GlasmioHeaderGroup
import io.github.neoruaa.glasmio.scaffold.GlasmioHeaderSpec
import io.github.neoruaa.glasmio.scaffold.GlasmioNavigationBackMenu
import io.github.neoruaa.glasmio.scaffold.GlasmioNavigationScaffold
import io.github.neoruaa.glasmio.scaffold.GlasmioPageBody
import io.github.neoruaa.glasmio.scaffold.GlasmioPageTitle
import io.github.neoruaa.glasmio.scaffold.navigation.GlasmioNavDisplay
import io.github.neoruaa.glasmio.scaffold.navigation.GlasmioNavHeaderMotion
import io.github.neoruaa.glasmio.scaffold.rememberGlasmioFlingBehavior
import io.github.neoruaa.glasmio.scaffold.rememberGlasmioHeaderScrollEdgeState
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList
import io.github.neoruaa.glasmio.ui.GlasmioListRow
import io.github.neoruaa.glasmio.ui.GlasmioPopUpButton
import io.github.neoruaa.glasmio.ui.GlasmioTopBarStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val REPOSITORY_URL = "https://github.com/NEORUAA/OpenMiuiHome"
private val LocalSettingsPadding = staticCompositionLocalOf { PaddingValues() }

private enum class SettingsPage(val title: Int) {
    Home(R.string.ios_home_settings_title),
    About(R.string.about),
    License(R.string.about_licenses),
}

@Composable
internal fun IosHomeSettingsScreen(
    state: HomeState,
    tablet: Boolean,
    startAtAbout: Boolean,
    showBack: Boolean,
    onSet: (String, String) -> Unit,
    onOpenUrl: (String) -> Unit,
    onOpenDefaultLauncher: (() -> Unit)?,
    onBack: () -> Unit,
) {
    val dark = isSystemInDarkTheme()
    val activity = LocalActivity.current
    LaunchedEffect(activity, dark) {
        val window = activity?.window ?: return@LaunchedEffect
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }
    val root = if (startAtAbout) SettingsPage.About else SettingsPage.Home
    val current by rememberUpdatedState(state)
    val pageSaver = remember {
        listSaver<List<SettingsPage>, String>(
            save = { stack -> stack.map { it.name } },
            restore = { names ->
                names.mapNotNull { name -> SettingsPage.entries.firstOrNull { it.name == name } }
                    .ifEmpty { listOf(root) }
            },
        )
    }
    var pages by rememberSaveable(root, stateSaver = pageSaver) { mutableStateOf(listOf(root)) }
    val motion = remember(root) { GlasmioNavHeaderMotion(pages.last()) }
    val backLabel = stringResource(R.string.back)
    val titles = SettingsPage.entries.associateWith { stringResource(it.title) }
    fun back() {
        if (pages.size > 1) pages = pages.dropLast(1) else onBack()
    }
    GlasmioTheme(isDark = dark) {
        val backdrop = rememberLayerBackdrop()
        GlasmioNavigationBackMenu(
            backStack = pages,
            pageTitle = titles::getValue,
            onBackStackChange = { pages = it },
            backdrop = backdrop,
            backLabel = backLabel,
        ) { backAction ->
            GlasmioNavigationScaffold(
                contentBackdrop = backdrop,
                motion = motion,
                header = { key ->
                    val page = key as SettingsPage
                    val leading = when {
                        page != root -> backAction(page)
                        !showBack -> null
                        else -> GlasmioHeaderAction("navigation.back", "chevron.backward", backLabel, onBack) {
                            SfIcon(SfSymbol.ChevronBack, null, modifier = Modifier.offset(x = (-2).dp), mirrored = true)
                        }
                    }
                    GlasmioHeaderSpec(
                        title = titles.getValue(page),
                        style = GlasmioTopBarStyle.Default,
                        leading = if (leading == null) emptyList() else listOf(GlasmioHeaderGroup("navigation", listOf(leading))),
                    )
                },
            ) { headerPadding ->
                // Navigation3 retains entries across inset dispatch and back gestures.
                CompositionLocalProvider(LocalSettingsPadding provides headerPadding) {
                    GlasmioNavDisplay(backStack = pages, motion = motion, onBack = ::back) { page ->
                        NavEntry(key = page, contentKey = page) {
                            GlasmioBackdropHost(
                                sampledColor = GlasmioTheme.colors.groupedBackground,
                                modifier = Modifier.fillMaxSize(),
                                overlayContent = {
                                    Box(Modifier.fillMaxSize()) {
                                        when (page) {
                                            SettingsPage.Home -> HomePreferences(current, tablet, onSet, onOpenDefaultLauncher) {
                                                if (pages.last() == page) pages = pages + SettingsPage.About
                                            }
                                            SettingsPage.About -> AboutPreferences(onOpenUrl) {
                                                if (pages.last() == page) pages = pages + SettingsPage.License
                                            }
                                            SettingsPage.License -> LicenseText()
                                        }
                                        GlasmioPageTitle(page)
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsList(
    spacing: Dp = IosCardGroupSpacing,
    content: LazyListScope.() -> Unit,
) {
    val list = rememberLazyListState()
    val edge = rememberGlasmioHeaderScrollEdgeState(list)
    val headerPadding = LocalSettingsPadding.current
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    GlasmioPageBody(
        contentPadding = PaddingValues(
            start = IosPageHorizontalPadding, end = IosPageHorizontalPadding,
            top = headerPadding.calculateTopPadding(), bottom = bottom + 24.dp,
        ),
        scrollBarState = list,
        topBarBlurProgress = { edge.value },
    ) { padding ->
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val inset = ((maxWidth - 600.dp) / 2).coerceAtLeast(IosPageHorizontalPadding)
            LazyColumn(
                state = list,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = inset, end = inset,
                    top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding()),
                verticalArrangement = Arrangement.spacedBy(spacing),
                flingBehavior = rememberGlasmioFlingBehavior(),
                content = content,
            )
        }
    }
}

@Composable
private fun HomePreferences(
    state: HomeState,
    tablet: Boolean,
    onSet: (String, String) -> Unit,
    onOpenDefaultLauncher: (() -> Unit)?,
    onOpenAbout: () -> Unit,
) {
    val accent = GlasmioTheme.colors.accent
    val appearances = Preference.choices.getValue(Preference.APPEARANCE)
    val addToHome = state.enabled(Preference.IOS_ADD_TO_HOME)
    @Composable
    fun option(key: String, label: Int, separator: Boolean = false) {
        val name = stringResource(label)
        GlasmioSwitchPreference(
            title = { Text(name) },
            switchContentDescription = name,
            checked = state.enabled(key),
            onCheckedChange = { onSet(key, it.toString()) },
            showTopSeparator = separator,
        )
    }
    SettingsList {
        item(key = "ios-appearance") {
            GlasmioGroupedList {
                GlasmioPreferenceEntry(
                    title = { Text(stringResource(R.string.appearance_style)) },
                    showTopSeparator = false,
                    trailingContent = {
                        GlasmioPopUpButton(
                            selected = state.appearance,
                            items = appearances,
                            onSelected = { onSet(Preference.APPEARANCE, it) },
                            label = { settingLabel(Preference.APPEARANCE, it) },
                        )
                    },
                )
            }
        }
        if (tablet) item(key = "ios-home") {
            Column {
                GlasmioPreferenceGroupTitle(stringResource(R.string.ios_home_section))
                GlasmioGroupedList { option(Preference.IOS_LARGE_ICONS, R.string.ios_large_app_icons) }
            }
        }
        item(key = "ios-newly-downloaded") {
            Column {
                GlasmioPreferenceGroupTitle(stringResource(R.string.ios_newly_downloaded_apps))
                GlasmioGroupedList {
                    GlasmioListRow(
                        title = stringResource(R.string.ios_add_to_home_screen),
                        modifier = Modifier.semantics {
                            role = Role.RadioButton
                            selected = addToHome
                        },
                        showTopSeparator = false,
                        onClick = { onSet(Preference.IOS_ADD_TO_HOME, "true") },
                        trailing = {
                            if (addToHome) {
                                SfIcon("checkmark", null, size = 17.dp, tint = accent)
                            }
                        },
                    )
                    GlasmioListRow(
                        title = stringResource(R.string.ios_app_library_only),
                        modifier = Modifier.semantics {
                            role = Role.RadioButton
                            selected = !addToHome
                        },
                        showTopSeparator = true,
                        onClick = { onSet(Preference.IOS_ADD_TO_HOME, "false") },
                        trailing = {
                            if (!addToHome) {
                                SfIcon("checkmark", null, size = 17.dp, tint = accent)
                            }
                        },
                    )
                }
            }
        }
        if (tablet) item(key = "ios-dock") {
            Column {
                GlasmioPreferenceGroupTitle(stringResource(R.string.ios_dock_section))
                GlasmioGroupedList {
                    option(Preference.IOS_DOCK_RECENTS, R.string.ios_dock_suggestions)
                    option(Preference.IOS_DOCK_LIBRARY, R.string.ios_dock_library, separator = true)
                }
            }
        }
        item(key = "ios-notification-badges") {
            Column {
                GlasmioPreferenceGroupTitle(stringResource(R.string.ios_notification_badges))
                GlasmioGroupedList { option(Preference.IOS_LIBRARY_BADGES, R.string.ios_show_in_app_library) }
            }
        }
        if (!tablet) item(key = "ios-search") {
            Column {
                GlasmioPreferenceGroupTitle(stringResource(R.string.ios_search_section))
                GlasmioGroupedList { option(Preference.IOS_SHOW_SEARCH, R.string.ios_show_on_home_screen) }
            }
        }
        item(key = "ios-host-essentials") {
            GlasmioGroupedList {
                if (onOpenDefaultLauncher != null) {
                    GlasmioListRow(
                        title = stringResource(R.string.default_launcher),
                        showTopSeparator = false,
                        showDisclosure = true,
                        onClick = onOpenDefaultLauncher,
                    )
                }
                GlasmioListRow(
                    title = stringResource(R.string.about),
                    showTopSeparator = onOpenDefaultLauncher != null,
                    showDisclosure = true,
                    onClick = onOpenAbout,
                )
            }
        }
    }
}

@Composable
private fun AboutPreferences(onOpenUrl: (String) -> Unit, onOpenLicense: () -> Unit) {
    val context = LocalContext.current
    val colors = GlasmioTheme.colors
    val name = stringResource(R.string.project_name)
    val version = stringResource(R.string.about_version, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE)
    SettingsList {
        item(key = "ios-about-hero") {
            Column(
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier.size(80.dp).clip(ContinuousRoundedRectangle(80.dp * 0.26f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(painterResource(context.applicationInfo.icon), null, Modifier.fillMaxSize())
                }
                Spacer(Modifier.height(12.dp))
                Text(name, style = IosTypography.title1, color = colors.content, textAlign = TextAlign.Center)
                Spacer(Modifier.height(4.dp))
                Text(version, style = IosTypography.subheadline, color = colors.secondaryContent, textAlign = TextAlign.Center)
            }
        }
        item(key = "ios-about-links") {
            GlasmioGroupedList {
                GlasmioListRow(
                    title = stringResource(R.string.about_source),
                    subtitle = REPOSITORY_URL.substringAfter("github.com/"),
                    showTopSeparator = false,
                    showDisclosure = true,
                    onClick = { onOpenUrl(REPOSITORY_URL) },
                )
                GlasmioListRow(
                    title = stringResource(R.string.about_licenses),
                    subtitle = stringResource(R.string.about_license_name),
                    showTopSeparator = true,
                    showDisclosure = true,
                    onClick = onOpenLicense,
                )
                GlasmioListRow(
                    title = stringResource(R.string.about_update),
                    subtitle = stringResource(R.string.about_update_summary),
                    showTopSeparator = true,
                    showDisclosure = true,
                    onClick = { onOpenUrl("$REPOSITORY_URL/releases/tag/prerelease") },
                )
            }
        }
    }
}

@Composable
private fun LicenseText() {
    val assets = LocalContext.current.assets
    val colors = GlasmioTheme.colors
    val paragraphs by produceState(emptyList<String>(), assets) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                assets.open("LICENSE").bufferedReader().use { it.readText() }.trim().split(Regex("\\n\\s*\\n"))
            }.getOrDefault(emptyList())
        }
    }
    SettingsList(spacing = 10.dp) {
        items(paragraphs.size) { index ->
            SelectionContainer {
                Text(
                    text = paragraphs[index].trimIndent(),
                    style = IosTypography.body,
                    color = colors.content,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                )
            }
        }
    }
}
