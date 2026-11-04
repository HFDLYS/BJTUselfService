package team.bjtuss.bjtuselfservice.classroom

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Only an unambiguous, complete alias match is usable for school availability. */
fun matchSchoolSlots(
    room: Classroom,
    rooms: List<Classroom>,
    school: Map<String, List<Int>>,
): List<Int>? {
    val aliases = room.scheduleAliases.distinct()
    if (aliases.isEmpty()) return null
    val matching = aliases.filter { school.containsKey(it) }
    if (matching.isEmpty()) return null
    if (matching.any { alias -> rooms.count { alias in it.scheduleAliases } != 1 }) return null
    val rows = matching.mapNotNull { school[it] }.distinct()
    return rows.singleOrNull()?.takeIf { it.isNotEmpty() }
}

fun availableForSlots(
    room: Classroom,
    rooms: List<Classroom>,
    school: Map<String, List<Int>>,
    slots: Set<Int>,
): Boolean {
    val values = matchSchoolSlots(room, rooms, school) ?: return false
    return slots.isNotEmpty() && slots.all { values.getOrNull(it) == 0 }
}

fun observationLabel(value: Occupancy?): String =
    when {
        value == null -> "暂无人数数据"
        value.quality == "collection_failed" ->
            if (value.count == null) "最近采集失败 · 尚无有效人数" else "最近采集失败 · 保留上次人数"
        value.count == null -> "暂无人数数据"
        value.stale || value.quality == "stale" -> "人数已过期"
        value.count > value.capacity -> "观测人数超过标定容量"
        value.count == value.capacity -> "观测满员"
        else -> "最近有效观测"
    }

fun stamp(value: String?): String =
    try {
        if (value == null) "暂无观测"
        else
            DateTimeFormatter.ofPattern("MM-dd HH:mm")
                .withZone(ZoneId.of("Asia/Shanghai"))
                .format(Instant.parse(value))
    } catch (_: Exception) {
        "时间未知"
    }

fun currentSchoolSlot(): Int {
    val time = java.time.LocalTime.now(ZoneId.of("Asia/Shanghai"))
    val minute = time.hour * 60 + time.minute
    val ranges =
        listOf(
            480 until 600,
            600 until 740,
            740 until 850,
            850 until 970,
            970 until 1090,
            1140 until 1260,
            1260 until 1320,
        )
    return ranges.indexOfFirst { minute in it }
}

fun isSchoolSnapshotCurrent(savedAt: Long?, now: Long): Boolean {
    if (savedAt == null || now - savedAt !in -60_000..1_800_000) return false
    val zone = ZoneId.of("Asia/Shanghai")
    return Instant.ofEpochMilli(savedAt).atZone(zone).toLocalDate() ==
        Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
}
