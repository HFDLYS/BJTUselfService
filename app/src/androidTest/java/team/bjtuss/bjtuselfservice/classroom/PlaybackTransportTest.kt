package team.bjtuss.bjtuselfservice.classroom

import android.net.Uri
import androidx.media3.datasource.DataSpec
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.IOException
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class PlaybackTransportTest {
    @Test
    fun mediaRequestsUseOnlyChildTokenAndRefuseOtherOriginsOrSessions() {
        val server = MockWebServer().apply { start() }
        val other = MockWebServer().apply { start() }
        try {
            val api = FreecClient(server.url("/").toString(), "app-token", allowHttpForTests = true)
            val session =
                PlaybackSession(
                    "session-one",
                    "2030-01-01T00:00:00Z",
                    playbackToken = "child-token",
                    manifestUrl = "/media/v1/sessions/session-one/index.m3u8",
                )
            val factory = playbackDataSource(api, session)
            server.enqueue(MockResponse().setBody("#EXTM3U\n"))
            val source = factory.createDataSource()
            try {
                source.open(DataSpec(Uri.parse(server.url(session.manifestUrl).toString())))
            } finally {
                source.close()
            }
            assertEquals("Bearer child-token", server.takeRequest().getHeader("Authorization"))
            for (url in
                listOf(
                    other.url("/media/v1/sessions/session-one/index.m3u8"),
                    server.url("/media/v1/sessions/another/index.m3u8"),
                )) {
                val forbidden = factory.createDataSource()
                try {
                    forbidden.open(DataSpec(Uri.parse(url.toString())))
                    fail("untrusted media accepted")
                } catch (_: IOException) {} finally {
                    forbidden.close()
                }
            }
            assertEquals(1, server.requestCount)
            assertEquals(0, other.requestCount)
            server.enqueue(
                MockResponse()
                    .setResponseCode(302)
                    .addHeader("Location", other.url("/media/v1/sessions/session-one/index.m3u8"))
            )
            val redirect = factory.createDataSource()
            try {
                redirect.open(DataSpec(Uri.parse(server.url(session.manifestUrl).toString())))
                fail("redirect followed")
            } catch (_: IOException) {} finally {
                redirect.close()
            }
            assertEquals(0, other.requestCount)
        } finally {
            server.shutdown()
            other.shutdown()
        }
    }
}
