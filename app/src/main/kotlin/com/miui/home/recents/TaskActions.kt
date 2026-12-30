package com.miui.home.recents

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kyant.capsule.ContinuousCapsule
import com.miui.home.R
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.AppSettings
import top.yukonga.miuix.kmp.icon.symbol.IcSmallWindow
import top.yukonga.miuix.kmp.icon.symbol.IcSplitScreenHorizontal
import top.yukonga.miuix.kmp.icon.symbol.Lock
import top.yukonga.miuix.kmp.icon.symbol.Unlock
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import com.miui.home.ui.Glass
import com.miui.home.ui.pressScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

internal class SelectedTask(
    val task: RecentTask,
    val bounds: Rect,
    val snapshot: TaskPreview?,
    val currentBounds: () -> Rect?,
) {
    val progress = Animatable(0f)
}

internal enum class TaskAction(val label: Int) {
    CIRCULATE(R.string.circulate_task), LOCK(R.string.lock_task), UNLOCK(R.string.unlock_task),
    SPLIT(R.string.split_screen), WINDOW(R.string.floating_window), INFO(R.string.task_details)
}

@Composable
internal fun TaskActions(
    selected: SelectedTask,
    repository: TaskRepository,
    blurred: Boolean,
    locked: Boolean,
    split: Boolean,
    screenRadius: Float,
    stack: Boolean = false,
    durationScale: Float = 1f,
    onFocus: () -> Unit,
    onClose: () -> Unit,
    onAction: (TaskAction) -> Unit,
) {
    val task = selected.task
    val context = LocalContext.current
    val canCirculate by produceState(false, task.id) {
        value = task.id >= 0 && task.panes.isEmpty() && repository.canCirculate()
    }
    val canFloat by produceState(false, task.id) {
        value = task.id >= 0 && task.panes.isEmpty() && withContext(Dispatchers.IO) { supportsFreeform(context, task.packageName) }
    }
    val actions = buildList {
        if (canCirculate) add(TaskAction.CIRCULATE)
        add(if (locked) TaskAction.UNLOCK else TaskAction.LOCK)
        if (split) add(TaskAction.SPLIT)
        if (canFloat) add(TaskAction.WINDOW)
        add(TaskAction.INFO)
    }
    val progress = selected.progress
    val scope = rememberCoroutineScope()
    val speed = durationScale.coerceAtLeast(.01f)
    // Stock _stackedMenuAnimationConfig (0.8, 0.5) and _closeStackMenuAnimationConfig (0.8, 0.4).
    val openSpec = remember(stack, speed) {
        if (stack) {
            val response = .50f * speed
            spring<Float>(.80f, (2.0 * kotlin.math.PI / response).let { (it * it).toFloat() })
        } else spring(.83f, 415f / (speed * speed))
    }
    val closeSpec = remember(stack, speed) {
        if (stack) {
            val response = .40f * speed
            spring<Float>(.80f, (2.0 * kotlin.math.PI / response).let { (it * it).toFloat() })
        } else spring(.88f, 505f / (speed * speed))
    }
    var closing by remember(selected) { mutableStateOf(false) }
    fun close(action: TaskAction? = null) {
        if (closing) return
        closing = true
        if (action == TaskAction.LOCK || action == TaskAction.UNLOCK) onFocus()
        scope.launch {
            progress.animateTo(0f, closeSpec)
            if (action == null) onClose() else onAction(action)
        }
    }
    LaunchedEffect(selected) { progress.animateTo(1f, openSpec) }
    BackHandler { close() }
    BoxWithConstraints(Modifier.fillMaxSize().clickable(interactionSource = null, indication = null) { close() },
        contentAlignment = Alignment.Center) {
        val origin = selected.bounds
        val width = constraints.maxWidth.toFloat()
        val height = constraints.maxHeight.toFloat()
        val density = LocalDensity.current
        val unit = density.density
        val size = minOf(56f * unit, width * .15f, height * .15f)
        val margin = minOf(10f * unit, width * .035f)
        val zoom = minOf(1.05f, (width - size - margin * 3) / origin.width, (height - margin * 2) / origin.height)
        val cardWidth = origin.width * zoom
        val cardHeight = origin.height * zoom
        val half = cardWidth / 2
        val required = half + size + margin
        val roomLeft = origin.center.x > required
        val roomRight = width - origin.center.x > required
        val side = if (roomLeft && !roomRight) -1f else 1f
        val targetX = when {
            roomLeft && roomRight -> origin.center.x
            roomLeft -> width - margin - half
            else -> margin + half
        }
        val targetY = origin.center.y.coerceIn(cardHeight / 2, height - cardHeight / 2)
        val spacing = size * if (actions.size == 5) 1.19f else 1.2f
        val extent = (actions.lastIndex * spacing + size) / 2
        val menuY = targetY.coerceIn(extent, height - extent)
        val corners = remember(screenRadius, cardWidth, width) { TaskCorners(screenRadius * cardWidth / width) }
        val bounds = Modifier.size(with(density) { cardWidth.toDp() }, with(density) { cardHeight.toDp() })
        actions.forEachIndexed { index, action ->
            val offset = index - actions.lastIndex / 2f
            val label = stringResource(action.label)
            val diameter = with(density) { size.toDp() }
            val distance = menuButtonDistance(actions.size, abs(offset)) * size
            val center = (targetX + side * (half + distance)).coerceIn(margin + size / 2, width - margin - size / 2)
            Glass(Modifier.size(diameter).graphicsLayer {
                val fraction = progress.value.coerceIn(0f, 1f)
                val pivot = targetX + side * (half - size)
                translationX = pivot + (center - pivot) * fraction - width / 2
                translationY = menuY + offset * spacing * fraction - height / 2
                alpha = fraction
                scaleX = progress.value
                scaleY = scaleX
            }.semantics { contentDescription = label }.pressScale { close(action) },
                diameter / 2, ContinuousCapsule, .25f, light = true) {
                TaskActionIcon(action, Modifier.size(diameter * .47f).align(Alignment.Center))
            }
        }
        // Draw the card above the action pills so they emerge from behind it.
        TaskImage(task, selected.snapshot, blurred, corners, bounds.graphicsLayer {
            val from = if (closing) selected.currentBounds() ?: origin else origin
            val distance = 1f - progress.value
            translationX = from.center.x * distance + targetX * progress.value - width / 2
            translationY = from.center.y * distance + targetY * progress.value - height / 2
            scaleX = 1f + (from.width / this.size.width - 1f) * distance
            scaleY = 1f + (from.height / this.size.height - 1f) * distance
        })
    }
}

private fun menuButtonDistance(count: Int, offset: Float): Float = when (count) {
    5 -> when {
        offset >= 2f -> .679f
        offset >= 1f -> 1.035f
        else -> 1.286f
    }
    4 -> if (offset > 1f) 1f else 1.3f
    3 -> if (offset == 0f) 1.4f else .9f
    else -> 1f
}

@Composable
internal fun TaskActionIcon(action: TaskAction, modifier: Modifier) {
    val symbol = when (action) {
        TaskAction.LOCK -> MiuixIcons.Symbol.Lock
        TaskAction.UNLOCK -> MiuixIcons.Symbol.Unlock
        TaskAction.SPLIT -> MiuixIcons.Symbol.IcSplitScreenHorizontal
        TaskAction.WINDOW -> MiuixIcons.Symbol.IcSmallWindow
        TaskAction.INFO -> MiuixIcons.Symbol.AppSettings
        TaskAction.CIRCULATE -> null
    }
    if (symbol != null) {
        Icon(rememberSymbolPainter(symbol), null, modifier, tint = Color.White.copy(alpha = .88f))
    } else Canvas(modifier) {
        val factor = size.minDimension / 26
        withTransform({ scale(factor, factor, Offset.Zero) }) {
            drawCircle(Brush.verticalGradient(listOf(Color(0xFF727CFF), Color(0xFFC59CFE)), 2f, 16f),
                6.6f, Offset(6.7f, 9f))
            drawCircle(Brush.verticalGradient(listOf(Color(0xFFC4EA54), Color(0xFF41F3C2)), 5f, 16f),
                4.9f, Offset(20.5f, 10.6f))
            drawCircle(Brush.verticalGradient(listOf(Color(0xFFFF7384), Color(0xFFFFBB83)), 16f, 25f),
                4.1f, Offset(13f, 20.4f))
        }
    }
}
