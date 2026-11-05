package team.bjtuss.bjtuselfservice.classroom

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.concurrent.atomic.AtomicInteger
import okhttp3.mockwebserver.*
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PlaybackLifecycleTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun startingNativePlayerDoesNotCrashAndBackgroundReleasesSession() {
        val created = AtomicInteger(0)
        val released = AtomicInteger(0)
        val server = MockWebServer()
        server.dispatcher =
            object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse =
                    when {
                        request.path == "/api/v1/rooms/1/streams" ->
                            MockResponse()
                                .setBody(
                                    "{\"room_id\":1,\"endpoints\":[{\"endpoint_id\":1,\"view\":\"student\",\"profile\":\"sub\",\"configured\":true,\"enabled\":true,\"state\":\"decoded\",\"stale\":false}]}"
                                )
                        request.path == "/api/v1/playback-sessions" -> {
                            created.incrementAndGet()
                            MockResponse()
                                .setResponseCode(201)
                                .setBody(
                                    "{\"id\":\"lifecycle\",\"expires_at\":\"2030-01-01T00:00:00Z\",\"playback_token\":\"child\",\"manifest_url\":\"/media/v1/sessions/lifecycle/index.m3u8\"}"
                                )
                        }
                        request.method == "DELETE" -> {
                            released.incrementAndGet()
                            MockResponse().setResponseCode(204)
                        }
                        request.method == "PATCH" -> MockResponse().setBody("{}")
                        else -> MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE)
                    }
            }
        server.start()
        try {
            val api =
                FreecClient(server.url("/").toString(), "test-app-token", allowHttpForTests = true)
            compose.setContent {
                MaterialTheme { ClassroomContentWindow({}) { RoomPlayback(1, api) } }
            }
            compose.waitUntil(5_000) {
                compose.onAllNodesWithText("开始观看").fetchSemanticsNodes().any {
                    !it.config.contains(SemanticsProperties.Disabled)
                }
            }
            compose.onNodeWithText("开始观看").performClick()
            compose.waitUntil(5_000) { created.get() == 1 }
            compose.onNodeWithText("结束观看").assertIsDisplayed()
            compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
            compose.waitUntil(8_000) { released.get() == 1 }
            compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
            compose.onNodeWithText("开始观看").assertIsDisplayed()
            assertEquals(1, created.get()) // No automatic restart after backgrounding.
        } finally {
            compose.activityRule.scenario.moveToState(Lifecycle.State.DESTROYED)
            server.shutdown()
        }
    }
}
