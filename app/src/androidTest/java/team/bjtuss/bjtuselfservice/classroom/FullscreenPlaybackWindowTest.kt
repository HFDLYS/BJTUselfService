package team.bjtuss.bjtuselfservice.classroom

import android.content.res.Configuration
import android.view.KeyEvent
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import team.bjtuss.bjtuselfservice.MainActivity

@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 30)
class FullscreenPlaybackWindowTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun nestedFullscreenCoversBothDimensionsAcrossRepeatedRotations() {
        val shown = mutableStateOf(false)
        compose.runOnUiThread {
            // Exercise the real Activity configuration handling, with the same nested room dialog.
            compose.activity.setContent {
                MaterialTheme {
                    ClassroomContentWindow({}) {
                        Surface(Modifier.fillMaxSize().testTag("room-canvas")) {
                            Button({ shown.value = true }) { Text("打开全屏") }
                            if (shown.value) {
                                FullscreenPlaybackWindow({ shown.value = false }) {
                                    Box(Modifier.fillMaxSize().testTag("fullscreen-canvas"))
                                }
                            }
                        }
                    }
                }
            }
        }
        repeat(3) {
            compose.onNodeWithText("打开全屏").performClick()
            compose.waitUntil(8_000) {
                val bounds =
                    compose
                        .onAllNodesWithTag("fullscreen-canvas")
                        .fetchSemanticsNodes()
                        .singleOrNull()
                        ?.boundsInWindow
                val screen = compose.activity.windowManager.currentWindowMetrics.bounds
                bounds != null &&
                    screen.width() > screen.height() &&
                    bounds.width >= screen.width() - 2 &&
                    bounds.height >= screen.height() - 2
            }
            val bounds =
                compose.onNodeWithTag("fullscreen-canvas").fetchSemanticsNode().boundsInWindow
            val screen = compose.activity.windowManager.currentWindowMetrics.bounds
            assertTrue("Fullscreen width: $bounds / $screen", bounds.width >= screen.width() - 2)
            assertTrue("Fullscreen height: $bounds / $screen", bounds.height >= screen.height() - 2)
            InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
            compose.waitUntil(8_000) {
                compose.activity.resources.configuration.orientation ==
                    Configuration.ORIENTATION_PORTRAIT &&
                    compose.onAllNodesWithTag("fullscreen-canvas").fetchSemanticsNodes().isEmpty()
            }
            compose.waitUntil(8_000) {
                val room = compose.onNodeWithTag("room-canvas").fetchSemanticsNode().boundsInWindow
                val portrait = compose.activity.windowManager.currentWindowMetrics.bounds
                room.width >= portrait.width() - 2 &&
                    room.height >= portrait.height() - 2 &&
                    room.width < room.height
            }
            compose.onNodeWithText("打开全屏").assertIsDisplayed()
            assertEquals(
                Configuration.ORIENTATION_PORTRAIT,
                compose.activity.resources.configuration.orientation,
            )
        }
    }
}
