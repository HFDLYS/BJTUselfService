@file:OptIn(
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
)

package team.bjtuss.bjtuselfservice.classroom

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

@Composable
internal fun usageColor(usage: SchoolUsage): Color =
    usage.argb?.let { Color(it) } ?: MaterialTheme.colorScheme.surfaceVariant

@Composable
internal fun TeachingBuildingsHeader() {
    ElevatedCard(
        modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
        colors =
            CardDefaults.elevatedCardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant
            ),
    ) {
        Box(Modifier.padding(16.dp), contentAlignment = Alignment.Center) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Default.Apartment,
                    null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(34.dp),
                )
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(
                        "教学楼",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        "查看实时人数、当前空闲与智能规划",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
internal fun TeachingBuildingCard(
    buildingName: String,
    modifier: Modifier = Modifier,
    dragging: Boolean = false,
    open: () -> Unit,
) {
    ElevatedCard(
        modifier = modifier.fillMaxWidth().clickable(onClick = open),
        colors =
            CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation =
            CardDefaults.elevatedCardElevation(defaultElevation = if (dragging) 8.dp else 1.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(42.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    buildingAbbreviation(buildingName),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    buildingName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun ClassroomSummaryCard(
    buildingName: String,
    observedAt: String?,
    now: String,
    currentSlot: Int,
    freeCount: Int?,
    allSelected: Boolean,
    freeOnly: Boolean,
    selectedSlotCount: Int,
    reset: () -> Unit,
    toggleFree: () -> Unit,
    filter: () -> Unit,
    plan: () -> Unit,
    refresh: () -> Unit,
) {
    ElevatedCard(
        modifier = Modifier.fillMaxWidth().combinedClickable(onClick = refresh),
        colors =
            CardDefaults.elevatedCardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant
            ),
    ) {
        Text(
            buildingName,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(vertical = 1.dp),
        )
        Text(
            "数据时间 ${fullStamp(observedAt)}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        )
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AssistChip(onClick = {}, label = { Text("现在 $now") })
            AssistChip(onClick = {}, label = { Text(slotLabel(currentSlot)) })
            AssistChip(
                onClick = {},
                label = {
                    Text(freeCount?.let { "当前空闲 $it 间" } ?: if (currentSlot < 0) "课间" else "空闲情况未知")
                },
            )
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(allSelected, reset, label = { Text("全部") })
            FilterChip(freeOnly, toggleFree, label = { Text("当前空闲") })
            AssistChip(
                onClick = filter,
                label = { Text(if (selectedSlotCount == 0) "筛选" else "已选 $selectedSlotCount 节") },
                leadingIcon = { Icon(Icons.Default.Tune, null, Modifier.size(18.dp)) },
            )
            AssistChip(
                onClick = plan,
                label = { Text("规划") },
                leadingIcon = { Icon(Icons.Default.AutoAwesome, null, Modifier.size(18.dp)) },
            )
        }
        SchoolLegend(Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp))
    }
}

@Composable
internal fun SchoolLegend(modifier: Modifier = Modifier) {
    FlowRow(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        SchoolUsage.entries.forEach { usage ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(9.dp)
                        .clip(CircleShape)
                        .background(usageColor(usage))
                        .then(
                            if (usage == SchoolUsage.UNKNOWN)
                                Modifier.border(
                                    1.dp,
                                    MaterialTheme.colorScheme.outline,
                                    CircleShape,
                                )
                            else Modifier
                        )
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    usage.title,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
internal fun ClassroomDisplayCard(
    room: Classroom,
    offline: Boolean,
    school: List<Int>?,
    currentSlot: Int,
    isFavorite: Boolean = false,
    open: () -> Unit,
    favorite: () -> Unit,
) {
    val usage = SchoolUsage.from(school?.getOrNull(currentSlot))
    val statusLabel =
        when {
            currentSlot < 0 -> "课间"
            usage == SchoolUsage.FREE -> "当前空闲"
            usage == SchoolUsage.UNKNOWN -> "课表未知"
            else -> usage.title
        }
    val tint =
        if (currentSlot < 0 || usage == SchoolUsage.UNKNOWN)
            MaterialTheme.colorScheme.onSurfaceVariant
        else usageColor(usage)
    val count = room.occupancy?.count
    val ratio = if (count != null && room.capacity > 0) count.toFloat() / room.capacity else null
    ElevatedCard(
        modifier =
            Modifier.fillMaxWidth()
                .combinedClickable(
                    onClick = open,
                    onLongClick = favorite,
                    onLongClickLabel = "收藏或取消收藏教室",
                )
                .padding(vertical = 4.dp)
                .then(
                    if (isFavorite)
                        Modifier.border(
                            2.dp,
                            MaterialTheme.colorScheme.primary,
                            MaterialTheme.shapes.large,
                        )
                    else Modifier
                ),
        shape = MaterialTheme.shapes.large,
        colors =
            CardDefaults.elevatedCardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            ),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = 1.dp),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        room.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        "${room.floor?.let { "$it 层" } ?: "楼层未知"} · 容量 ${room.capacity} 人",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Surface(shape = RoundedCornerShape(12.dp), color = tint.copy(alpha = 0.12f)) {
                    Text(
                        statusLabel,
                        Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = tint,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (count != null)
                        "观测使用 $count/${room.capacity} · ${shortStamp(room.occupancy?.observedAt)}"
                    else "无法读取本教室人数",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    slotLabel(currentSlot),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (ratio != null)
                LinearProgressIndicator(
                    progress = { ratio.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    color =
                        when {
                            offline ||
                                room.occupancy?.quality != "valid" ||
                                room.occupancy?.stale != false -> MaterialTheme.colorScheme.outline
                            ratio >= 1f -> Color(0xFFEA4335)
                            ratio >= .8f -> Color(0xFFF9AB00)
                            else -> Color(0xFF34A853)
                        },
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                )
            if (
                offline ||
                    room.occupancy?.quality != "valid" ||
                    room.occupancy?.stale != false ||
                    count == null ||
                    count >= room.capacity
            ) {
                Text(
                    (if (offline) "离线缓存 · " else "") + observationLabel(room.occupancy),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                repeat(7) { index ->
                    val periodUsage = SchoolUsage.from(school?.getOrNull(index))
                    val background = usageColor(periodUsage)
                    Box(
                        Modifier.size(24.dp)
                            .clip(CircleShape)
                            .background(background)
                            .border(
                                if (currentSlot == index) 2.dp else 0.dp,
                                if (currentSlot == index) MaterialTheme.colorScheme.error
                                else Color.Transparent,
                                CircleShape,
                            )
                            .semantics {
                                contentDescription = "第${index + 1}节：${periodUsage.title}"
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "${index + 1}",
                            modifier = Modifier.clearAndSetSemantics {},
                            style = MaterialTheme.typography.labelSmall,
                            color = if (background.luminance() > .35f) Color.Black else Color.White,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }
        }
    }
}

private fun formatStamp(value: String?, pattern: String): String =
    try {
        if (value == null) "暂无观测"
        else
            java.time.format.DateTimeFormatter.ofPattern(pattern)
                .withZone(java.time.ZoneId.of("Asia/Shanghai"))
                .format(java.time.Instant.parse(value))
    } catch (_: Exception) {
        "时间未知"
    }

internal fun fullStamp(value: String?) = formatStamp(value, "yyyy-MM-dd HH:mm")

internal fun shortStamp(value: String?) = formatStamp(value, "HH:mm")
