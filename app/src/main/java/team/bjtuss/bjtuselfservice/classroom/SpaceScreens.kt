@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package team.bjtuss.bjtuselfservice.classroom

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
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import team.bjtuss.bjtuselfservice.utils.ClassroomPlanner
import team.bjtuss.bjtuselfservice.utils.PlannerResult
import team.bjtuss.bjtuselfservice.utils.PlannerRoom
import team.bjtuss.bjtuselfservice.viewmodel.ClassroomViewModel

@Composable
fun SpaceBuildingScreen(open: (Int) -> Unit) {
    val model: SpaceViewModel = viewModel()
    val state by model.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val preferences = remember { ClassroomPreferences(context) }
    val last by preferences.lastBuilding.collectAsStateWithLifecycle(initialValue = null)
    val favoriteBuildings by
        preferences.favoriteBuildings.collectAsStateWithLifecycle(initialValue = emptySet())
    var onlyFavorites by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            try {
                model.loadBuildings()
                awaitCancellation()
            } finally {
                model.pause()
            }
        }
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { PageTitle("教室空间", "找一间合适的教室，让时间安静下来。", state.loading) { model.loadBuildings() } }
        item {
            Text(
                "人数观测 · 学校课表 · 历史趋势",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (state.error != null) item { Notice(state.error!!) { model.loadBuildings() } }
        if (state.offline) item { Notice("离线目录 · 缓存于 ${stampMillis(state.savedAt)}") }
        item {
            FilterChip(onlyFavorites, { onlyFavorites = !onlyFavorites }, label = { Text("收藏楼栋") })
        }
        if (state.buildings.isEmpty() && !state.loading) item { Notice("暂无教学楼目录，刷新后重试。") }
        items(
            state.buildings
                .filter { it.roomCount > 0 && (!onlyFavorites || it.id in favoriteBuildings) }
                .sortedByDescending { it.id == last },
            key = { it.id },
        ) { building ->
            ElevatedCard(
                onClick = {
                    scope.launch { preferences.visited(building.id) }
                    open(building.id)
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
            ) {
                Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Default.Apartment,
                        null,
                        Modifier.size(32.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            building.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            "${building.roomCount} 间教室${if (building.id == last) " · 最近访问" else ""}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(
                        onClick = { scope.launch { preferences.favoriteBuilding(building.id) } }
                    ) {
                        Icon(
                            if (building.id in favoriteBuildings) Icons.Default.Star
                            else Icons.Default.StarBorder,
                            "收藏楼栋",
                        )
                    }
                    Icon(Icons.Default.ChevronRight, "进入教学楼")
                }
            }
        }
    }
}

@Composable
fun SpaceRoomsScreen(buildingId: Int, schoolViewModel: ClassroomViewModel) {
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
    var showAdvanced by rememberSaveable { mutableStateOf(false) }
    var sort by rememberSaveable { mutableStateOf("教室名") }
    var slots by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var roomId by rememberSaveable { mutableStateOf<Int?>(null) }
    var heatmap by remember { mutableStateOf(false) }
    var plan by remember { mutableStateOf<PlannerResult?>(null) }
    var tick by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(buildingId) { model.selectBuilding(buildingId) }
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
                when (sort) {
                    "人数" ->
                        rows.sortedWith(
                            compareBy<Classroom> {
                                    state.offline ||
                                        it.occupancy?.quality != "valid" ||
                                        it.occupancy?.stale != false
                                }
                                .thenBy { it.occupancy?.count ?: Int.MAX_VALUE }
                                .thenBy { it.name }
                        )
                    "占用率" ->
                        rows.sortedWith(
                            compareBy<Classroom> {
                                    state.offline ||
                                        it.occupancy?.quality != "valid" ||
                                        it.occupancy?.stale != false
                                }
                                .thenBy { it.occupancy?.occupancy ?: Double.MAX_VALUE }
                                .thenBy { it.name }
                        )
                    else -> rows.sortedBy { it.name }
                }
            }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            PageTitle(
                state.rooms.firstOrNull()?.buildingName ?: "教室空间",
                "人数与课表独立，点击教室查看详情。",
                state.loading,
            ) {
                model.refresh()
            }
        }
        item {
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AssistChip(
                    onClick = { heatmap = true },
                    enabled = "history" in state.capabilities,
                    label = { Text("七天热力图") },
                    leadingIcon = { Icon(Icons.Default.GridOn, null, Modifier.size(18.dp)) },
                )
                AssistChip(
                    onClick = {
                        showAdvanced = true
                        plan =
                            ClassroomPlanner.plan(
                                state.rooms
                                    .filter { floor == null || it.floor == floor }
                                    .map { PlannerRoom(it.name, it.capacity, it.floor) },
                                state.rooms
                                    .mapNotNull { room ->
                                        matchSchoolSlots(room, state.rooms, usableSchool)?.let {
                                            room.name to it
                                        }
                                    }
                                    .toMap(),
                                slots.toList(),
                                minCapacity.toIntOrNull() ?: 0,
                            )
                    },
                    label = { Text("少爬楼规划") },
                )
                AssistChip(
                    onClick = { showAdvanced = !showAdvanced },
                    label = { Text(if (showAdvanced) "收起筛选" else "更多筛选") },
                    leadingIcon = { Icon(Icons.Default.Tune, null, Modifier.size(18.dp)) },
                )
                if (unlocked)
                    AssistChip(
                        onClick = { scope.launch { preferences.unlock(false) } },
                        label = { Text("隐藏画面入口") },
                    )
            }
        }
        if (state.error != null) item { Notice(state.error!!) { model.refresh() } }
        if (state.offline)
            item { Notice("正在显示离线缓存 · ${stampMillis(state.savedAt)}\n缓存人数不作为当前人数筛选依据。") }
        if (!schoolUsable)
            item { Notice("课表暂不可用，空闲筛选与规划暂停。") { schoolViewModel.refreshClassroomMap() } }
        item {
            OutlinedTextField(
                query,
                { query = it },
                label = { Text("搜索本楼教室") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                leadingIcon = { Icon(Icons.Default.Search, null) },
            )
        }
        item {
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(favoriteOnly, { favoriteOnly = !favoriteOnly }, label = { Text("收藏") })
                FilterChip(
                    freeOnly,
                    { freeOnly = !freeOnly },
                    label = { Text("当前节次空闲") },
                    enabled = freeOnly || schoolUsable && currentSlot >= 0,
                )
                if (showAdvanced) {
                    FilterChip(floor == null, { floor = null }, label = { Text("全部楼层") })
                    state.rooms
                        .mapNotNull { it.floor }
                        .distinct()
                        .sorted()
                        .forEach { value ->
                            FilterChip(
                                floor == value,
                                { floor = value },
                                label = { Text("$value 层") },
                            )
                        }
                }
            }
        }
        if (showAdvanced) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        minCapacity,
                        { minCapacity = it.filter(Char::isDigit).take(4) },
                        label = { Text("容量至少") },
                        modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                    )
                    OutlinedTextField(
                        maxPeople,
                        { maxPeople = it.filter(Char::isDigit).take(4) },
                        label = { Text("观测人数至多") },
                        modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                    )
                }
            }
            item {
                Text("选择需要空闲的节次（也用于规划）", style = MaterialTheme.typography.labelMedium)
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    repeat(7) { index ->
                        FilterChip(
                            index in slots,
                            { slots = if (index in slots) slots - index else slots + index },
                            label = { Text("第 ${index + 1} 节") },
                            enabled = index in slots || schoolUsable,
                        )
                    }
                }
            }
            item {
                TextButton(
                    onClick = {
                        floor = null
                        minCapacity = ""
                        maxPeople = ""
                        slots = emptySet()
                        freeOnly = false
                        favoriteOnly = false
                    }
                ) {
                    Text("重置筛选")
                }
            }
        }
        item {
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("${visible.size} 间", style = MaterialTheme.typography.labelMedium)
                listOf("教室名", "人数", "占用率").forEach { option ->
                    FilterChip(sort == option, { sort = option }, label = { Text(option) })
                }
            }
        }
        if (visible.isEmpty() && !state.loading) item { Notice("没有符合条件的教室。未知课表和未知人数不会被当成空闲或零人。") }
        items(visible, key = { it.id }) { room ->
            RoomCard(
                room,
                state.offline,
                matchSchoolSlots(room, state.rooms, usableSchool),
                currentSlot,
                room.id in favorites,
                favoriteAction = { scope.launch { preferences.favorite(room.id) } },
                open = { roomId = room.id },
            )
        }
    }
    if (selected != null)
        RoomDetail(
            selected,
            state.offline,
            matchSchoolSlots(selected, state.rooms, usableSchool),
            unlocked && "live" in state.capabilities,
            "history" in state.capabilities,
            onClose = { roomId = null },
        )
    if (heatmap) HeatmapDialog(buildingId) { heatmap = false }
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
private fun RoomCard(
    room: Classroom,
    offline: Boolean,
    school: List<Int>?,
    slot: Int,
    favorite: Boolean,
    favoriteAction: (() -> Unit)? = null,
    open: () -> Unit,
) {
    RoomCardContent(room, offline, school, slot, favorite, favoriteAction ?: {}, open)
}

@Composable
private fun RoomCardContent(
    room: Classroom,
    offline: Boolean,
    school: List<Int>?,
    slot: Int,
    favorite: Boolean,
    favoriteAction: () -> Unit,
    open: () -> Unit,
) {
    ElevatedCard(
        onClick = open,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        room.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        "${room.floor?.let { "$it 层" } ?: "楼层未知"} · 容量 ${room.capacity}",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                IconButton(onClick = favoriteAction) {
                    Icon(
                        if (favorite) Icons.Default.Star else Icons.Default.StarBorder,
                        if (favorite) "取消收藏" else "收藏",
                    )
                }
            }
            Text(
                "${room.occupancy?.count?.toString() ?: "—"} / ${room.capacity} 人",
                style = MaterialTheme.typography.headlineSmall,
            )
            Text(
                (if (offline) "离线缓存 · " else "") + observationLabel(room.occupancy),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                "观测于 ${stamp(room.occupancy?.observedAt)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                when (school?.getOrNull(slot)) {
                    0 -> "当前节次：课表空闲"
                    null,
                    -1 -> if (slot < 0) "当前不在课表节次内" else "当前节次：课表未知"
                    else -> "当前节次：课表占用"
                },
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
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
                        Text(room.buildingName, style = MaterialTheme.typography.bodySmall)
                    }
                    IconButton(onClick = onClose) { Icon(Icons.Default.Close, "关闭教室详情") }
                }
                ScrollableTabRow(tab, edgePadding = 16.dp) {
                    tabs.forEachIndexed { index, title ->
                        Tab(tab == index, { tab = index }, text = { Text(title) })
                    }
                }
                when (tabs[tab]) {
                    "概况" ->
                        LazyColumn(
                            contentPadding = PaddingValues(20.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            item {
                                Text(
                                    room.occupancy?.count?.toString() ?: "—",
                                    fontSize = 64.sp,
                                    fontWeight = FontWeight.Light,
                                )
                                Text("最近观测人数 / 标定容量 ${room.capacity}")
                            }
                            item {
                                Notice(
                                    (if (offline) "离线缓存 · " else "") +
                                        observationLabel(room.occupancy)
                                )
                            }
                            item {
                                Text(
                                    "观测时间  ${stamp(room.occupancy?.observedAt)}\n最近尝试  ${stamp(room.occupancy?.attemptedAt)}\n楼层  ${room.floor?.toString() ?: "未知"}"
                                )
                            }
                            item {
                                Text("学校课表", style = MaterialTheme.typography.titleMedium)
                                Text("${school?.let { "节次状态独立于人数观测" } ?: "暂无可信课表，不能推定空闲"}")
                            }
                            item {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    repeat(7) { index ->
                                        Text(
                                            "第 ${index + 1} 节    " +
                                                when (school?.getOrNull(index)) {
                                                    0 -> "空闲"
                                                    null,
                                                    -1 -> "未知"
                                                    else -> "占用"
                                                }
                                        )
                                    }
                                }
                            }
                            item {
                                Text(
                                    "人数为模型估算；刷新只读取已采集结果。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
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
