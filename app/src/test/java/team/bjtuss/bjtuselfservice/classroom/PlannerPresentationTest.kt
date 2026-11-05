package team.bjtuss.bjtuselfservice.classroom

import org.junit.Assert.assertEquals
import org.junit.Test
import team.bjtuss.bjtuselfservice.utils.PlannerStep

class PlannerPresentationTest {
    @Test
    fun mergesAStayWithoutLosingSelectedPeriodsOrMergingReturnVisits() {
        val steps =
            listOf(
                PlannerStep(0, "A101", 1),
                PlannerStep(2, "A101", 1),
                PlannerStep(3, "B201", 2),
                PlannerStep(5, "A101", 1),
            )
        val groups = groupPlannerSteps(steps)
        assertEquals(
            listOf(listOf(0, 2), listOf(3), listOf(5)),
            groups.map { group -> group.map { it.slot } },
        )
        assertEquals(steps, groups.flatten())
        assertEquals(emptyList<List<PlannerStep>>(), groupPlannerSteps(emptyList()))
    }
}
