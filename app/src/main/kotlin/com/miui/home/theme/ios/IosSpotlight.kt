package com.miui.home.theme.ios

import android.view.MotionEvent
import android.view.Window
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.LayerOutsets
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.capsule.ContinuousCapsule
import com.kyant.capsule.ContinuousRoundedRectangle
import com.miui.home.R
import com.miui.home.model.AppEntry
import com.miui.home.model.Catalog
import com.miui.home.model.HomeState
import com.miui.home.model.Preference
import com.miui.home.recents.SpringMotion
import com.miui.home.ui.AppIcon
import com.miui.home.ui.IconLabel
import com.miui.home.ui.Interactions
import com.miui.home.ui.Panel
import com.miui.home.ui.pressScale
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.ui.GlasmioToolbarDefaults
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

// SBSearchGesture starts a hidden scroll view 24 points above the bouncing region.
internal const val IOS_PULL_ACTIVATION = 75f
private const val FULL_REVEAL = 150f
private const val ICON_TRAVEL = 24f
private const val SEARCH_HYSTERESIS = 18.5f
private val trackingSpring = SpringMotion(.92, .08)
private val platterShadowOutsets = LayerOutsets(72.dp)
internal val iosSearchSpring = SpringMotion(.80, .47)

internal fun iosSearchOffset(travel: Float, height: Float): Float {
    val pan = (travel - SEARCH_HYSTERESIS).coerceAtLeast(0f)
    if (pan <= ICON_TRAVEL) return pan
    return ICON_TRAVEL + iosRubberBand(pan - ICON_TRAVEL, height.coerceAtLeast(1f))
}

internal fun iosSearchCommits(distance: Float, velocity: Float): Boolean {
    val projected = distance + velocity * .99f / (1000f * (1f - .99f))
    return distance > 0f && projected > IOS_PULL_ACTIVATION
}

private fun searchBarSize(viewport: IntSize, unit: Float) = IntSize(
    (viewport.width - 16f * unit).roundToInt().coerceAtLeast(1),
    (48f * unit).roundToInt().coerceAtLeast(1),
)

// The pill travels at half speed until Spotlight begins presenting the keyboard.
private fun searchOffset(pull: Float): Float {
    val distance = pull * FULL_REVEAL
    return .5f * minOf(distance, IOS_PULL_ACTIVATION) + (distance - IOS_PULL_ACTIVATION).coerceAtLeast(0f)
}

/** Spotlight has independent interactive, field expansion and keyboard-alignment tracks. */
internal fun iosSearchFrame(
    viewport: IntSize,
    pill: IntSize,
    indicatorY: Float,
    keyboard: Int,
    unit: Float,
    pull: Float,
    expansion: Float,
    docking: Float = expansion,
    offset: Float = searchOffset(pull),
): IntRect {
    // UIKit springs animate the bounds and center past both endpoints. Only opacity saturates.
    val bar = searchBarSize(viewport, unit)
    val end = minOf(indicatorY, viewport.height - keyboard - 8f * unit - bar.height * .5f)
    if (pill == IntSize.Zero) {
        // Without a reference view SpringBoard starts the full field just below the viewport.
        val origin = viewport.height + bar.height * .5f
        val center = origin + (end - origin) * docking
        val left = (viewport.width - bar.width) / 2
        val top = (center - bar.height * .5f).roundToInt().coerceAtLeast(0)
        return IntRect(left, top, left + bar.width, top + bar.height)
    }
    val stretch = pull.coerceIn(0f, .5f)
    fun interpolate(start: Float, end: Int) = start + (end - start) * expansion
    val width = interpolate(pill.width * (1f + .2f * stretch), bar.width)
        .roundToInt().coerceIn(1, viewport.width.coerceAtLeast(1))
    val height = interpolate(pill.height * (1f + .23f * stretch), bar.height)
        .roundToInt().coerceIn(1, viewport.height.coerceAtLeast(1))
    val center = indicatorY + offset * unit + (end - indicatorY) * docking
    val left = (viewport.width - width) / 2
    val top = (center - height * .5f).roundToInt().coerceIn(0, (viewport.height - height).coerceAtLeast(0))
    return IntRect(left, top, left + width, top + height)
}

internal class IosSearchMotion {
    var pillSize by mutableStateOf(IntSize.Zero)
    var keyboardHeight by mutableIntStateOf(0)
    var tracking by mutableStateOf(false)
        private set
    var expansion by mutableFloatStateOf(0f)
        private set
    var docking by mutableFloatStateOf(0f)
        private set
    var pull by mutableFloatStateOf(0f)
        private set
    var pillOffset by mutableFloatStateOf(0f)
        private set
    var blur by mutableFloatStateOf(0f)
        private set
    var content by mutableFloatStateOf(0f)
        private set
    private var target = 0f
    private var pullVelocity = 0f
    private var contentVelocity = 0f
    private var contentCarry by mutableFloatStateOf(0f)
    private var releasedAt = 0L
    private var fieldVelocity = 0f
    private var dockingVelocity = 0f
    // Retain the portal through the negative lobe of the closing spring.
    val visible by derivedStateOf { tracking || blur > 0f || expansion != 0f || docking != 0f || pillOffset != 0f }
    // SBRootFolderView offsets its scroll view only while pulling. The Dock and the
    // keyboard are outside that view and dismissing a settled search never moves it.
    val iconOffset get() = pull * FULL_REVEAL
    val contentOffset get() = iconOffset - ICON_TRAVEL * (1f - docking) + contentCarry

    fun track(offset: Float) {
        target = offset / FULL_REVEAL
        releasedAt = 0L
        tracking = true
    }

    fun release(speed: Float) {
        if (!tracking) return
        releasedAt = System.nanoTime()
        // Only the hosted search content gets the short-swipe velocity. The
        // root icon list animates its presentation offset back to zero.
        contentVelocity = if (speed > 0f && pullVelocity * FULL_REVEAL < speed * .15f) {
            speed.coerceAtMost(3000f)
        } else 0f
        tracking = false
    }

    suspend fun animate(open: Boolean) {
        val following = tracking
        val landing = if (open) 1f else 0f
        if (!following && pull == 0f && expansion == landing && docking == landing && blur == landing) return
        val startBlur = blur
        val startContent = content
        val startPull = pull
        val startOffset = pillOffset
        val startTime = if (!following && releasedAt != 0L) releasedAt else System.nanoTime()
        releasedAt = 0L
        var previous = startTime
        do {
            val now = withFrameNanos { it }
            // Pointer-up can precede the recomposition that cancels the tracking loop.
            // Never send the home grid to zero with the 80 ms tracking spring.
            if (following != tracking) return
            val dt = ((now - previous) / 1e9f).coerceAtLeast(0f)
            previous = maxOf(previous, now)
            val fieldTarget = if (following && pillSize.width > 0 && target * FULL_REVEAL >= IOS_PULL_ACTIVATION) 1f else landing
            val fieldStart = expansion
            expansion = iosSearchSpring.position(dt, fieldStart, fieldTarget, fieldVelocity)
            fieldVelocity = iosSearchSpring.velocity(dt, fieldStart, fieldTarget, fieldVelocity)
            val dockStart = docking
            docking = iosSearchSpring.position(dt, dockStart, landing, dockingVelocity)
            dockingVelocity = iosSearchSpring.velocity(dt, dockStart, landing, dockingVelocity)
            if (following) {
                val from = pull
                pull = trackingSpring.position(dt, from, target, pullVelocity)
                pullVelocity = trackingSpring.velocity(dt, from, target, pullVelocity)
                pillOffset = searchOffset(pull)
                contentCarry = 0f
                blur = (pull / .75f).coerceIn(0f, 1f)
                content = ((pull - .1f) / .9f).coerceIn(0f, 1f)
            } else {
                val t = (now - startTime).coerceAtLeast(0L) / 1e9f
                val spring = iosSearchSpring.progress(t)
                // Return from the actual release position, without re-crossing the gesture threshold.
                pillOffset = startOffset * (1f - spring)
                val progress = spring.coerceIn(0f, 1f)
                pull = startPull * (1f - progress)
                pullVelocity = 0f
                contentCarry = if (open) contentVelocity * iosSearchSpring.impulse(t) else 0f
                val blurProgress = if (open) (progress / .75f).coerceAtMost(1f) else progress
                val contentProgress = if (open) ((progress - .1f) / .9f).coerceAtLeast(0f) else (progress * 2f).coerceAtMost(1f)
                blur = startBlur + (landing - startBlur) * blurProgress
                content = startContent + (landing - startContent) * contentProgress
            }
        } while (following || pull > .0003f || abs(pillOffset) > .05f || abs(pullVelocity) > .005f ||
            abs(expansion - landing) > .0003f || abs(fieldVelocity) > .005f ||
            abs(docking - landing) > .0003f || abs(dockingVelocity) > .005f || abs(blur - landing) > .0003f)
        pull = 0f
        pillOffset = 0f
        pullVelocity = 0f
        contentVelocity = 0f
        contentCarry = 0f
        expansion = landing
        fieldVelocity = 0f
        docking = landing
        dockingVelocity = 0f
        blur = landing
        content = landing
    }
}

/** Lay out each portal once at its intrinsic endpoint. Only its uniform transform changes. */
private fun Modifier.searchPortal(
    reference: IntSize,
    leading: Boolean,
    opacity: () -> Float,
) = layout { measurable, constraints ->
    val refW = reference.width.coerceAtLeast(1)
    val refH = reference.height.coerceAtLeast(1)
    val child = measurable.measure(Constraints.fixed(refW, refH))
    val width = constraints.maxWidth
    val height = constraints.maxHeight
    val childW = child.width.coerceAtLeast(1)
    val childH = child.height.coerceAtLeast(1)
    val scale = minOf(width.toFloat() / childW, height.toFloat() / childH)
    val x = if (leading) childW * (scale - 1f) * .5f else (width - childW) * .5f
    layout(width, height) {
        child.placeRelativeWithLayer(x.roundToInt(), (height - childH) / 2) {
            scaleX = scale
            scaleY = scale
            alpha = opacity().coerceIn(0f, 1f)
        }
    }
}

@Composable
internal fun rememberIosSearchMotion(ui: Interactions): IosSearchMotion {
    IosSearchWindow(ui)
    val motion = remember(ui) { IosSearchMotion() }
    DisposableEffect(ui, motion) {
        ui.homeSearch = motion
        onDispose { ui.homeSearch = null }
    }
    val active = ui.panel == Panel.SEARCH
    LaunchedEffect(motion, active, motion.tracking) { motion.animate(active) }
    return motion
}

@OptIn(ExperimentalComposeUiApi::class)
internal suspend fun AwaitPointerEventScope.trackIosSearch(
    down: PointerInputChange,
    motion: IosSearchMotion,
    unit: Float,
    present: () -> Unit,
) {
    val safeUnit = unit.coerceAtLeast(.01f)
    val tracker = VelocityTracker()
    tracker.addPosition(down.uptimeMillis, down.position)
    var committed = false
    var speed = 0f
    try {
        var event = currentEvent
        while (event.changes.size == 1 && event.motionEvent?.actionMasked != MotionEvent.ACTION_CANCEL) {
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            val travel = iosSearchOffset((change.position.y - down.position.y) / safeUnit, size.height / safeUnit)
            tracker.addPosition(change.uptimeMillis, change.position)
            change.consume()
            if (travel > 0f || motion.tracking) motion.track(travel)
            if (!change.pressed) {
                speed = tracker.calculateVelocity().y / safeUnit
                committed = iosSearchCommits(travel, speed)
                break
            }
            event = awaitPointerEvent(PointerEventPass.Initial)
        }
    } finally {
        if (committed) present()
        motion.release(if (committed) speed else 0f)
    }
}

/** SPUISearchViewController dismisses when scrolling beyond the last result.
 * Observe the initial pass so an upward stroke also works on empty space and the search field.
 */
private fun Modifier.dismissSearchOnSwipe(
    list: LazyListState,
    unit: Float,
    dismiss: () -> Unit,
) = pointerInput(list, unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val inResults = down.position.y < list.layoutInfo.viewportSize.height + list.layoutInfo.beforeContentPadding
        var edgeY = down.position.y
        var claimed = false
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            if (claimed) change.consume()
            if (!change.pressed || event.changes.size != 1) break
            if (claimed) continue
            if (inResults && list.canScrollForward) {
                edgeY = change.position.y
                continue
            }
            val dy = edgeY - change.position.y
            if (dy < -viewConfiguration.touchSlop) break
            if (dy >= SEARCH_HYSTERESIS * unit && dy > abs(change.position.x - down.position.x)) {
                claimed = true
                change.consume()
                dismiss()
            }
        }
    }
}

@Composable
internal fun rememberIosApps(ui: Interactions, state: HomeState, catalog: Catalog): List<AppEntry> {
    val apps = remember(catalog, state.hidden) {
        val hidden = catalog.hidden(state)
        catalog.entries.filterNot { it.key.key in hidden }
    }
    val usage by produceState<Map<String, *>>(emptyMap<String, Long>(), ui.home, apps, ui.inAppLibrary) {
        value = withContext(Dispatchers.IO) { ui.home.getSharedPreferences("app_usage", 0).all }
    }
    return remember(apps, usage) { apps.sortedByDescending { usage[it.key.key] as? Long ?: 0L } }
}

private fun Window.setImeAdjustment(adjust: Int) {
    val mode = (attributes.softInputMode and WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST.inv()) or adjust
    // Window.setSoftInputMode(0) clears the override but leaves the old flags in LayoutParams.
    if (mode == WindowManager.LayoutParams.SOFT_INPUT_STATE_UNSPECIFIED) {
        attributes.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_STATE_UNSPECIFIED
    }
    setSoftInputMode(mode)
}

@Composable
private fun IosSearchWindow(ui: Interactions) {
    val window = ui.activity.window
    val focused = LocalWindowInfo.current.isWindowFocused
    DisposableEffect(window) {
        val previous = window.attributes.softInputMode and WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST
        onDispose { window.setImeAdjustment(previous) }
    }
    // ActivityThread can restore the DecorView's adjustment on forward navigation,
    // even when Window.attributes still reports the mode requested at creation.
    LaunchedEffect(window, focused) {
        if (focused) window.setImeAdjustment(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun IosSpotlight(ui: Interactions, state: HomeState, catalog: Catalog, motion: IosSearchMotion) {
    val metrics = ui.geometry
    val active = ui.panel == Panel.SEARCH
    val apps = rememberIosApps(ui, state, catalog)
    val field = rememberTextFieldState()
    var expanded by remember { mutableStateOf(false) }
    val filter = field.text.toString().trim()
    val results = remember(apps, filter) {
        if (filter.isEmpty()) apps.take(8)
        else apps.filter { it.matches(filter) }.sortedByDescending { it.title.startsWith(filter, true) }
    }
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val list = rememberLazyListState()
    val density = LocalDensity.current
    val keyboardTarget = WindowInsets.imeAnimationTarget.getBottom(density)
    // SpringBoard already knows the hosted keyboard's final frame. Android delivers it
    // after focus, so start with the phone viewport proportion and retarget continuously.
    val hardwareKeyboard = LocalConfiguration.current.hardKeyboardHidden == android.content.res.Configuration.HARDKEYBOARDHIDDEN_NO
    val provisional = if (hardwareKeyboard) 0f else minOf(metrics.size.width * .90f, metrics.size.height * .416f)
    val keyboard by animateFloatAsState(
        if (motion.keyboardHeight > 0) motion.keyboardHeight.toFloat() else provisional,
        spring(.8f, 39.47842f / (.47f * .47f), .25f), label = "Spotlight keyboard endpoint",
    )
    val keyboardController = LocalSoftwareKeyboardController.current
    val focused = LocalWindowInfo.current.isWindowFocused
    var keyboardShown by remember { mutableStateOf(false) }
    var launchingVoice by remember { mutableStateOf(false) }
    val ink = iosPillInk()
    val hasPill = !ui.tablet && state.enabled(Preference.IOS_SHOW_SEARCH) && !ui.editing &&
        motion.pillSize.width > 0 && motion.pillSize.height > 0
    val iconSize = (metrics.icon / metrics.density).dp.coerceAtMost(64.dp)
    val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        launchingVoice = false
        result.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            ?.let { field.setTextAndPlaceCursorAtEnd(it) }
    }
    val speechIntent by produceState<android.content.Intent?>(null, ui) {
        value = withContext(Dispatchers.IO) {
            android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .takeIf { it.resolveActivity(ui.activity.packageManager) != null }
        }
    }
    LaunchedEffect(motion.visible) {
        if (!motion.visible) {
            field.clearText()
            expanded = false
        }
    }
    LaunchedEffect(active) {
        if (active) {
            ui.activity.window.setImeAdjustment(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
            focus.requestFocus()
            keyboardController?.show()
        } else {
            launchingVoice = false
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
        }
    }
    // Only the endpoint participates in the spring. Multiplying the moving IME inset by
    // the search fraction would apply a second timing curve to the vertical position.
    LaunchedEffect(keyboardTarget, active, focused, launchingVoice) {
        if (keyboardTarget > 0 && active) {
            motion.keyboardHeight = keyboardTarget
            keyboardShown = true
        } else if (!active) {
            keyboardShown = false
        } else if (keyboardShown && focused && !launchingVoice) {
            keyboardShown = false
            ui.panel = Panel.NONE
        }
    }
    LaunchedEffect(filter) { list.scrollToItem(0) }
    fun close() {
        ui.panel = Panel.NONE
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
    }
    fun launch(entry: AppEntry, bounds: android.graphics.Rect?) {
        if (active) {
            ui.activity.launch(entry.item(), bounds)
            close()
        }
    }
    val resultsView: @Composable (Modifier) -> Unit = { modifier ->
        LazyColumn(
            state = list,
            modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp),
        ) {
            if (filter.isEmpty() && results.isNotEmpty()) {
                item {
                    Row(Modifier.fillMaxWidth().height(27.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.ios_app_library_suggestions), color = Color.White.copy(.8f),
                            fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.weight(1f))
                        if (results.size > 4) Text(
                            stringResource(if (expanded) R.string.ios_show_less else R.string.ios_show_more),
                            color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clickable { expanded = !expanded },
                        )
                    }
                    SuggestionContainer(metrics.tablet) {
                        Column(Modifier.padding(horizontal = 8.dp, vertical = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            for (row in results.take(if (expanded) 8 else 4).chunked(4)) {
                                Row(Modifier.fillMaxWidth()) {
                                    for (entry in row) {
                                        val boundsRef = remember(entry.key) { arrayOfNulls<android.graphics.Rect>(1) }
                                        Column(Modifier.weight(1f).pressScale { launch(entry, boundsRef[0]) },
                                            horizontalAlignment = Alignment.CenterHorizontally) {
                                            AppIcon(entry, iconSize, Modifier.onGloballyPositioned { boundsRef[0] = it.boundsInRoot().androidBounds() })
                                            Spacer(Modifier.height(4.dp))
                                            IconLabel(entry.title, metrics.text, color = Color.White)
                                        }
                                    }
                                    if (row.size < 4) Spacer(Modifier.weight((4 - row.size).toFloat()))
                                }
                            }
                        }
                    }
                }
            } else if (results.isEmpty()) {
                item {
                    Box(Modifier.fillMaxWidth().padding(vertical = 48.dp), contentAlignment = Alignment.Center) {
                        Text(stringResource(R.string.no_results), color = Color.White.copy(.8f))
                    }
                }
            } else {
                items(results, key = { it.key.key }) { entry ->
                    IosAppResult(entry, 0, { app, icon -> launch(app, icon.bounds) })
                }
            }
            if (!metrics.tablet) {
                item(key = "ime_clearance") {
                    Spacer(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().height(56.dp))
                }
            }
        }
    }
    val editor: @Composable (Modifier) -> Unit = { modifier ->
        Row(
            modifier.padding(horizontal = if (metrics.tablet) 20.dp else 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SfIcon("magnifyingglass", null, size = 18.dp, tint = ink, weight = FontWeight.Medium)
            Spacer(Modifier.width(8.dp))
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (field.text.isEmpty()) Text(stringResource(R.string.search), color = ink.copy(.55f),
                    fontSize = 17.sp, maxLines = 1)
                BasicTextField(
                    state = field,
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    textStyle = TextStyle(color = ink, fontSize = 17.sp),
                    cursorBrush = SolidColor(ink),
                    lineLimits = TextFieldLineLimits.SingleLine,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    onKeyboardAction = {
                        if (filter.isNotEmpty()) results.firstOrNull()?.let { launch(it, null) }
                    },
                )
            }
            val speech = speechIntent
            if (field.text.isNotEmpty()) {
                Box(
                    Modifier.size(36.dp).clickable(enabled = active, interactionSource = null, indication = null) { field.clearText() },
                    contentAlignment = Alignment.Center,
                ) {
                    SfIcon("xmark.circle.fill", stringResource(R.string.clear), size = 20.dp, tint = ink.copy(.85f))
                }
            } else if (speech != null) {
                Box(
                    Modifier.size(36.dp).clickable(enabled = active, interactionSource = null, indication = null) {
                        launchingVoice = true
                        runCatching { voice.launch(speech) }.onFailure {
                            launchingVoice = false
                            ui.home.toast(R.string.not_available)
                        }
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    SfIcon("mic", stringResource(R.string.gadget_voice_search), size = 19.dp, tint = ink)
                }
            }
        }
    }
    Box(Modifier.fillMaxSize()
        .then(if (active) Modifier.dismissSearchOnSwipe(list, metrics.unit, ::close) else Modifier)
        .drawBehind { drawRect(Color.Black.copy(alpha = .25f * motion.blur)) }
        .clickable(interactionSource = null, indication = null, onClick = ::close)) {
        if (metrics.tablet) {
            IosSearchPlatter(
                motion = motion,
                hardwareKeyboard = hardwareKeyboard,
                statusBar = metrics.status,
                unit = metrics.unit,
                editor = editor,
                results = resultsView,
            )
            return@Box
        }
        // Keep the results layer at full viewport height across IME transitions so fractional
        // motion.content alpha never reallocates a fresh 1224xH offscreen VkImage each IME frame.
        Box(Modifier.fillMaxSize()
            .padding(top = (metrics.status / metrics.density + 9f).dp)) {
            resultsView(Modifier.fillMaxSize().graphicsLayer {
                alpha = motion.content
                translationY = motion.contentOffset * metrics.unit
            })
        }
        val pill = if (hasPill) motion.pillSize else IntSize.Zero
        val bar = searchBarSize(metrics.size, metrics.unit)
        Box(Modifier.layout { measurable, constraints ->
            val viewport = IntSize(constraints.maxWidth, constraints.maxHeight)
            val frame = iosSearchFrame(viewport, pill, metrics.indicatorY, maxOf(keyboard.roundToInt(), metrics.navigation),
                metrics.unit, motion.pull, motion.expansion, motion.docking, motion.pillOffset)
            val child = measurable.measure(Constraints.fixed(frame.width, frame.height))
            layout(viewport.width, viewport.height) { child.place(frame.left, frame.top) }
        }.graphicsLayer {
            alpha = if (hasPill) 1f else (motion.expansion / .5f).coerceIn(0f, 1f)
        }) {
            IosDesktopGlass(Modifier.fillMaxSize(), ContinuousCapsule, IosGlass.Search) {
                if (hasPill) {
                    IosSearchHint(metrics.unit / metrics.density, ink,
                        Modifier.searchPortal(pill, leading = true) { 1f - motion.expansion / .6f })
                }
                editor(Modifier.searchPortal(bar, leading = false) { (motion.expansion - .4f) / .6f })
            }
        }
    }
}

private val SuggestionContainerShape = ContinuousRoundedRectangle(32.dp)

@Composable
private fun SuggestionContainer(tablet: Boolean, content: @Composable () -> Unit) {
    if (tablet) content()
    else IosDesktopGlass(Modifier.fillMaxWidth(), SuggestionContainerShape, IosGlass.Library) { content() }
}

/** SPUIPlatterContainerViewController sizes the glass to the navigation bar plus visible results. */
@Composable
private fun IosSearchPlatter(
    motion: IosSearchMotion,
    hardwareKeyboard: Boolean,
    statusBar: Int,
    unit: Float,
    editor: @Composable (Modifier) -> Unit,
    results: @Composable (Modifier) -> Unit,
) {
    val margin = if (hardwareKeyboard) 80.dp else 40.dp
    val safeTop = with(LocalDensity.current) { statusBar.toDp() }
    val barHeight = GlasmioToolbarDefaults.Height
    val shape = remember(barHeight) { ContinuousRoundedRectangle(barHeight / 2) }
    Box(Modifier.fillMaxSize().navigationBarsPadding().imePadding()
        .padding(start = 8.dp, end = 8.dp, top = maxOf(margin, safeTop), bottom = margin),
        contentAlignment = Alignment.TopCenter,
    ) {
        IosDesktopGlass(
            modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth().graphicsLayer {
                // The alpha layer must include the full three-sigma shadow and its 10 pt offset.
                outsets = platterShadowOutsets
                alpha = motion.content
                translationY = motion.contentOffset * unit
            }.dropShadow(shape) {
                color = Color.Black
                radius = 20.dp.toPx()
                offset = Offset(0f, 10.dp.toPx())
                alpha = .5f
            }.clip(shape).animateContentSize(spring(1f, 39.47842f / (.336f * .336f))),
            shape = shape,
            kind = IosGlass.Library,
        ) {
            Column(Modifier.fillMaxWidth()) {
                editor(Modifier.fillMaxWidth().height(barHeight))
                results(Modifier.weight(1f, fill = false))
            }
        }
    }
}

internal fun androidx.compose.ui.geometry.Rect.androidBounds() = android.graphics.Rect(
    left.roundToInt(), top.roundToInt(), right.roundToInt(), bottom.roundToInt(),
)
