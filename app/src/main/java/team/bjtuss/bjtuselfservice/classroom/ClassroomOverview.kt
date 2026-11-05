package team.bjtuss.bjtuselfservice.classroom

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

@Composable
internal fun ClassroomOverview(room: Classroom, offline: Boolean, school: List<Int>?) {
    val observation = room.occupancy
    val count = observation?.count
    val ratio = if (count != null && room.capacity > 0) count.toFloat() / room.capacity else null
    val label =
        when {
            offline -> "离线"
            observation?.quality == "collection_failed" -> "采集失败"
            count == null -> "暂无数据"
            observation.stale || observation.quality == "stale" -> "已过期"
            count > room.capacity -> "超容量"
            count == room.capacity -> "满员"
            else -> "有效"
        }
    val color =
        when {
            offline || count == null || observation?.stale != false ->
                MaterialTheme.colorScheme.outline
            observation.quality == "collection_failed" -> MaterialTheme.colorScheme.error
            ratio != null && ratio >= 1f -> Color(0xFFEA4335)
            ratio != null && ratio >= .8f -> Color(0xFFF9AB00)
            else -> Color(0xFF34A853)
        }
    val currentSlot = currentSchoolSlot()
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            ElevatedCard(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                colors =
                    CardDefaults.elevatedCardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    ),
                elevation = CardDefaults.elevatedCardElevation(defaultElevation = 1.dp),
            ) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "人数",
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.weight(1f),
                        )
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = color.copy(alpha = .12f),
                        ) {
                            Text(
                                label,
                                Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                style = MaterialTheme.typography.labelMedium,
                                color = color,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            count?.toString() ?: "—",
                            modifier = Modifier.alignByBaseline(),
                            style = MaterialTheme.typography.displayMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            "/ ${room.capacity} 人",
                            modifier = Modifier.alignByBaseline(),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (ratio != null)
                        LinearProgressIndicator(
                            progress = { ratio.coerceIn(0f, 1f) },
                            modifier =
                                Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                            color = color,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            observation?.observedAt?.let { "观测于 ${stamp(it)}" } ?: "暂无观测",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (ratio != null)
                            Text(
                                "${(ratio * 100).roundToInt()}%",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                    }
                    if (
                        observation?.attemptedAt != null &&
                            observation.attemptedAt != observation.observedAt
                    ) {
                        Text(
                            "最近尝试 ${stamp(observation.attemptedAt)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        item {
            ElevatedCard(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.large,
                colors =
                    CardDefaults.elevatedCardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                    ),
                elevation = CardDefaults.elevatedCardElevation(defaultElevation = 1.dp),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Row(
                        Modifier.fillMaxWidth().padding(bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "今日课表",
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            if (currentSlot < 0) "课间" else "第 ${currentSlot + 1} 节",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    repeat(7) { index ->
                        val usage = SchoolUsage.from(school?.getOrNull(index))
                        val statusColor =
                            if (usage == SchoolUsage.UNKNOWN)
                                MaterialTheme.colorScheme.onSurfaceVariant
                            else usageColor(usage)
                        Row(
                            Modifier.fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    if (index == currentSlot)
                                        MaterialTheme.colorScheme.primary.copy(alpha = .05f)
                                    else Color.Transparent
                                )
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "第 ${index + 1} 节",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.width(58.dp),
                            )
                            Text(
                                schoolSlotLabels[index].substringAfter(" "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = statusColor.copy(alpha = .12f),
                            ) {
                                Text(
                                    usage.title,
                                    Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = statusColor,
                                )
                            }
                        }
                        if (index < 6)
                            HorizontalDivider(
                                Modifier.padding(horizontal = 8.dp),
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .4f),
                            )
                    }
                }
            }
        }
    }
}
