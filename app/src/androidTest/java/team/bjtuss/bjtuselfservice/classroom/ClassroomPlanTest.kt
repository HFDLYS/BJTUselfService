package team.bjtuss.bjtuselfservice.classroom

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ClassroomPlanTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val rooms =
        listOf(
            Classroom(1, "SX101", 1, "思源西楼", 204, 1),
            Classroom(2, "SX201", 1, "思源西楼", 174, 2),
            Classroom(3, "SX301", 1, "思源西楼", 120, 3),
            Classroom(4, "UNKNOWN", 1, "思源西楼", 200, null),
        )

    @Test
    fun selectionsReplanImmediatelyAndRoomCardsOpenDetails() {
        var opened = -1
        compose.setContent {
            MaterialTheme {
                ClassroomPlanContent(
                    "思源西楼",
                    rooms,
                    mapOf(
                        1 to List(7) { 0 },
                        2 to List(7) { 0 },
                        3 to List(7) { 1 },
                        4 to List(7) { 0 },
                    ),
                    {},
                    { opened = it },
                )
            }
        }
        compose.onNodeWithText("选择节次").assertIsDisplayed()
        compose.onNodeWithContentDescription("第1节").performClick()
        compose.onNodeWithContentDescription("第2节").performClick()
        compose.onNodeWithContentDescription("第3节").performClick()
        compose.onNodeWithText("3 节").assertIsDisplayed()
        compose.onAllNodesWithText("SX101").assertCountEquals(1)
        compose.onNodeWithText("SX101").performClick()
        compose.runOnIdle { assertEquals(1, opened) }
        // A floor click narrows the route immediately; additional floors are additive.
        compose.onNodeWithText("2 层").performClick()
        compose.onNodeWithText("SX201").assertIsDisplayed()
        compose.onNodeWithText("SX101").assertDoesNotExist()
        compose.onNodeWithText("1 层").performClick()
        compose.onNodeWithText("SX101").assertIsDisplayed()
        compose.onNodeWithText("全部").performClick()
        compose.onNodeWithText("3 层").performClick()
        compose.onNodeWithText("第 1 节没有空闲教室").assertIsDisplayed()
        compose.onNodeWithText("SX101").assertDoesNotExist()
        compose.onNodeWithText("UNKNOWN").assertDoesNotExist()
    }

    @Test
    fun upstreamChangesAndClearingSlotsNeverLeaveAnOldRouteVisible() {
        val school = mutableStateOf(mapOf<Int, List<Int>?>(1 to List(7) { 0 }))
        compose.setContent {
            MaterialTheme { ClassroomPlanContent("思源西楼", rooms, school.value, {}, {}) }
        }
        compose.onNodeWithContentDescription("第1节").performClick()
        compose.onNodeWithText("SX101").assertIsDisplayed()
        compose.runOnIdle { school.value = mapOf(1 to List(7) { -1 }) }
        compose.onNodeWithText("第 1 节没有空闲教室").assertIsDisplayed()
        compose.onNodeWithText("SX101").assertDoesNotExist()
        compose.onNodeWithContentDescription("第1节").performClick()
        compose.onNodeWithText("选择节次").assertIsDisplayed()
        compose.onNodeWithText("第 1 节没有空闲教室").assertDoesNotExist()
    }

    @Test
    fun routeAndSelectionsSurviveRestoration() {
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            MaterialTheme {
                ClassroomPlanContent(
                    "思源西楼",
                    rooms,
                    mapOf(1 to listOf(0, 0, 1, 1, 1, 1, 1), 2 to listOf(1, 1, 0, 0, 0, 0, 0)),
                    {},
                    {},
                )
            }
        }
        compose.onNodeWithContentDescription("第1节").performClick()
        compose.onNodeWithContentDescription("第2节").performClick()
        compose.onNodeWithContentDescription("第3节").performClick()
        compose.onNodeWithText("1 层").performClick()
        compose.onNodeWithText("2 层").performClick()
        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithContentDescription("第1节").assertIsSelected()
        compose.onNodeWithText("1 层").assertIsSelected()
        compose.onNodeWithText("2 层").assertIsSelected()
        compose.onNodeWithText("3 层").assertIsNotSelected()
        compose.onNodeWithText("共爬 1 层").assertIsDisplayed()
        compose.onNodeWithText("SX201").assertIsDisplayed()
        compose.onRoot().captureToImage().asAndroidBitmap().let { bitmap ->
            InstrumentationRegistry.getInstrumentation()
                .targetContext
                .openFileOutput("planner-preview.png", 0)
                .use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
}
