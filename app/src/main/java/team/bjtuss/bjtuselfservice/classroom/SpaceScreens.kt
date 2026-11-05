@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package team.bjtuss.bjtuselfservice.classroom

import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import team.bjtuss.bjtuselfservice.utils.ClassroomPlanner
import team.bjtuss.bjtuselfservice.utils.PlannerResult
import team.bjtuss.bjtuselfservice.utils.PlannerRoom
import team.bjtuss.bjtuselfservice.viewmodel.ClassroomViewModel

@Composable
fun SpaceBuildingScreen(open: (String) -> Unit) {
    Scaffold(Modifier.fillMaxSize()) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)) {
            TeachingBuildingsHeader()
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
                items(buildingOrder, key = { it }) { name ->
                    TeachingBuildingCard(name) { open(name) }
                }
            }
        }
    }
}

@Composable
fun SpaceRoomsScreen(buildingName: String, schoolViewModel: ClassroomViewModel) {
    SchoolScheduleSyncEffect(schoolViewModel)
    val model: SpaceViewModel = viewModel()
    val state by model.state.collectAsStateWithLifecycle()
    val school by schoolViewModel.classroomMap.collectAsStateWithLifecycle()
    val schoolUpdated by schoolViewModel.schoolUpdatedAt.collectAsStateWithLifecycle()
    val schoolFailed by schoolViewModel.schoolFailed.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val preferences = remember { ClassroomPreferences(context) }
    val favorites by preferences.favorites.collectAsStateWithLifecycle(initialValue = emptySet())
    val unlocked by preferences.unlocked.collectAsStateWithLifecycle(initialValue = false)
    val scope = rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }
    var favoriteOnly by rememberSaveable { mutableStateOf(false) }
    var freeOnly by rememberSaveable { mutableStateOf(false) }
    var floor by rememberSaveable { mutableStateOf<Int?>(null) }
    var minCapacity by rememberSaveable { mutableStateOf("") }
    var maxPeople by rememberSaveable { mutableStateOf("") }
    var showFilter by rememberSaveable { mutableStateOf(false) }
    var sort by rememberSaveable { mutableStateOf("教室名") }
    var descending by rememberSaveable { mutableStateOf(false) }
    var sortExpanded by remember { mutableStateOf(false) }
    var slots by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var roomId by rememberSaveable { mutableStateOf<Int?>(null) }
    var heatmap by remember { mutableStateOf(false) }
    var plan by remember { mutableStateOf<PlannerResult?>(null) }
    var tick by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(buildingName) { model.selectBuilding(buildingName) }
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            try {
                while (true) {
                    tick = System.currentTimeMillis()
                    model.refresh()
                    delay(30_000)
                }
            } finally {
                model.pause()
            }
        }
    }
    val schoolUsable =
        !schoolFailed &&
            isSchoolSnapshotCurrent(schoolUpdated, maxOf(tick, System.currentTimeMillis()))
    val usableSchool = if (schoolUsable) school else emptyMap()
    val currentSlot = currentSchoolSlot()
    val selected = state.rooms.firstOrNull { it.id == roomId }
    val matchingSlots =
        state.rooms.associate { it.id to matchSchoolSlots(it, state.rooms, usableSchool) }
    val freeCount =
        if (currentSlot >= 0 && matchingSlots.values.any { it != null })
            state.rooms.count { matchingSlots[it.id]?.getOrNull(currentSlot) == 0 }
        else null
    val visible =
        state.rooms
            .filter { room ->
                room.name.contains(query.trim(), ignoreCase = true) &&
                    (!favoriteOnly || room.id in favorites) &&
                    (floor == null || room.floor == floor) &&
                    room.capacity >= (minCapacity.toIntOrNull() ?: 0) &&
                    (!freeOnly ||
                        currentSlot >= 0 &&
                            availableForSlots(
                                room,
                                state.rooms,
                                usableSchool,
                                setOf(currentSlot),
                            )) &&
                    (slots.isEmpty() ||
                        availableForSlots(room, state.rooms, usableSchool, slots)) &&
                    (maxPeople.toIntOrNull()?.let { max ->
                        !state.offline &&
                            room.occupancy?.let {
                                it.count != null &&
                                    !it.stale &&
                                    it.quality == "valid" &&
                                    it.count <= max
                            } == true
                    } ?: true)
            }
            .let { rows ->
                val comparator =
                    when (sort) {
                        "人数" ->
                            compareBy<Classroom> { it.occupancy?.count ?: Int.MAX_VALUE }
                                .thenBy { it.name }
                        "占用率" ->
                            compareBy<Classroom> { it.occupancy?.occupancy ?: Double.MAX_VALUE }
                                .thenBy { it.name }
                        else -> compareBy { it.name }
                    }
                rows.sortedWith(if (descending) comparator.reversed() else comparator).let { ordered
                    ->
                    if (sort == "教室名") ordered
                    else
                        ordered.sortedBy {
                            state.offline ||
                                it.occupancy?.quality != "valid" ||
                                it.occupancy?.stale != false
                        }
                }
            }
    val allSelected =
        !freeOnly &&
            slots.isEmpty() &&
            minCapacity.isEmpty() &&
            maxPeople.isEmpty() &&
            floor == null &&
            query.isBlank() &&
            !favoriteOnly
    val resetFilters = {
        query = ""
        favoriteOnly = false
        freeOnly = false
        floor = null
        minCapacity = ""
        maxPeople = ""
        slots = emptySet<Int>()
    }
    Scaffold(Modifier.fillMaxSize()) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)) {
            ClassroomSummaryCard(
                buildingName,
                state.rooms.mapNotNull { it.occupancy?.observedAt }.maxOrNull(),
                java.time.Instant.ofEpochMilli(tick)
                    .atZone(java.time.ZoneId.of("Asia/Shanghai"))
                    .format(java.time.format.DateTimeFormatter.ofPattern("HH:mm")),
                currentSlot,
                freeCount,
                allSelected,
                freeOnly,
                slots.size,
                reset = resetFilters,
                toggleFree = {
                    freeOnly = !freeOnly
                    slots = emptySet()
                },
                filter = { showFilter = true },
                plan = {
                    plan =
                        ClassroomPlanner.plan(
                            state.rooms
                                .filter { floor == null || it.floor == floor }
                                .map { PlannerRoom(it.name, it.capacity, it.floor) },
                            state.rooms
                                .mapNotNull { room ->
                                    matchingSlots[room.id]?.let { room.name to it }
                                }
                                .toMap(),
                            slots.toList(),
                            minCapacity.toIntOrNull() ?: 0,
                        )
                },
                refresh = { model.refresh() },
            )
            Row(
                Modifier.fillMaxWidth().padding(8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box {
                    Button(onClick = { sortExpanded = true }) {
                        Text(sort, style = MaterialTheme.typography.bodyMedium)
                    }
                    DropdownMenu(sortExpanded, { sortExpanded = false }) {
                        listOf("教室名", "占用率", "人数").forEach { option ->
                            DropdownMenuItem(
                                text = { Text(option) },
                                onClick = {
                                    sort = option
                                    sortExpanded = false
                                },
                            )
                        }
                        HorizontalDivider()
                        if ("history" in state.capabilities)
                            DropdownMenuItem(
                                text = { Text("七天热力图") },
                                onClick = {
                                    sortExpanded = false
                                    heatmap = true
                                },
                            )
                        DropdownMenuItem(
                            text = { Text("刷新人数") },
                            onClick = {
                                sortExpanded = false
                                model.refresh()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("刷新学校课表") },
                            onClick = {
                                sortExpanded = false
                                schoolViewModel.refreshClassroomMap(force = true)
                            },
                        )
                    }
                }
                IconButton(onClick = { descending = !descending }) {
                    Icon(
                        if (descending) Icons.Default.ArrowUpward else Icons.Default.ArrowDownward,
                        "切换排序方向",
                    )
                }
            }
            if (state.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
                state.error?.let { message -> item { Notice(message) { model.refresh() } } }
                if (state.offline) item { Notice("离线缓存 · ${stampMillis(state.savedAt)}") }
                if (visible.isEmpty() && !state.loading) item { Notice("没有符合条件的教室，试试减少节次或降低容量要求") }
                items(visible, key = { it.id }) { room ->
                    ClassroomDisplayCard(
                        room,
                        state.offline,
                        matchingSlots[room.id],
                        currentSlot,
                        open = { roomId = room.id },
                        favorite = {
                            scope.launch {
                                preferences.favorite(room.id)
                                Toast.makeText(
                                        context,
                                        if (room.id in favorites) "已取消收藏" else "已收藏教室",
                                        Toast.LENGTH_SHORT,
                                    )
                                    .show()
                            }
                        },
                    )
                }
            }
        }
    }
    if (showFilter)
        ClassroomFilterDialog(
            state.rooms,
            query,
            favoriteOnly,
            floor,
            minCapacity,
            maxPeople,
            slots,
            close = { showFilter = false },
            apply = { q, f, level, capacity, count, periods ->
                query = q
                favoriteOnly = f
                floor = level
                minCapacity = capacity
                maxPeople = count
                slots = periods
                freeOnly = false
                showFilter = false
            },
        )
    if (selected != null)
        RoomDetail(
            selected,
            state.offline,
            matchingSlots[selected.id],
            unlocked && "live" in state.capabilities,
            "history" in state.capabilities,
            onClose = { roomId = null },
        )
    if (heatmap) HeatmapDialog(state.buildingId ?: -1) { heatmap = false }
    plan?.let { result ->
        AlertDialog(
            onDismissRequest = { plan = null },
            title = { Text("教室规划") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    when (result) {
                        is PlannerResult.Failure -> Text(result.reason)
                        is PlannerResult.Success -> {
                            Text("共爬 ${result.floorChanges} 层 · 依据学校课表")
                            result.steps.forEach {
                                Text("第 ${it.slot + 1} 节  ${it.room} · ${it.floor} 层")
                            }
                            Text(
                                "当前人数仅供参考，不预测未来占用。楼层未知的教室已排除。",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { plan = null }) { Text("完成") } },
        )
    }
}

@Composable
private fun ClassroomFilterDialog(
    rooms: List<Classroom>,
    query: String,
    favorites: Boolean,
    floor: Int?,
    capacity: String,
    people: String,
    slots: Set<Int>,
    close: () -> Unit,
    apply: (String, Boolean, Int?, String, String, Set<Int>) -> Unit,
) {
    var draftQuery by remember { mutableStateOf(query) }
    var draftFavorites by remember { mutableStateOf(favorites) }
    var draftFloor by remember { mutableStateOf(floor) }
    var draftCapacity by remember { mutableStateOf(capacity) }
    var draftPeople by remember { mutableStateOf(people) }
    var draftSlots by remember { mutableStateOf(slots) }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("筛选空闲教室") },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item { Text("选择节次（可多选，要求这些节次全部空闲）", style = MaterialTheme.typography.bodySmall) }
                item {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        repeat(7) { index ->
                            FilterChip(
                                index in draftSlots,
                                {
                                    draftSlots =
                                        if (index in draftSlots) draftSlots - index
                                        else draftSlots + index
                                },
                                label = {
                                    Text(
                                        "第${index + 1}节",
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                },
                            )
                        }
                    }
                }
                item {
                    OutlinedTextField(
                        draftCapacity,
                        { draftCapacity = it.filter(Char::isDigit).take(4) },
                        label = { Text("最小容量") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                item {
                    OutlinedTextField(
                        draftQuery,
                        { draftQuery = it },
                        label = { Text("教室名称") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                item {
                    OutlinedTextField(
                        draftPeople,
                        { draftPeople = it.filter(Char::isDigit).take(4) },
                        label = { Text("观测人数至多") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                item {
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        FilterChip(
                            draftFloor == null,
                            { draftFloor = null },
                            label = { Text("全部楼层") },
                        )
                        rooms
                            .mapNotNull { it.floor }
                            .distinct()
                            .sorted()
                            .forEach { level ->
                                FilterChip(
                                    draftFloor == level,
                                    { draftFloor = level },
                                    label = { Text("$level 层") },
                                )
                            }
                    }
                }
                item {
                    FilterChip(
                        draftFavorites,
                        { draftFavorites = !draftFavorites },
                        label = { Text("只看收藏") },
                    )
                }
                item {
                    Text(
                        "当前仅包含今天的课表数据",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    apply(
                        draftQuery,
                        draftFavorites,
                        draftFloor,
                        draftCapacity,
                        draftPeople,
                        draftSlots,
                    )
                }
            ) {
                Text("应用")
            }
        },
        dismissButton = { TextButton(onClick = close) { Text("取消") } },
    )
}

@Composable
private fun RoomDetail(
    room: Classroom,
    offline: Boolean,
    school: List<Int>?,
    live: Boolean,
    history: Boolean,
    onClose: () -> Unit,
) {
    var tab by rememberSaveable(room.id) { mutableIntStateOf(0) }
    val tabs =
        listOf("概况") +
            (if (history) listOf("趋势") else emptyList()) +
            (if (live) listOf("画面") else emptyList())
    if (tab >= tabs.size) tab = 0
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.safeDrawingPadding()) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 20.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            room.name,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            "${room.buildingName} · ${room.floor?.let { "$it 层" } ?: "楼层未知"}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    IconButton(onClick = onClose) { Icon(Icons.Default.Close, "关闭教室详情") }
                }
                TabRow(tab) {
                    tabs.forEachIndexed { index, title ->
                        Tab(tab == index, { tab = index }, text = { Text(title) })
                    }
                }
                when (tabs[tab]) {
                    "概况" -> ClassroomOverview(room, offline, school)
                    "趋势" -> HistoryPanel(room)
                    "画面" -> RoomPlayback(room.id)
                }
            }
        }
    }
}

@Composable
internal fun PageTitle(title: String, subtitle: String, loading: Boolean, refresh: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = refresh, enabled = !loading) {
            if (loading) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
            else Icon(Icons.Default.Refresh, "刷新")
        }
    }
}

@Composable
internal fun Notice(text: String, retry: (() -> Unit)? = null) {
    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            Text(text, style = MaterialTheme.typography.bodySmall)
            if (retry != null) TextButton(onClick = retry) { Text("重试") }
        }
    }
}

internal fun stampMillis(value: Long?): String =
    value?.let { stamp(java.time.Instant.ofEpochMilli(it).toString()) } ?: "未知"
