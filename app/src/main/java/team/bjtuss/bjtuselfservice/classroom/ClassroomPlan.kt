@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package team.bjtuss.bjtuselfservice.classroom

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import team.bjtuss.bjtuselfservice.utils.ClassroomPlanner
import team.bjtuss.bjtuselfservice.utils.PlannerResult
import team.bjtuss.bjtuselfservice.utils.PlannerRoom
import team.bjtuss.bjtuselfservice.utils.PlannerStep

/** Only adjacent stays in the same room are merged; return visits remain separate stops. */
internal fun groupPlannerSteps(steps: List<PlannerStep>): List<List<PlannerStep>> {
    val groups = mutableListOf<MutableList<PlannerStep>>()
    steps.forEach { step ->
        val last = groups.lastOrNull()
        if (last?.last()?.room == step.room) last.add(step) else groups.add(mutableListOf(step))
    }
    return groups
}

@Composable
internal fun ClassroomPlanDialog(
    buildingName: String,
    rooms: List<Classroom>,
    schoolSlots: Map<Int, List<Int>?>,
    onClose: () -> Unit,
    openRoom: (Int) -> Unit,
) {
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            ClassroomPlanContent(buildingName, rooms, schoolSlots, onClose, openRoom)
        }
    }
}

@Composable
internal fun ClassroomPlanContent(
    buildingName: String,
    rooms: List<Classroom>,
    schoolSlots: Map<Int, List<Int>?>,
    onClose: () -> Unit,
    openRoom: (Int) -> Unit,
) {
    var slots by rememberSaveable(buildingName) { mutableStateOf(emptyList<Int>()) }
    // null means all floors, including any floors received in a later directory refresh.
    var floors by rememberSaveable(buildingName) { mutableStateOf<List<Int>?>(null) }
    val availableFloors = rooms.mapNotNull { it.floor }.distinct().sorted()
    val result =
        remember(rooms, schoolSlots, slots, floors) {
            if (slots.isEmpty()) null
            else
                ClassroomPlanner.plan(
                    rooms
                        .filter { floors == null || it.floor in floors.orEmpty() }
                        .map { PlannerRoom(it.name, it.capacity, it.floor) },
                    rooms
                        .mapNotNull { room -> schoolSlots[room.id]?.let { room.name to it } }
                        .toMap(),
                    slots,
                )
        }
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(end = 20.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回教室列表") }
            Column {
                Text(
                    "教室规划",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    buildingName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Column {
                    Text("节次", style = MaterialTheme.typography.titleSmall)
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        repeat(7) { slot ->
                            FilterChip(
                                selected = slot in slots,
                                onClick = {
                                    slots = if (slot in slots) slots - slot else slots + slot
                                },
                                label = {
                                    Box(
                                        Modifier.fillMaxWidth(),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text("${slot + 1}")
                                    }
                                },
                                modifier =
                                    Modifier.weight(1f).semantics {
                                        contentDescription = "第${slot + 1}节"
                                    },
                            )
                        }
                    }
                }
            }
            item {
                Column {
                    Text("楼层", style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(floors == null, { floors = null }, label = { Text("全部") })
                        availableFloors.forEach { floor ->
                            FilterChip(
                                selected = floor in floors.orEmpty(),
                                onClick = {
                                    val selected = floors.orEmpty()
                                    val next =
                                        if (floor in selected) selected - floor
                                        else selected + floor
                                    floors =
                                        if (
                                            next.isEmpty() ||
                                                next.toSet() == availableFloors.toSet()
                                        )
                                            null
                                        else next
                                },
                                label = { Text("$floor 层") },
                            )
                        }
                    }
                }
            }
            item { HorizontalDivider(Modifier.padding(vertical = 4.dp)) }
            when {
                slots.isEmpty() -> item { PlanMessage("选择节次") }
                result is PlannerResult.Failure ->
                    item { PlanMessage(result.reason.replace("满足容量要求的", "")) }
                result is PlannerResult.Success -> {
                    item {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "${slots.size} 节",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                "共爬 ${result.floorChanges} 层",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    itemsIndexed(groupPlannerSteps(result.steps)) { _, steps ->
                        val room = rooms.first { it.name == steps.first().room }
                        Card(
                            onClick = { openRoom(room.id) },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(24.dp),
                            colors =
                                CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                                ),
                        ) {
                            Column(
                                Modifier.padding(20.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            room.name,
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.Bold,
                                        )
                                        Text(
                                            "${room.floor} 层 · 容量 ${room.capacity} 人",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Icon(
                                        Icons.Default.ChevronRight,
                                        "查看 ${room.name} 详情",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    steps.forEach { step ->
                                        Row(
                                            Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Text(
                                                "第 ${step.slot + 1} 节",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.primary,
                                            )
                                            Text(
                                                schoolSlotLabels[step.slot].substringAfter(" "),
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlanMessage(message: String) {
    Text(
        message,
        Modifier.fillMaxWidth().padding(vertical = 16.dp),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
