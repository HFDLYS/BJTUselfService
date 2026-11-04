package team.bjtuss.bjtuselfservice.classroom

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class Capabilities(
    val capabilities: List<String> = emptyList(),
    @SerialName("expires_at") val expiresAt: String? = null,
)

@Serializable
data class Building(
    val id: Int,
    val name: String,
    @SerialName("room_count") val roomCount: Int = 0,
)

@Serializable
data class Occupancy(
    val count: Int? = null,
    val capacity: Int = 0,
    val occupancy: Double? = null,
    val quality: String = "no_data",
    val stale: Boolean = true,
    @SerialName("observed_at") val observedAt: String? = null,
    @SerialName("attempted_at") val attemptedAt: String? = null,
    @SerialName("latest_attempt_status") val latestAttemptStatus: String? = null,
    @SerialName("error_code") val errorCode: String = "",
)

@Serializable
data class Classroom(
    val id: Int,
    val name: String,
    @SerialName("building_id") val buildingId: Int,
    @SerialName("building_name") val buildingName: String = "",
    val capacity: Int,
    val floor: Int? = null,
    @SerialName("schedule_aliases") val scheduleAliases: List<String> = emptyList(),
    val occupancy: Occupancy? = null,
    val streams: List<StreamEndpoint>? = null,
)

@Serializable
data class StreamEndpoint(
    @SerialName("endpoint_id") val endpointId: Int,
    val view: String,
    val profile: String,
    val configured: Boolean,
    val enabled: Boolean,
    val state: String = "unknown",
    val stale: Boolean = true,
    @SerialName("checked_at") val checkedAt: String? = null,
    @SerialName("error_code") val errorCode: String? = null,
)

@Serializable
data class RoomStreams(@SerialName("room_id") val roomId: Int, val endpoints: List<StreamEndpoint>)

@Serializable
data class HistoryPoint(
    val start: String,
    val end: String? = null,
    val count: Double? = null,
    val occupancy: Double? = null,
    @SerialName("peak_count") val peakCount: Int? = null,
    @SerialName("valid_samples") val validSamples: Int = 0,
    @SerialName("expected_samples") val expectedSamples: Int = 0,
    val coverage: Double? = null,
)

@Serializable
data class RoomHistory(
    @SerialName("room_id") val roomId: Int,
    val window: String,
    @SerialName("interval_minutes") val intervalMinutes: Int,
    @SerialName("updated_at") val updatedAt: String? = null,
    @SerialName("generated_at") val generatedAt: String,
    @SerialName("valid_samples") val validSamples: Int,
    @SerialName("expected_samples") val expectedSamples: Int,
    val coverage: Double? = null,
    val points: List<HistoryPoint>,
)

@Serializable
data class Heatmap(
    @SerialName("generated_at") val generatedAt: String,
    val points: List<HistoryPoint>,
)

@Serializable
data class PlaybackSession(
    val id: String,
    @SerialName("expires_at") val expiresAt: String,
    @SerialName("renew_after_seconds") val renewAfterSeconds: Int = 30,
    @SerialName("playback_token") val playbackToken: String,
    @SerialName("manifest_url") val manifestUrl: String,
)

@Serializable
data class PlaybackRequest(
    @SerialName("room_id") val roomId: Int,
    val view: String = "student",
    val profile: String = "sub",
)

@Serializable
data class Problem(
    val detail: String = "请求失败",
    @SerialName("request_id") val requestId: String? = null,
)

enum class HistoryWindow(val wire: String, val title: String) {
    DAY("24h", "24 小时"),
    WEEK("7d", "7 天"),
    MONTH("30d", "30 天"),
}
