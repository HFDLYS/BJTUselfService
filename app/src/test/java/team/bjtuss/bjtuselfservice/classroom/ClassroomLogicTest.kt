package team.bjtuss.bjtuselfservice.classroom

import org.junit.Assert.*
import org.junit.Test
import team.bjtuss.bjtuselfservice.utils.*

class ClassroomLogicTest {
    private fun room(id: Int = 1, aliases: List<String> = listOf("八教8103"), floor: Int? = 1) =
        Classroom(id, "8103", 8, capacity = 60, floor = floor, scheduleAliases = aliases)

    @Test
    fun missingConflictingAndAmbiguousSchoolMappingsNeverBecomeFree() {
        val room = room()
        assertNull(matchSchoolSlots(room, listOf(room), emptyMap()))
        assertFalse(availableForSlots(room, listOf(room), emptyMap(), setOf(0)))
        assertFalse(availableForSlots(room, listOf(room), mapOf("八教8103" to listOf(-1)), setOf(0)))
        assertNull(matchSchoolSlots(room, listOf(room, room(2)), mapOf("八教8103" to listOf(0))))
        val conflicted = room(aliases = listOf("A", "B"))
        assertNull(
            matchSchoolSlots(
                conflicted,
                listOf(conflicted),
                mapOf("A" to listOf(0), "B" to listOf(1)),
            )
        )
        assertTrue(availableForSlots(room, listOf(room), mapOf("八教8103" to listOf(0)), setOf(0)))
    }

    @Test
    fun plannerUsesExplicitFloorAndExcludesUnknownFloor() {
        val rooms = listOf(PlannerRoom("8103", 60, 1), PlannerRoom("unknown", 100, null))
        val result =
            ClassroomPlanner.plan(
                rooms,
                mapOf("8103" to listOf(0, 0), "unknown" to listOf(0, 0)),
                listOf(0, 1),
            ) as PlannerResult.Success
        assertTrue(result.steps.all { it.room == "8103" && it.floor == 1 })
        assertTrue(
            ClassroomPlanner.plan(listOf(rooms.last()), mapOf("unknown" to listOf(0)), listOf(0))
                is PlannerResult.Failure
        )
    }

    @Test
    fun schoolSnapshotRemainsValidAcrossDaysButNotAcrossWeeks() {
        val beforeMidnight = java.time.Instant.parse("2026-11-04T15:59:00Z").toEpochMilli()
        val afterMidnight = java.time.Instant.parse("2026-11-04T16:01:00Z").toEpochMilli()
        assertTrue(isSchoolSnapshotCurrent(beforeMidnight, afterMidnight))
        assertTrue(isSchoolSnapshotCurrent(afterMidnight, afterMidnight + 60_000))
        assertTrue(isSchoolSnapshotCurrent(afterMidnight, afterMidnight + 1_800_001))
        assertFalse(
            isSchoolSnapshotCurrent(
                beforeMidnight,
                java.time.Instant.parse("2026-11-08T16:00:00Z").toEpochMilli(),
            )
        )
    }

    @Test
    fun zeroFullOverCapacityStaleAndFailureAreDistinct() {
        assertEquals("暂无人数数据", observationLabel(Occupancy()))
        assertEquals("最近采集失败 · 尚无有效人数", observationLabel(Occupancy(quality = "collection_failed")))
        assertEquals(
            "最近有效观测",
            observationLabel(Occupancy(count = 0, capacity = 60, stale = false, quality = "valid")),
        )
        assertEquals(
            "观测满员",
            observationLabel(Occupancy(count = 60, capacity = 60, stale = false, quality = "valid")),
        )
        assertEquals(
            "观测人数超过标定容量",
            observationLabel(Occupancy(count = 61, capacity = 60, stale = false, quality = "valid")),
        )
        assertEquals(
            "人数已过期",
            observationLabel(Occupancy(count = 3, capacity = 60, stale = true, quality = "stale")),
        )
        assertEquals(
            "最近采集失败 · 保留上次人数",
            observationLabel(
                Occupancy(count = 3, capacity = 60, stale = false, quality = "collection_failed")
            ),
        )
    }
}
