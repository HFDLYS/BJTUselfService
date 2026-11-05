@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package team.bjtuss.bjtuselfservice.classroom

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.view.ViewGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.ui.PlayerView
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient

/** Scope every manifest, key and segment request before attaching a playback credential. */
internal fun playbackDataSource(api: FreecClient, session: PlaybackSession): DataSource.Factory {
    val client =
        OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
    val upstream =
        OkHttpDataSource.Factory(client)
            .setDefaultRequestProperties(
                mapOf("Authorization" to "Bearer ${session.playbackToken}")
            )
    return DataSource.Factory {
        val delegate = upstream.createDataSource()
        object : DataSource by delegate {
            override fun open(dataSpec: DataSpec): Long {
                val url =
                    try {
                        api.mediaUrl(dataSpec.uri.toString())
                    } catch (_: Exception) {
                        throw IOException("拒绝站外媒体地址")
                    }
                if (!url.encodedPath.startsWith("/media/v1/sessions/${session.id}/"))
                    throw IOException("拒绝其他会话的媒体地址")
                return delegate.open(dataSpec)
            }
        }
    }
}

@Composable
internal fun RoomPlayback(roomId: Int, api: FreecClient = ClassroomRepository.instance.api) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var active by remember {
        mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    var view by remember(roomId) { mutableStateOf("student") }
    var profile by remember(roomId) { mutableStateOf("sub") }
    var endpoints by remember(roomId) { mutableStateOf<List<StreamEndpoint>>(emptyList()) }
    var session by remember(roomId) { mutableStateOf<PlaybackSession?>(null) }
    var player by remember { mutableStateOf<ExoPlayer?>(null) }
    var releaseCurrentPlayer by remember { mutableStateOf<(() -> Unit)?>(null) }
    var playing by remember(roomId) { mutableStateOf(false) }
    var fullscreen by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var nonce by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(false) }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) active = true
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                active = false
                fullscreen = false
                playing = false // Returning to foreground requires an explicit start.
                releaseCurrentPlayer?.invoke()
                player = null
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(roomId, nonce, active) {
        if (!active) return@LaunchedEffect
        try {
            endpoints = api.streams(roomId).endpoints
        } catch (e: Exception) {
            error = e.displayMessage()
        }
    }
    LaunchedEffect(roomId, view, profile, playing, nonce, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            if (!playing) return@repeatOnLifecycle
            loading = true
            error = null
            var owned: PlaybackSession? = null
            try {
                owned = api.createPlayback(roomId, view, profile)
                session = owned
                loading = false
                while (true) {
                    delay(owned.renewAfterSeconds.coerceIn(10, 45) * 1000L)
                    api.renew(owned)
                }
            } catch (e: Exception) {
                error = e.displayMessage()
                playing = false
            } finally {
                loading = false
                session = null
                owned?.let { previous ->
                    withContext(NonCancellable) {
                        withTimeoutOrNull(5_000) {
                            try {
                                api.release(previous)
                            } catch (_: Exception) {
                                /* Server expires abandoned sessions after 90 seconds. */
                            }
                        }
                    }
                }
            }
        }
    }
    LaunchedEffect(player) { if (player == null) fullscreen = false }
    val current = session
    DisposableEffect(current?.id, active) {
        val instance =
            if (current != null && active)
                ExoPlayer.Builder(context).build().also { created ->
                    created.addListener(
                        object : Player.Listener {
                            override fun onPlayerError(failure: PlaybackException) {
                                error = playbackError(failure)
                                playing = false
                            }
                        }
                    )
                    created.setMediaSource(
                        HlsMediaSource.Factory(playbackDataSource(api, current))
                            .createMediaSource(
                                MediaItem.fromUri(api.mediaUrl(current.manifestUrl).toString())
                            )
                    )
                    created.prepare()
                    created.playWhenReady = true
                }
            else null
        var released = false
        val release: () -> Unit = {
            if (!released) {
                released = true
                instance?.release()
            }
        }
        player = instance
        releaseCurrentPlayer = release
        onDispose {
            release()
            if (player === instance) {
                player = null
                releaseCurrentPlayer = null
            }
        }
    }
    val endpoint = endpoints.firstOrNull { it.view == view && it.profile == profile }
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column { Text("直播", style = MaterialTheme.typography.titleLarge) }
        Column {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("student" to "学生", "teacher" to "教师", "screen" to "屏幕").forEach {
                    (key, title) ->
                    FilterChip(
                        view == key,
                        { view = key },
                        label = { Text(title) },
                        enabled = endpoints.any { it.view == key && it.configured && it.enabled },
                    )
                }
            }
        }
        Column {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("sub" to "子码流", "main" to "主码流").forEach { (key, title) ->
                    FilterChip(
                        profile == key,
                        { profile = key },
                        label = { Text(title) },
                        enabled =
                            endpoints.any {
                                it.view == view && it.profile == key && it.configured && it.enabled
                            },
                    )
                }
            }
        }
        Column {
            Notice(
                when {
                    endpoint == null -> "正在读取流配置，或该视角尚不可用"
                    !endpoint.configured -> "该视角尚未配置"
                    !endpoint.enabled -> "该直播源已停用"
                    endpoint.stale -> "源状态尚未近期验证，可以手动尝试；不会自动切换视角"
                    endpoint.errorCode != null -> "最近检查未通过（${endpoint.errorCode}），可以重试或选择其他视角"
                    else ->
                        "${if (endpoint.state in listOf("decoded", "available")) "近期可用" else "近期分片可达"} · 检查于 ${stamp(endpoint.checkedAt)}"
                }
            )
        }
        if (loading) Column { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        error?.let { message ->
            Column {
                Notice(message) {
                    nonce++
                    playing = true
                }
            }
        }
        if (!fullscreen)
            player?.let { currentPlayer ->
                Column { NativePlayer(currentPlayer, Modifier.fillMaxWidth().height(230.dp)) }
            }
        Column {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = {
                        if (playing) playing = false
                        else {
                            nonce++
                            playing = true
                        }
                    },
                    enabled =
                        active && (playing || endpoint?.let { it.enabled && it.configured } == true),
                ) {
                    Text(if (playing) "结束观看" else "开始观看")
                }
                OutlinedButton(onClick = { fullscreen = true }, enabled = player != null) {
                    Text("全屏")
                }
            }
        }
    }
    if (fullscreen && player != null) {
        LandscapePlaybackOrientation()
        Dialog(
            onDismissRequest = { fullscreen = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Surface(Modifier.fillMaxSize(), color = androidx.compose.ui.graphics.Color.Black) {
                Box(Modifier.safeDrawingPadding()) {
                    NativePlayer(requireNotNull(player), Modifier.fillMaxSize())
                    IconButton(onClick = { fullscreen = false }) {
                        Icon(
                            Icons.Default.Close,
                            "退出全屏",
                            tint = androidx.compose.ui.graphics.Color.White,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LandscapePlaybackOrientation() {
    val activity = LocalContext.current.findActivity()
    DisposableEffect(activity) {
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        onDispose { activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
    }
}

private tailrec fun Context.findActivity(): Activity? =
    when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }

@Composable
private fun NativePlayer(player: ExoPlayer, modifier: Modifier) {
    AndroidView(
        modifier = modifier,
        factory = { context ->
            PlayerView(context).apply {
                layoutParams =
                    ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                this.player = player
                keepScreenOn = true
            }
        },
        update = { it.player = player },
        onRelease = {
            it.player = null
            it.keepScreenOn = false
        },
    )
}

private fun playbackError(error: PlaybackException): String {
    val status =
        generateSequence(error as Throwable?) { it.cause }
            .filterIsInstance<HttpDataSource.InvalidResponseCodeException>()
            .firstOrNull()
            ?.responseCode
    return when {
        status == 401 || status == 403 -> "播放会话已过期或权限已撤销，请重新开始；若仍失败请检查更新"
        status == 404 || status == 410 -> "源资源已失效，请选择其他可用视角"
        status == 408 || status == 504 -> "直播源响应超时，请稍后重试"
        error.errorCode in
            listOf(
                PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
                PlaybackException.ERROR_CODE_DECODING_FAILED,
                PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
            ) -> "设备无法解码该直播，请尝试其他清晰度"
        else -> "直播播放失败，请检查网络后重试，或手动选择其他视角"
    }
}
