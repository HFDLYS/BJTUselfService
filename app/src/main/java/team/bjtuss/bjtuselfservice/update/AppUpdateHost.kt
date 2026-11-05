package team.bjtuss.bjtuselfservice.update

import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.jeziellago.compose.markdowntext.MarkdownText
import java.util.Locale

@Composable
internal fun rememberAppUpdateModel(): AppUpdateViewModel {
    val activity = LocalContext.current.activity()
    return viewModel(viewModelStoreOwner = activity)
}

private tailrec fun Context.activity(): ComponentActivity =
    when (this) {
        is ComponentActivity -> this
        is ContextWrapper -> baseContext.activity()
        else -> error("Update UI requires an Activity")
    }

@Composable
internal fun AppUpdateHost(autoCheck: Boolean) {
    val model = rememberAppUpdateModel()
    val state by model.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var resumed by remember {
        mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    var installAfterPermission by rememberSaveable { mutableStateOf(false) }
    val permission =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            if (installAfterPermission) {
                installAfterPermission = false
                if (context.packageManager.canRequestPackageInstalls()) model.install()
                else model.message("请允许此应用安装更新后重试")
            }
        }
    fun installOrRequestPermission() {
        if (context.packageManager.canRequestPackageInstalls()) model.install()
        else {
            installAfterPermission = true
            try {
                permission.launch(
                    Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:${context.packageName}"),
                    )
                )
            } catch (_: Exception) {
                installAfterPermission = false
                model.message("无法打开安装权限设置，请在系统设置中允许安装应用")
            }
        }
    }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, _ ->
            resumed = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(autoCheck) { if (autoCheck) model.check(manual = false) }
    LaunchedEffect(state.phase, state.visible, resumed) {
        if (state.visible && resumed && state.phase == UpdatePhase.READY && model.takeAutoInstall())
            installOrRequestPermission()
    }
    if (!state.visible) return
    val newer = isNewerVersion(state.targetVersion, model.installedVersion)
    AlertDialog(
        onDismissRequest = model::hide,
        title = {
            Text(
                when {
                    state.phase == UpdatePhase.READY -> "更新已就绪"
                    state.phase == UpdatePhase.DOWNLOADING -> "正在下载更新"
                    newer -> "发现新版本 ${state.targetVersion}"
                    else -> "检查更新"
                }
            )
        },
        text = {
            Column(
                Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (state.checking) {
                    CircularProgressIndicator()
                    Text("正在检查更新…")
                } else {
                    when (state.phase) {
                        UpdatePhase.DOWNLOADING -> {
                            if (state.total > 0)
                                LinearProgressIndicator(
                                    progress = {
                                        (state.bytes.toFloat() / state.total).coerceIn(0f, 1f)
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            else LinearProgressIndicator(Modifier.fillMaxWidth())
                            Text(
                                if (state.paused) "等待网络…"
                                else "${megabytes(state.bytes)} / ${megabytes(state.total)} MB"
                            )
                        }
                        UpdatePhase.VERIFYING -> {
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                            Text("正在校验安装包…")
                        }
                        UpdatePhase.READY -> Text("${state.targetVersion} 已下载")
                        UpdatePhase.ERROR -> Unit
                        UpdatePhase.IDLE -> {
                            if (newer) {
                                state.release?.let { release ->
                                    selectUpdateApk(release)?.let {
                                        Text("${megabytes(it.size)} MB")
                                    }
                                    if (!release.body.isNullOrBlank()) MarkdownText(release.body)
                                }
                            } else if (state.release != null)
                                Text("已是最新版本 ${model.installedVersion}")
                        }
                    }
                    state.message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            }
        },
        confirmButton = {
            when {
                state.checking -> Unit
                state.phase == UpdatePhase.READY ->
                    Button(onClick = ::installOrRequestPermission) { Text("安装") }
                state.phase == UpdatePhase.DOWNLOADING ->
                    TextButton(onClick = model::hide) { Text("后台下载") }
                state.phase == UpdatePhase.ERROR ->
                    Button(onClick = model::download) { Text("重新下载") }
                state.phase == UpdatePhase.IDLE && newer ->
                    Button(onClick = model::download) { Text("下载并安装") }
            }
        },
        dismissButton = {
            if (state.phase == UpdatePhase.DOWNLOADING)
                TextButton(onClick = model::cancelDownload) { Text("取消下载") }
            else TextButton(onClick = model::hide) { Text(if (newer) "稍后" else "关闭") }
        },
    )
}

private fun megabytes(bytes: Long) =
    String.format(Locale.ROOT, "%.1f", bytes.coerceAtLeast(0) / 1048576.0)
