package team.bjtuss.bjtuselfservice.repository

import com.squareup.moshi.Json
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import team.bjtuss.bjtuselfservice.constant.ApiConstant

data class GitHubRelease(
    val id: Long,
    @Json(name = "tag_name") val tagName: String,
    val name: String?,
    val body: String?,
    @Json(name = "html_url") val htmlUrl: String,
    @Json(name = "created_at") val createdAt: String,
    @Json(name = "published_at") val publishedAt: String,
    val assets: List<Asset>,
)

data class Asset(
    val name: String,
    @Json(name = "browser_download_url") val downloadUrl: String,
    val size: Long,
    val digest: String? = null,
)

suspend fun fetchLatestRelease(): GitHubRelease? =
    withContext(Dispatchers.IO) {
        val request = Request.Builder().url(ApiConstant.GITHUB_LATEST_URL).build()
        val client =
            OkHttpClient.Builder().callTimeout(20, java.util.concurrent.TimeUnit.SECONDS).build()
        try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext null
                val body = response.body ?: return@withContext null
                if (body.contentLength() > 2 * 1024 * 1024) return@withContext null
                val data =
                    body.byteStream().use { input ->
                        val output = java.io.ByteArrayOutputStream()
                        val buffer = ByteArray(8192)
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            if (output.size() + read > 2 * 1024 * 1024) return@withContext null
                            output.write(buffer, 0, read)
                        }
                        output.toByteArray()
                    }
                if (data.size > 2 * 1024 * 1024) return@withContext null
                val text = data.toString(Charsets.UTF_8)
                val moshi = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()
                return@withContext moshi.adapter(GitHubRelease::class.java).fromJson(text)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            // Update checks run during startup. A malformed GitHub response must not
            // be allowed to take down the main screen.
            println("Network error: ${e.message}")
            null
        }
    }
