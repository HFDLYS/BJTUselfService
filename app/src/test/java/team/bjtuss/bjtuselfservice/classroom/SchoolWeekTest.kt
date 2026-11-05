package team.bjtuss.bjtuselfservice.classroom

import java.time.Instant
import org.junit.Assert.*
import org.junit.Test

class SchoolWeekTest {
    private fun at(value: String) = Instant.parse(value).toEpochMilli()

    private val fetched = at("2026-11-02T00:00:00Z")
    private val week =
        SchoolWeek(
            "2026-11-02",
            9,
            fetched,
            mapOf("SX101" to List(49) { index -> (index / 7 + index % 7) % 7 - 1 }),
        )

    @Test
    fun projectsEachDayFromOneSnapshotIncludingTheWeekend() {
        for (day in 0..6) {
            val map = week.forToday(fetched + day * 86_400_000L)
            assertEquals(week.rooms["SX101"]!!.subList(day * 7, day * 7 + 7), map["SX101"])
            assertEquals(listOf(9), map["nowWeek"])
        }
    }

    @Test
    fun sundayToMondayUsesShanghaiBoundaryAndDoesNotReuseLastWeek() {
        assertTrue(week.isCurrent(at("2026-11-08T15:59:59Z")))
        assertFalse(week.isCurrent(at("2026-11-08T16:00:00Z")))
        assertTrue(week.forToday(at("2026-11-08T16:00:00Z")).isEmpty())
        assertEquals("2026-11-09", schoolWeekStart(at("2026-11-08T16:00:00Z")))
    }

    @Test
    fun yearBoundariesDoNotInvalidateAStillCurrentWeek() {
        val saved = at("2026-12-28T00:00:00Z")
        val winter = SchoolWeek("2026-12-28", 17, saved, mapOf("A" to List(49) { 0 }))
        assertTrue(winter.isCurrent(at("2027-01-02T12:00:00Z")))
        assertFalse(winter.isCurrent(at("2027-01-03T16:00:00Z")))
    }

    @Test
    fun unknownAndFreeRemainDistinctInDailyProjection() {
        val values = MutableList(49) { -1 }.apply { this[0] = 0 }
        val data = SchoolWeek("2026-11-02", 9, fetched, mapOf("A" to values)).forToday(fetched)
        assertEquals(listOf(0, -1, -1, -1, -1, -1, -1), data["A"])
    }

    @Test
    fun incompleteSnapshotsCannotBecomeValidCacheRecords() {
        for (values in listOf(emptyList(), List(7) { 0 }, List(49) { 99 })) {
            try {
                SchoolWeek("2026-11-02", 9, fetched, mapOf("A" to values))
                fail()
            } catch (_: IllegalArgumentException) {}
        }
    }
}
