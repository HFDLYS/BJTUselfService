package team.bjtuss.bjtuselfservice.classroom

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

internal val schoolZone: ZoneId = ZoneId.of("Asia/Shanghai")

fun schoolWeekStart(now: Long): String =
    Instant.ofEpochMilli(now)
        .atZone(schoolZone)
        .toLocalDate()
        .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        .toString()

/** Seven days x seven periods, in Monday-first order. Only school availability is cached. */
data class SchoolWeek(
    val weekStart: String,
    val academicWeek: Int,
    val fetchedAt: Long,
    val rooms: Map<String, List<Int>>,
) {
    init {
        require(LocalDate.parse(weekStart).dayOfWeek == DayOfWeek.MONDAY)
        require(academicWeek in 1..60 && fetchedAt > 0 && rooms.isNotEmpty())
        require(schoolWeekStart(fetchedAt) == weekStart)
        require(
            rooms.all { (name, values) ->
                name.isNotBlank() && values.size == 49 && values.all { it in -1..5 }
            }
        )
    }

    fun isCurrent(now: Long): Boolean =
        weekStart == schoolWeekStart(now) && fetchedAt <= now + 60_000

    fun forToday(now: Long): MutableMap<String, List<Int>> {
        if (!isCurrent(now)) return mutableMapOf()
        val day = Instant.ofEpochMilli(now).atZone(schoolZone).dayOfWeek.value - 1
        return rooms
            .mapValues { (_, values) -> values.subList(day * 7, day * 7 + 7).toList() }
            .toMutableMap()
            .also { it["nowWeek"] = listOf(academicWeek) }
    }
}
