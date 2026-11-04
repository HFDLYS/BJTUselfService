package team.bjtuss.bjtuselfservice.classroom

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

class FreecException(
    val status: Int,
    val requestId: String? = null,
    val retryAfterSeconds: Long = 0,
) :
    IOException(
        when (status) {
            0 -> "尚未配置教室服务，请使用包含服务配置的版本"
            401 -> "教室服务授权已失效，请检查更新；学校登录不受影响"
            403 -> "此版本尚未开通该功能"
            404 -> "该教室或资源已下线"
            429 -> "请求较多，请在 ${retryAfterSeconds.coerceAtLeast(1)} 秒后重试"
            503 -> "服务繁忙或播放名额已满，请稍后重试"
            else -> "教室服务暂不可用（$status）"
        }
    )

/** Independent TLS client. Never shares school cookies or permissive trust managers. */
class FreecClient(
    baseUrl: String,
    private val token: String,
    private val http: OkHttpClient =
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .callTimeout(30, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build(),
    allowHttpForTests: Boolean = false,
) {
    val base: HttpUrl = baseUrl.toHttpUrl()
    val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }
    private val retryUntil = AtomicLong(0)

    init {
        require(base.isHttps || allowHttpForTests) { "Classroom service requires HTTPS" }
        require(
            base.encodedPath == "/" &&
                base.query == null &&
                base.username.isEmpty() &&
                base.password.isEmpty()
        )
    }

    fun mediaUrl(path: String): HttpUrl {
        val url = base.resolve(path) ?: error("Invalid media path")
        require(
            url.scheme == base.scheme &&
                url.host == base.host &&
                url.port == base.port &&
                url.encodedPath.startsWith("/media/v1/sessions/") &&
                url.query == null
        ) {
            "Untrusted media URL"
        }
        return url
    }

    private suspend fun request(
        path: String,
        method: String = "GET",
        body: String? = null,
        playbackToken: String? = null,
    ): String {
        if (token.isBlank()) throw FreecException(0)
        val remaining = (retryUntil.get() - System.currentTimeMillis() + 999) / 1000
        if (playbackToken == null && remaining > 0)
            throw FreecException(429, retryAfterSeconds = remaining)
        require(path.startsWith("/api/v1/") && !path.contains("://"))
        val url = requireNotNull(base.resolve(path))
        require(url.host == base.host && url.port == base.port && url.scheme == base.scheme)
        val requestBody = body?.toRequestBody("application/json".toMediaType())
        val request =
            Request.Builder()
                .url(url)
                .header("Authorization", "Bearer ${playbackToken ?: token}")
                .method(
                    method,
                    requestBody ?: if (method == "PATCH") ByteArray(0).toRequestBody() else null,
                )
                .build()
        return suspendCancellableCoroutine { continuation ->
            val call = http.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(
                object : Callback {
                    override fun onFailure(call: Call, e: IOException) {
                        if (continuation.isActive)
                            continuation.resumeWithException(IOException("无法连接教室服务，请检查网络", e))
                    }

                    override fun onResponse(call: Call, response: Response) {
                        try {
                            response.use {
                                val output = ByteArrayOutputStream()
                                it.body?.byteStream()?.use { input ->
                                    val buffer = ByteArray(8192)
                                    while (true) {
                                        val read = input.read(buffer)
                                        if (read == -1) break
                                        if (output.size() + read > 4 * 1024 * 1024)
                                            throw IOException("教室服务响应过大")
                                        output.write(buffer, 0, read)
                                    }
                                }
                                val text = output.toString("UTF-8")
                                if (!it.isSuccessful) {
                                    val wait =
                                        it.header("Retry-After")?.toLongOrNull()?.coerceIn(1, 3600)
                                            ?: 60
                                    if (it.code == 429)
                                        retryUntil.set(System.currentTimeMillis() + wait * 1000)
                                    throw FreecException(
                                        it.code,
                                        it.header("X-Request-ID"),
                                        if (it.code == 429) wait else 0,
                                    )
                                }
                                if (continuation.isActive) continuation.resume(text)
                            }
                        } catch (e: Exception) {
                            if (continuation.isActive) continuation.resumeWithException(e)
                        }
                    }
                }
            )
        }
    }

    suspend fun capabilities(): Capabilities =
        json.decodeFromString(request("/api/v1/capabilities"))

    suspend fun buildings(): List<Building> = json.decodeFromString(request("/api/v1/buildings"))

    suspend fun rooms(buildingId: Int): List<Classroom> =
        json.decodeFromString(request("/api/v1/rooms?building_id=$buildingId"))

    suspend fun streams(roomId: Int): RoomStreams =
        json.decodeFromString(request("/api/v1/rooms/$roomId/streams"))

    suspend fun history(roomId: Int, window: HistoryWindow): RoomHistory =
        json.decodeFromString(request("/api/v1/rooms/$roomId/history?window=${window.wire}"))

    suspend fun heatmap(buildingId: Int): Heatmap =
        json.decodeFromString(request("/api/v1/analytics/buildings/$buildingId/heatmap"))

    suspend fun export(roomId: Int, window: HistoryWindow): String =
        request("/api/v1/analytics/export?room_id=$roomId&window=${window.wire}")

    suspend fun createPlayback(roomId: Int, view: String, profile: String): PlaybackSession =
        json.decodeFromString(
            request(
                "/api/v1/playback-sessions",
                "POST",
                json.encodeToString(PlaybackRequest(roomId, view, profile)),
            )
        )

    suspend fun renew(session: PlaybackSession) {
        request(
            "/api/v1/playback-sessions/${session.id}",
            "PATCH",
            playbackToken = session.playbackToken,
        )
    }

    suspend fun release(session: PlaybackSession) {
        request(
            "/api/v1/playback-sessions/${session.id}",
            "DELETE",
            playbackToken = session.playbackToken,
        )
    }
}
