package com.miui.home.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.miui.home.R
import com.miui.home.home
import com.miui.home.model.HomeState
import com.miui.home.model.Preference
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.RadioButtonPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.glass.GlassCard
import top.yukonga.miuix.kmp.glass.GlassIconButton

private val LocalGlassSheet = staticCompositionLocalOf { false }

@Composable
fun Sheet(title: String, dismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    var shown by remember(title) { mutableStateOf(true) }
    GlassBottomSheet(
        show = shown,
        title = title,
        progressiveBlur = true,
        backdrop = LocalPanelBackdrop.current,
        onDismissRequest = { shown = false },
        onDismissFinished = dismiss,
        startAction = {
            GlassIconButton(onClick = { shown = false }, modifier = Modifier.padding(start = 12.dp)) {
                Icon(MiuixIcons.Symbol.Close1.toImageVector(), stringResource(R.string.close), tint = MiuixTheme.colorScheme.onSurface)
            }
        },
    ) { innerPadding ->
        CompositionLocalProvider(LocalGlassSheet provides true) {
            Column(Modifier.fillMaxWidth().padding(innerPadding).navigationBarsPadding().padding(bottom = 16.dp),
                content = content)
        }
    }
}

@Composable
fun PreferencesGroup(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    if (LocalGlassSheet.current) GlassCard(modifier.fillMaxWidth(), content = content)
    else Card(modifier.fillMaxWidth(), content = content)
}

@Composable
fun PreferenceRow(title: String, value: String? = null, arrow: Boolean = true, onClick: () -> Unit) {
    val trailing: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {
        if (value != null) {
            Text(value, style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceVariantActions)
        }
    }
    if (arrow) ArrowPreference(title = title, endActions = trailing, onClick = onClick)
    else BasicComponent(title = title, endActions = trailing, onClick = onClick)
}

@Composable
fun ToggleRow(
    title: String,
    checked: Boolean,
    insideMargin: PaddingValues = BasicComponentDefaults.InsideMargin,
    onChange: (Boolean) -> Unit,
) {
    SwitchPreference(title = title, checked = checked, insideMargin = insideMargin, onCheckedChange = onChange)
}

@Composable
fun ToggleSetting(
    state: HomeState,
    key: String,
    title: Int,
    insideMargin: PaddingValues = BasicComponentDefaults.InsideMargin,
) {
    val home = LocalContext.current.home
    ToggleRow(stringResource(title), state.enabled(key), insideMargin) { home.set(key, it.toString()) }
}

internal fun HomeState.settingChoices(key: String): List<String> {
    if (key != Preference.GRID) return Preference.choices[key].orEmpty()
    return listOf(workspace.grid.toString(), "4x5", "4x6", "4x7", "5x6", "5x7", "5x8", "6x8").distinct()
}

@Composable
fun settingLabel(key: String, value: String): String {
    val stringId = when (value) {
        "miuix" -> R.string.appearance_miuix
        "ios" -> R.string.appearance_ios
        "desktop" -> R.string.classic
        "drawer" -> R.string.drawer
        "elderlyMan" -> R.string.simple
        "off" -> R.string.setting_off
        "all" -> R.string.all_no_word
        "widget_only" -> R.string.widget_no_word
        "global_search", "pull_down_global_search" -> R.string.global_search
        "notification_bar" -> R.string.pull_notification
        "content_center" -> R.string.content_center
        "no_action" -> R.string.do_nothing
        "0" -> if (key == Preference.SPEED) R.string.speed_slow else R.string.off
        "1" -> if (key == Preference.SPEED) R.string.speed_medium else R.string.search_large
        "2" -> if (key == Preference.SPEED) R.string.speed_fast else R.string.search_min
        "3" -> R.string.search_xiaoai
        "4" -> R.string.search_google
        "slide" -> R.string.transition_slide
        "fade" -> R.string.transition_fade
        "carousel" -> R.string.transition_carousel
        "cube" -> R.string.transition_cube
        "rotate" -> R.string.transition_rotate
        "stack" -> if (key == Preference.EFFECT) R.string.transition_stack else R.string.stack
        "page" -> R.string.transition_page
        "fall" -> R.string.transition_fall
        "vertical" -> R.string.vertical
        "horizontal" -> R.string.horizontal
        "system" -> if (key == Preference.DRAWER_COLOR) R.string.default_style else R.string.follow_system
        "dark" -> R.string.dark
        "light" -> R.string.light
        "letters" -> R.string.drawer_letters
        "bar" -> R.string.drawer_bar
        else -> return value.replace('x', '×')
    }
    return stringResource(stringId)
}

@Composable
fun SelectionSheet(state: HomeState, key: String, title: String, dismiss: () -> Unit) {
    val home = LocalContext.current.home
    Sheet(title, dismiss) {
        PreferencesGroup(Modifier.verticalScroll(rememberScrollState())) {
            for (entry in state.settingChoices(key)) {
                RadioButtonPreference(
                    title = settingLabel(key, entry),
                    selected = entry == state.get(key),
                    onClick = {
                        home.set(key, entry)
                        dismiss()
                    },
                )
            }
        }
    }
}
