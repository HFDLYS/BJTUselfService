package team.bjtuss.bjtuselfservice.classroom

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class FreecClientTest {
    private val server = MockWebServer().apply { start() }

    private fun client(token: String = "test-app-capability") =
        FreecClient(server.url("/").toString(), token, allowHttpForTests = true)

    @After
    fun close() {
        server.shutdown()
    }

    @Test
    fun authorizationAndNullableCountsUseNamedContract() = runBlocking {
        server.enqueue(
            MockResponse()
                .setBody(
                    "[{\"id\":103,\"name\":\"8103\",\"building_id\":8,\"capacity\":50,\"floor\":1,\"schedule_aliases\":[\"八教8103\"],\"occupancy\":{\"count\":50,\"capacity\":50,\"quality\":\"valid\",\"stale\":false,\"observed_at\":\"2026-11-05T00:00:00Z\"},\"future_field\":true}]"
                )
        )
        val room = client().rooms(8).single()
        assertEquals(1, room.floor)
        assertEquals(50, room.occupancy?.count)
        assertEquals("观测满员", observationLabel(room.occupancy))
        val request = server.takeRequest()
        assertEquals("/api/v1/rooms?building_id=8", request.path)
        assertEquals("Bearer test-app-capability", request.getHeader("Authorization"))
    }

    @Test
    fun redirectsNeverReceiveAppCredential() = runBlocking {
        val destination = MockWebServer().apply { start() }
        try {
            server.enqueue(
                MockResponse()
                    .setResponseCode(302)
                    .addHeader("Location", destination.url("/stolen"))
            )
            try {
                client().capabilities()
                fail("redirect accepted")
            } catch (e: FreecException) {
                assertEquals(302, e.status)
            }
            assertEquals(0, destination.requestCount)
        } finally {
            destination.shutdown()
        }
    }

    @Test
    fun permissionErrorsStaySeparateFromSchoolLoginAndQuotaBacksOff() = runBlocking {
        server.enqueue(
            MockResponse()
                .setResponseCode(401)
                .addHeader("X-Request-ID", "fixture-401")
                .setBody("{}")
        )
        val api = client()
        try {
            api.capabilities()
            fail()
        } catch (e: FreecException) {
            assertEquals("fixture-401", e.requestId)
            assertTrue(e.message!!.contains("学校登录不受影响"))
        }
        server.enqueue(
            MockResponse().setResponseCode(429).addHeader("Retry-After", "30").setBody("{}")
        )
        repeat(2) {
            try {
                api.capabilities()
                fail()
            } catch (e: FreecException) {
                assertEquals(429, e.status)
                assertTrue(e.retryAfterSeconds > 0)
            }
        }
        assertEquals(2, server.requestCount)
    }

    @Test
    fun playbackUsesChildCredentialForRenewalAndRelease() = runBlocking {
        val api = client()
        server.enqueue(
            MockResponse()
                .setResponseCode(201)
                .setBody(
                    "{\"id\":\"session-one\",\"expires_at\":\"2026-11-05T00:02:00Z\",\"playback_token\":\"child-capability\",\"manifest_url\":\"/media/v1/sessions/session-one/index.m3u8\"}"
                )
        )
        val session = api.createPlayback(1, "teacher", "main")
        val create = server.takeRequest()
        assertEquals("Bearer test-app-capability", create.getHeader("Authorization"))
        assertTrue(create.body.readUtf8().contains("\"view\":\"teacher\""))
        server.enqueue(MockResponse().setBody("{}"))
        api.renew(session)
        val renew = server.takeRequest()
        assertEquals("PATCH", renew.method)
        assertEquals("Bearer child-capability", renew.getHeader("Authorization"))
        server.enqueue(MockResponse().setResponseCode(204))
        api.release(session)
        val release = server.takeRequest()
        assertEquals("DELETE", release.method)
        assertEquals("Bearer child-capability", release.getHeader("Authorization"))
    }

    @Test
    fun mediaOriginAndTlsAreValidated() {
        try {
            FreecClient(server.url("/").toString(), "token")
            fail()
        } catch (_: IllegalArgumentException) {}
        val api = FreecClient("https://cdn13.koimune.com/", "token")
        assertEquals("cdn13.koimune.com", api.mediaUrl("/media/v1/sessions/id/index.m3u8").host)
        for (path in
            listOf(
                "https://elsewhere.invalid/media/v1/sessions/a/index.m3u8",
                "//elsewhere.invalid/media/v1/sessions/a/index.m3u8",
                "/api/v1/buildings",
                "http://cdn13.koimune.com/media/v1/sessions/a/index.m3u8",
            )) {
            try {
                api.mediaUrl(path)
                fail(path)
            } catch (_: IllegalArgumentException) {}
        }
    }

    @Test
    fun historyPreservesZeroAndMissingSamples() = runBlocking {
        server.enqueue(
            MockResponse()
                .setBody(
                    "{\"room_id\":1,\"window\":\"24h\",\"interval_minutes\":15,\"generated_at\":\"2026-11-05T00:00:00Z\",\"valid_samples\":1,\"expected_samples\":3,\"coverage\":33.33,\"points\":[{\"start\":\"2026-11-04T23:00:00Z\",\"count\":0,\"valid_samples\":1},{\"start\":\"2026-11-04T23:15:00Z\",\"count\":null}]}"
                )
        )
        val history = client().history(1, HistoryWindow.DAY)
        assertEquals(0.0, history.points[0].count)
        assertNull(history.points[1].count)
        assertEquals(33.33, history.coverage)
    }

    @Test
    fun cancelledCallDoesNotKeepScreenRequestAlive() = runBlocking {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        val job = launch { client().buildings() }
        withContext(Dispatchers.IO) { assertNotNull(server.takeRequest(3, TimeUnit.SECONDS)) }
        withTimeout(2_000) { job.cancelAndJoin() }
        assertTrue(job.isCancelled)
    }
}
