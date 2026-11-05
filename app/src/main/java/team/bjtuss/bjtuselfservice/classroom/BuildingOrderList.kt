package team.bjtuss.bjtuselfservice.classroom

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

@Composable
internal fun ReorderableBuildingList(
    order: List<String>,
    onOrderChanged: (List<String>) -> Unit,
    open: (String) -> Unit,
) {
    val rows = remember { mutableStateListOf<String>().apply { addAll(order) } }
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val edge = with(LocalDensity.current) { 64.dp.toPx() }
    val maxScrollPerSecond = with(LocalDensity.current) { 650.dp.toPx() }
    val save by rememberUpdatedState(onOrderChanged)
    var dragged by remember { mutableStateOf<String?>(null) }
    var top by remember { mutableFloatStateOf(0f) }
    var height by remember { mutableIntStateOf(0) }
    var pointerY by remember { mutableFloatStateOf(0f) }
    var original by remember { mutableStateOf(order) }

    LaunchedEffect(order) {
        if (dragged == null && rows.toList() != order) {
            rows.clear()
            rows.addAll(order)
        }
    }
    fun move(from: Int, to: Int) {
        if (from == to || from !in rows.indices || to !in rows.indices) return
        // Keep the viewport at its numerical position when the first visible key moves.
        val first = list.firstVisibleItemIndex
        val offset = list.firstVisibleItemScrollOffset
        rows.add(to, rows.removeAt(from))
        if (from == first || to == first) {
            scope.launch(start = CoroutineStart.UNDISPATCHED) { list.scrollToItem(first, offset) }
        }
    }
    fun finish() {
        if (dragged != null) {
            dragged = null
            if (rows.toList() != original) save(rows.toList())
        }
    }
    LaunchedEffect(dragged) {
        if (dragged == null) return@LaunchedEffect
        var lastFrame = withFrameNanos { it }
        while (dragged != null) {
            val frame = withFrameNanos { it }
            val elapsed = ((frame - lastFrame) / 1_000_000_000f).coerceAtMost(0.05f)
            lastFrame = frame
            val info = list.layoutInfo
            val distance =
                when {
                    pointerY < info.viewportStartOffset + edge ->
                        (pointerY - info.viewportStartOffset - edge).coerceAtLeast(-edge)
                    pointerY > info.viewportEndOffset - edge ->
                        (pointerY - info.viewportEndOffset + edge).coerceAtMost(edge)
                    else -> 0f
                }
            if (distance != 0f) list.scrollBy(distance / edge * maxScrollPerSecond * elapsed)
            val current = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == dragged }
            val center = top + height / 2f
            val target =
                list.layoutInfo.visibleItemsInfo.firstOrNull {
                    it.key != dragged && center >= it.offset && center <= it.offset + it.size
                }
            if (
                current != null &&
                    target != null &&
                    (target.index > current.index && center > target.offset + target.size / 2f ||
                        target.index < current.index && center < target.offset + target.size / 2f)
            ) {
                move(rows.indexOf(dragged), rows.indexOf(target.key as String))
            }
        }
    }
    LazyColumn(
        state = list,
        modifier = Modifier.fillMaxSize(),
        userScrollEnabled = dragged == null,
        contentPadding = PaddingValues(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        items(rows, key = { it }) { name ->
            val active = name == dragged
            TeachingBuildingCard(
                name,
                Modifier.pointerInput(name) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = { position ->
                                list.layoutInfo.visibleItemsInfo
                                    .firstOrNull { it.key == name }
                                    ?.let {
                                        original = rows.toList()
                                        dragged = name
                                        top = it.offset.toFloat()
                                        height = it.size
                                        pointerY = it.offset + position.y
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    }
                            },
                            onDrag = { change, delta ->
                                if (dragged == name) {
                                    change.consume()
                                    top += delta.y
                                    pointerY += delta.y
                                }
                            },
                            onDragEnd = { finish() },
                            onDragCancel = { finish() },
                        )
                    }
                    .zIndex(if (active) 1f else 0f)
                    .graphicsLayer {
                        if (active) {
                            translationY =
                                top -
                                    (list.layoutInfo.visibleItemsInfo
                                        .firstOrNull { it.key == name }
                                        ?.offset ?: top.toInt())
                            scaleX = 1.02f
                            scaleY = 1.02f
                        }
                    }
                    .semantics {
                        customActions = buildList {
                            val index = rows.indexOf(name)
                            if (index > 0)
                                add(
                                    CustomAccessibilityAction("上移") {
                                        move(index, index - 1)
                                        save(rows.toList())
                                        true
                                    }
                                )
                            if (index < rows.lastIndex)
                                add(
                                    CustomAccessibilityAction("下移") {
                                        move(index, index + 1)
                                        save(rows.toList())
                                        true
                                    }
                                )
                        }
                    },
                dragging = active,
                open = { if (dragged == null) open(name) },
            )
        }
    }
}
