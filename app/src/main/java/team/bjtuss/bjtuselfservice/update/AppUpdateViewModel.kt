package team.bjtuss.bjtuselfservice.update

import android.app.Application
import android.app.DownloadManager
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Environment
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import team.bjtuss.bjtuselfservice.repository.Asset
import team.bjtuss.bjtuselfservice.repository.GitHubRelease
import team.bjtuss.bjtuselfservice.repository.fetchLatestRelease

internal enum class UpdatePhase {
    IDLE,
    DOWNLOADING,
    VERIFYING,
    READY,
    ERROR,
}

internal data class UpdateState(
    val visible: Boolean = false,
    val checking: Boolean = false,
    val release: GitHubRelease? = null,
    val targetVersion: String = "",
    val phase: UpdatePhase = UpdatePhase.IDLE,
    val bytes: Long = 0,
    val total: Long = 0,
    val paused: Boolean = false,
    val message: String? = null,
)

class AppUpdateViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application.applicationContext
    private val downloads = app.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
    private val saved = app.getSharedPreferences("app_update_download", Context.MODE_PRIVATE)
    private val mutable = MutableStateFlow(UpdateState())
    internal val state = mutable.asStateFlow()
    private val operation = Mutex()
    private var monitor: Job? = null
    private var checking: Job? = null
    private var downloadId = saved.getLong("id", 0)
    private var candidate: Asset? = null
    private var autoChecked = false
    private var autoInstall = false
    val installedVersion: String =
        app.packageManager.getPackageInfo(app.packageName, 0).versionName.orEmpty()

    init {
        if (downloadId > 0) {
            candidate =
                Asset(
                    saved.getString("name", "update.apk")!!,
                    saved.getString("url", "")!!,
                    saved.getLong("size", 0),
                    saved.getString("digest", null),
                )
            mutable.value =
                UpdateState(
                    visible = true,
                    targetVersion = saved.getString("version", "").orEmpty(),
                    phase = UpdatePhase.DOWNLOADING,
                )
            watch(downloadId, restoring = true)
        }
    }

    internal fun check(manual: Boolean) {
        if (!manual && autoChecked) return
        if (!manual) autoChecked = true
        if (manual) mutable.update { it.copy(visible = true) }
        if (
            mutable.value.phase in
                listOf(UpdatePhase.DOWNLOADING, UpdatePhase.VERIFYING, UpdatePhase.READY) ||
                checking?.isActive == true
        )
            return
        checking =
            viewModelScope.launch {
                mutable.update {
                    it.copy(checking = true, message = null, phase = UpdatePhase.IDLE)
                }
                try {
                    val release = fetchLatestRelease()
                    mutable.update {
                        it.copy(
                            checking = false,
                            release = release,
                            targetVersion = release?.tagName.orEmpty(),
                            visible =
                                it.visible ||
                                    release?.let { r ->
                                        isNewerVersion(r.tagName, installedVersion)
                                    } == true,
                            message = if (release == null) "检查失败，请稍后再试" else null,
                        )
                    }
                } catch (e: CancellationException) {
                    throw e
                }
            }
    }

    internal fun hide() {
        mutable.update { it.copy(visible = false) }
    }

    internal fun message(text: String) {
        mutable.update { it.copy(visible = true, message = text) }
    }

    internal fun takeAutoInstall(): Boolean = autoInstall.also { autoInstall = false }

    private fun updateFile(): File {
        val root = app.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: error("无法访问更新下载目录")
        return File(root, "updates/update.apk")
    }

    internal fun download() {
        val asset = mutable.value.release?.let(::selectUpdateApk) ?: candidate
        if (asset == null) {
            message("此版本没有可用的安装包")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            operation.withLock {
                if (mutable.value.phase in listOf(UpdatePhase.DOWNLOADING, UpdatePhase.VERIFYING))
                    return@withLock
                monitor?.cancel()
                try {
                    if (downloadId > 0) downloads.remove(downloadId)
                    saved.edit().clear().commit()
                    val file = updateFile()
                    require(file.parentFile!!.isDirectory || file.parentFile!!.mkdirs()) {
                        "无法创建更新下载目录"
                    }
                    if (file.exists()) require(file.delete()) { "无法清理旧安装包" }
                    candidate = asset
                    autoInstall = true
                    mutable.update {
                        it.copy(
                            visible = true,
                            phase = UpdatePhase.DOWNLOADING,
                            bytes = 0,
                            total = asset.size,
                            message = null,
                        )
                    }
                    val request =
                        DownloadManager.Request(Uri.parse(asset.downloadUrl))
                            .setTitle("交大自由行更新 ${mutable.value.targetVersion}")
                            .setMimeType("application/vnd.android.package-archive")
                            .setNotificationVisibility(
                                DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED
                            )
                            .setAllowedOverMetered(true)
                            .setAllowedOverRoaming(false)
                            .setDestinationInExternalFilesDir(
                                app,
                                Environment.DIRECTORY_DOWNLOADS,
                                "updates/update.apk",
                            )
                    downloadId = downloads.enqueue(request)
                    require(
                        saved
                            .edit()
                            .putLong("id", downloadId)
                            .putString("name", asset.name)
                            .putString("url", asset.downloadUrl)
                            .putLong("size", asset.size)
                            .putString("digest", asset.digest)
                            .putString("version", mutable.value.targetVersion)
                            .commit()
                    ) {
                        "无法保存下载进度"
                    }
                    watch(downloadId)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (downloadId > 0) downloads.remove(downloadId)
                    saved.edit().clear().commit()
                    downloadId = 0
                    autoInstall = false
                    mutable.update {
                        it.copy(phase = UpdatePhase.ERROR, message = e.message ?: "无法开始下载")
                    }
                }
            }
        }
    }

    private fun watch(id: Long, restoring: Boolean = false) {
        monitor =
            viewModelScope.launch(Dispatchers.IO) {
                try {
                    while (true) {
                        val status =
                            downloads.query(DownloadManager.Query().setFilterById(id)).use { cursor
                                ->
                                require(cursor.moveToFirst()) { "下载记录已失效，请重新下载" }
                                val status =
                                    cursor.getInt(
                                        cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)
                                    )
                                val bytes =
                                    cursor.getLong(
                                        cursor.getColumnIndexOrThrow(
                                            DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR
                                        )
                                    )
                                val total =
                                    cursor.getLong(
                                        cursor.getColumnIndexOrThrow(
                                            DownloadManager.COLUMN_TOTAL_SIZE_BYTES
                                        )
                                    )
                                mutable.update {
                                    it.copy(
                                        bytes = bytes,
                                        total = total.takeIf { n -> n > 0 } ?: candidate?.size ?: 0,
                                        paused = status == DownloadManager.STATUS_PAUSED,
                                    )
                                }
                                status
                            }
                        coroutineContext.ensureActive()
                        when (status) {
                            DownloadManager.STATUS_SUCCESSFUL -> {
                                mutable.update {
                                    it.copy(phase = UpdatePhase.VERIFYING, message = null)
                                }
                                val asset = requireNotNull(candidate)
                                val file = updateFile()
                                verifyUpdateFile(file, asset)
                                val candidateIdentity = archiveIdentity(file)
                                val installed = installedIdentity()
                                if (
                                    restoring &&
                                        candidateIdentity.packageName == installed.packageName &&
                                        candidateIdentity.versionCode <= installed.versionCode &&
                                        candidateIdentity.signers == installed.signers
                                ) {
                                    downloads.remove(id)
                                    saved.edit().clear().commit()
                                    downloadId = 0
                                    autoInstall = false
                                    mutable.update {
                                        it.copy(phase = UpdatePhase.IDLE, visible = false)
                                    }
                                    return@launch
                                }
                                validateUpdateIdentity(installed, candidateIdentity)
                                coroutineContext.ensureActive()
                                mutable.update { it.copy(phase = UpdatePhase.READY) }
                                return@launch
                            }
                            DownloadManager.STATUS_FAILED -> error("下载失败，请检查网络后重试")
                        }
                        delay(500)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    coroutineContext.ensureActive()
                    autoInstall = false
                    mutable.update {
                        it.copy(phase = UpdatePhase.ERROR, message = e.message ?: "安装包校验失败")
                    }
                }
            }
    }

    internal fun cancelDownload() {
        viewModelScope.launch(Dispatchers.IO) {
            operation.withLock {
                monitor?.cancel()
                autoInstall = false
                if (downloadId > 0) downloads.remove(downloadId)
                downloadId = 0
                saved.edit().clear().commit()
                mutable.update {
                    it.copy(phase = UpdatePhase.IDLE, bytes = 0, total = 0, message = null)
                }
            }
        }
    }

    private fun identity(info: PackageInfo): ApkIdentity {
        val signers =
            info.signingInfo
                ?.apkContentsSigners
                .orEmpty()
                .map { signature ->
                    MessageDigest.getInstance("SHA-256")
                        .digest(signature.toByteArray())
                        .joinToString("") { "%02x".format(it) }
                }
                .toSet()
        return ApkIdentity(info.packageName, info.longVersionCode, signers)
    }

    private fun installedIdentity() =
        identity(
            app.packageManager.getPackageInfo(
                app.packageName,
                PackageManager.GET_SIGNING_CERTIFICATES,
            )
        )

    private fun archiveIdentity(file: File) =
        identity(
            app.packageManager.getPackageArchiveInfo(
                file.absolutePath,
                PackageManager.GET_SIGNING_CERTIFICATES,
            ) ?: error("无法读取安装包，请重新下载")
        )

    internal fun install() {
        viewModelScope.launch {
            try {
                val file =
                    withContext(Dispatchers.IO) {
                        val file = updateFile()
                        verifyUpdateFile(file, requireNotNull(candidate))
                        validateUpdateIdentity(installedIdentity(), archiveIdentity(file))
                        file
                    }
                val uri = FileProvider.getUriForFile(app, "${app.packageName}.updates", file)
                app.startActivity(
                    Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(uri, "application/vnd.android.package-archive")
                        clipData = ClipData.newRawUri("更新安装包", uri)
                        addFlags(
                            Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION
                        )
                    }
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message(e.message ?: "无法打开系统安装器")
            }
        }
    }
}
