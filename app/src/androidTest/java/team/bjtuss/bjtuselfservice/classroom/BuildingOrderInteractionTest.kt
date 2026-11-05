package team.bjtuss.bjtuselfservice.classroom

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BuildingOrderInteractionTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun aLongDragReordersWithoutOpeningAndOrdinaryTapStillOpens() {
        val saved = mutableStateOf(buildingOrder)
        var opened: String? = null
        compose.setContent {
            MaterialTheme {
                Surface {
                    Box(Modifier.fillMaxWidth().height(420.dp)) {
                        ReorderableBuildingList(saved.value, { saved.value = it }, { opened = it })
                    }
                }
            }
        }
        val first = compose.onNodeWithText("思源楼")
        first.performTouchInput { down(center) }
        compose.mainClock.autoAdvance = false
        compose.mainClock.advanceTimeBy(700)
        first.performTouchInput {
            advanceEventTime(700)
            moveBy(Offset(0f, 300f))
        }
        compose.mainClock.advanceTimeBy(100)
        first.performTouchInput { up() }
        compose.mainClock.autoAdvance = true
        compose.runOnIdle {
            assertNotEquals(buildingOrder, saved.value)
            assertEquals(buildingOrder.toSet(), saved.value.toSet())
            assertNull(opened)
        }
        compose.onNodeWithText("思源西楼").performClick()
        compose.runOnIdle { assertEquals("思源西楼", opened) }
        compose.onNodeWithText("实时人数 / 空闲节次 / 智能规划").assertDoesNotExist()
        compose.onNodeWithText("恢复默认").assertDoesNotExist()
    }

    @Test
    fun holdingAtBottomScrollsToOffscreenBuildings() {
        val saved = mutableStateOf(buildingOrder)
        compose.setContent {
            MaterialTheme {
                Surface {
                    Box(Modifier.fillMaxWidth().height(420.dp)) {
                        ReorderableBuildingList(saved.value, { saved.value = it }, {})
                    }
                }
            }
        }
        val first = compose.onNodeWithText("思源楼")
        val root = compose.onRoot()
        val rootBounds = root.fetchSemanticsNode().boundsInRoot
        val firstBounds = first.fetchSemanticsNode().boundsInRoot
        root.performTouchInput { down(firstBounds.center - rootBounds.topLeft) }
        compose.mainClock.autoAdvance = false
        compose.mainClock.advanceTimeBy(700)
        root.performTouchInput {
            advanceEventTime(700)
            moveTo(Offset(rootBounds.width / 2, rootBounds.height - 12))
        }
        // Advance frames while a finger stays in the bottom edge area.
        repeat(80) { compose.mainClock.advanceTimeBy(32) }
        root.performTouchInput { up() }
        compose.mainClock.autoAdvance = true
        compose.runOnIdle {
            assertEquals("思源楼", saved.value.last())
            assertEquals(buildingOrder.size, saved.value.distinct().size)
        }
    }

    @Test
    fun newPreferencesReaderRetainsTheCustomSequence() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val preferences = ClassroomPreferences(context)
        val original = preferences.buildingOrder.first()
        try {
            val custom = buildingOrder.reversed()
            preferences.saveBuildingOrder(custom)
            assertEquals(custom, ClassroomPreferences(context).buildingOrder.first())
        } finally {
            preferences.saveBuildingOrder(original)
        }
    }
}
