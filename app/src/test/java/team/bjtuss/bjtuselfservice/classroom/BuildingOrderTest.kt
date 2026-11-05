package team.bjtuss.bjtuselfservice.classroom

import org.junit.Assert.assertEquals
import org.junit.Test

class BuildingOrderTest {
    @Test
    fun initialOrderMatchesRequestedBuildingSequence() {
        assertEquals(
            listOf("SY", "SX", "SD", "YF", "D1", "8", "Z", "17", "9", "D2", "5"),
            resolveBuildingOrder(emptyList()).map(::buildingAbbreviation),
        )
    }

    @Test
    fun preservesCustomOrderWhileRemovingUnknownAndDuplicateEntries() {
        val saved = listOf("机械楼", "思源东楼", "removed building", "机械楼")
        val expected = listOf("机械楼", "思源东楼") + buildingOrder.filter { it !in saved }
        assertEquals(expected, resolveBuildingOrder(saved))
        assertEquals(buildingOrder.reversed(), resolveBuildingOrder(buildingOrder.reversed()))
    }
}
