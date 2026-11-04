@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package team.bjtuss.bjtuselfservice.classroom

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import java.time.Instant
import java.time.ZoneId
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class HistoryExportState : ViewModel() {
    var pendingCsv by mutableStateOf<String?>(null)
}

@Composable
internal fun HistoryPanel(room: Classroom) {
    val exportState: HistoryExportState = viewModel(key = "history-export-${room.id}")
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val api = remember { ClassroomRepository.instance.api }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var window by remember(room.id) { mutableStateOf(HistoryWindow.DAY) }
    var metric by remember { mutableStateOf("人数") }
    var data by remember(room.id) { mutableStateOf<RoomHistory?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    var exporting by remember { mutableStateOf(false) }
    var exportNote by remember { mutableStateOf<String?>(null) }
    val save =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri
            ->
            val csv = exportState.pendingCsv
            exportState.pendingCsv = null
            if (uri != null && csv != null)
                scope.launch {
                    try {
                        withContext(Dispatchers.IO) {
                            requireNotNull(context.contentResolver.openOutputStream(uri)).use {
                                it.write(csv.toByteArray(Charsets.UTF_8))
                            }
                        }
                        exportNote = "CSV 已保存"
                    } catch (_: Exception) {
                        exportNote = "无法保存 CSV，请换一个位置重试"
                    }
                }
        }
    LaunchedEffect(room.id, window, retry, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            loading = true
            data = null
            error = null
            try {
                data = api.history(room.id, window)
            } catch (e: Exception) {
                error = e.displayMessage()
            } finally {
                loading = false
            }

            awaitCancellation()
        }
    }
    LazyColumn(
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HistoryWindow.entries.forEach { value ->
                    FilterChip(window == value, { window = value }, label = { Text(value.title) })
                }
            }
        }
        if (loading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        if (error != null) item { Notice(error!!) { retry++ } }
        data?.let { history ->
            item {
                Text(
                    "覆盖率 ${percent(history.coverage)} · 有效 ${history.validSamples} / 计划 ${history.expectedSamples}",
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    "更新于 ${stamp(history.updatedAt)} · 每 ${history.intervalMinutes} 分钟聚合",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            if (history.validSamples == 0) item { Notice("正在积累数据。当前时间范围内没有可信历史，缺失不会补零。") }
            else {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("人数", "占用率").forEach { value ->
                            FilterChip(metric == value, { metric = value }, label = { Text(value) })
                        }
                    }
                }
                item { TrendChart(history.points, metric == "占用率") }
            }
            item {
                Text(
                    "空白和断线表示缺样；零人是有效观测。峰值是此聚合区间内实际观测的最大人数。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            item {
                OutlinedButton(
                    enabled = !exporting,
                    onClick = {
                        scope.launch {
                            exporting = true
                            exportNote = null
                            try {
                                val targetWindow = window
                                exportState.pendingCsv = api.export(room.id, targetWindow)
                                save.launch("classroom-${room.id}-${targetWindow.wire}.csv")
                            } catch (e: Exception) {
                                exportNote = e.displayMessage()
                            } finally {
                                exporting = false
                            }
                        }
                    },
                ) {
                    Text(if (exporting) "准备导出…" else "保存当前趋势 CSV")
                }
            }
            exportNote?.let { note ->
                item { Text(note, style = MaterialTheme.typography.bodySmall) }
            }
        }
    }
}

/** Null samples deliberately break paths; isolated zero samples still draw a point. */
@Composable
internal fun TrendChart(points: List<HistoryPoint>, ratio: Boolean) {
    var selection by remember(points, ratio) { mutableIntStateOf(-1) }
    val color = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant
    val values = points.map { if (ratio) it.occupancy else it.count }
    val max = (values.filterNotNull().maxOrNull() ?: 1.0).coerceAtLeast(if (ratio) 100.0 else 1.0)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "${number(max)}${if (ratio) "%" else " 人"}",
            style = MaterialTheme.typography.labelSmall,
        )
        Canvas(
            Modifier.fillMaxWidth()
                .height(200.dp)
                .semantics { contentDescription = "${points.size} 个聚合区间，缺失区间断线；点击查看区间详情" }
                .pointerInput(points, ratio) {
                    detectTapGestures { tap ->
                        selection =
                            ((tap.x / size.width) * (points.size - 1))
                                .roundToInt()
                                .coerceIn(0, points.lastIndex)
                    }
                }
        ) {
            repeat(4) { row ->
                val y = size.height * row / 3f
                drawLine(grid, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
            }
            var previous: Offset? = null
            values.forEachIndexed { index, value ->
                if (value == null) previous = null
                else {
                    val current =
                        Offset(
                            index.toFloat() / (points.size - 1).coerceAtLeast(1) * size.width,
                            (1 - value / max).toFloat() * (size.height - 8.dp.toPx()) + 4.dp.toPx(),
                        )
                    previous?.let { drawLine(color, it, current, 2.dp.toPx()) }
                    drawCircle(color, if (selection == index) 5.dp.toPx() else 2.dp.toPx(), current)
                    previous = current
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(stamp(points.firstOrNull()?.start), style = MaterialTheme.typography.labelSmall)
            Text(stamp(points.lastOrNull()?.start), style = MaterialTheme.typography.labelSmall)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(onClick = { selection = (selection - 1).coerceAtLeast(0) }) { Text("上一区间") }
            TextButton(onClick = { selection = (selection + 1).coerceAtMost(points.lastIndex) }) {
                Text("下一区间")
            }
        }
        points.getOrNull(selection)?.let { point ->
            Notice(
                "${stamp(point.start)} — ${stamp(point.end)}\n" +
                    "平均人数 ${number(point.count)} · 峰值 ${point.peakCount?.toString() ?: "—"}\n" +
                    "占用率 ${percent(point.occupancy)} · 覆盖率 ${percent(point.coverage)}\n有效 ${point.validSamples} / 计划 ${point.expectedSamples}"
            )
        }
    }
}

@Composable
internal fun HeatmapDialog(buildingId: Int, close: () -> Unit) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var data by remember { mutableStateOf<Heatmap?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    var selected by remember { mutableStateOf<HistoryPoint?>(null) }
    LaunchedEffect(buildingId, retry, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            error = null
            data = null
            try {
                data = ClassroomRepository.instance.api.heatmap(buildingId)
            } catch (e: Exception) {
                error = e.displayMessage()
            }

            awaitCancellation()
        }
    }
    Dialog(
        onDismissRequest = close,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(Modifier.fillMaxSize()) {
            LazyColumn(
                Modifier.safeDrawingPadding(),
                contentPadding = PaddingValues(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "七天小时热力图",
                            style = MaterialTheme.typography.headlineSmall,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = close) { Icon(Icons.Default.Close, "关闭热力图") }
                    }
                }
                item {
                    Text(
                        "上海时间 · 颜色越深表示观测占用率越高。灰色为缺样，点击格子查看覆盖率。",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                error?.let { message -> item { Notice(message) { retry++ } } }
                if (data == null && error == null)
                    item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                data?.let { heatmap ->
                    item {
                        val days =
                            heatmap.points.groupBy {
                                Instant.parse(it.start)
                                    .atZone(ZoneId.of("Asia/Shanghai"))
                                    .toLocalDate()
                            }
                        Column(
                            Modifier.horizontalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row {
                                Text(
                                    "日期",
                                    Modifier.width(58.dp),
                                    style = MaterialTheme.typography.labelSmall,
                                )
                                repeat(24) {
                                    Text(
                                        if (it % 3 == 0) "$it" else "",
                                        Modifier.width(18.dp),
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                }
                            }
                            days.forEach { (date, points) ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        "${date.monthValue}/${date.dayOfMonth}",
                                        Modifier.width(58.dp),
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                    repeat(24) { hour ->
                                        val point =
                                            points.firstOrNull {
                                                Instant.parse(it.start)
                                                    .atZone(ZoneId.of("Asia/Shanghai"))
                                                    .hour == hour
                                            }
                                        val tint =
                                            point?.occupancy?.let {
                                                MaterialTheme.colorScheme.primary.copy(
                                                    alpha =
                                                        (0.12 + it.coerceIn(0.0, 100.0) / 100 * .88)
                                                            .toFloat()
                                                )
                                            } ?: MaterialTheme.colorScheme.surfaceVariant
                                        Box(
                                            Modifier.padding(1.dp)
                                                .size(16.dp)
                                                .background(tint, RoundedCornerShape(3.dp))
                                                .clickable(enabled = point != null) {
                                                    selected = point
                                                }
                                                .semantics {
                                                    contentDescription =
                                                        "$date $hour 时，占用率 ${percent(point?.occupancy)}，覆盖率 ${percent(point?.coverage)}"
                                                }
                                        )
                                    }
                                }
                            }
                        }
                    }
                    item {
                        Text(
                            "生成于 ${stamp(heatmap.generatedAt)}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    if (heatmap.points.none { it.validSamples > 0 })
                        item { Notice("正在积累数据，暂时没有可信的楼栋历史。") }
                }
                selected?.let { point ->
                    item {
                        Notice(
                            "${stamp(point.start)}\n占用率 ${percent(point.occupancy)} · 覆盖率 ${percent(point.coverage)}\n有效 ${point.validSamples} / 计划 ${point.expectedSamples}"
                        )
                    }
                }
            }
        }
    }
}

internal fun number(value: Double?): String =
    value?.let { String.format(java.util.Locale.ROOT, "%.1f", it) } ?: "—"

internal fun percent(value: Double?): String = value?.let { "${number(it)}%" } ?: "—"
