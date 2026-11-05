package team.bjtuss.bjtuselfservice.update

import java.io.File
import java.net.URI
import java.security.MessageDigest
import team.bjtuss.bjtuselfservice.repository.Asset
import team.bjtuss.bjtuselfservice.repository.GitHubRelease

internal const val MAX_UPDATE_BYTES = 256L * 1024 * 1024

internal fun isNewerVersion(latest: String, current: String): Boolean {
    fun parse(value: String): Pair<List<Long>, String?>? {
        if (value.length > 128) return null
        val match =
            Regex("^[vV]?(\\d+(?:\\.\\d+)*)(?:-([0-9A-Za-z.-]+))?(?:\\+[0-9A-Za-z.-]+)?$")
                .matchEntire(value.trim()) ?: return null
        val numbers = match.groupValues[1].split('.').map { it.toLongOrNull() ?: return null }
        return numbers to match.groupValues[2].ifEmpty { null }
    }
    val a = parse(latest) ?: return false
    val b = parse(current) ?: return false
    repeat(maxOf(a.first.size, b.first.size)) { index ->
        val comparison = (a.first.getOrElse(index) { 0 }).compareTo(b.first.getOrElse(index) { 0 })
        if (comparison != 0) return comparison > 0
    }
    if (a.second == b.second) return false
    if (a.second == null) return true
    if (b.second == null) return false
    val left = a.second!!.split('.')
    val right = b.second!!.split('.')
    repeat(minOf(left.size, right.size)) { index ->
        val x = left[index]
        val y = right[index]
        if (x != y) {
            val xn = x.toLongOrNull()
            val yn = y.toLongOrNull()
            return when {
                xn != null && yn != null -> xn > yn
                xn != null -> false
                yn != null -> true
                else -> x > y
            }
        }
    }
    return left.size > right.size
}

internal fun selectUpdateApk(release: GitHubRelease): Asset? =
    release.assets
        .filter {
            it.name.endsWith(".apk", true) &&
                !it.name.contains("debug", true) &&
                it.size in 1..MAX_UPDATE_BYTES
        }
        .filter {
            runCatching {
                    URI(it.downloadUrl).let { url ->
                        url.scheme == "https" &&
                            !url.host.isNullOrBlank() &&
                            url.userInfo == null &&
                            url.fragment == null
                    }
                }
                .getOrDefault(false)
        }
        .sortedByDescending { it.name.contains("arm64", true) }
        .firstOrNull {
            it.name.contains("arm64", true) ||
                !it.name.contains("x86", true) && !it.name.contains("armeabi", true)
        }

internal data class ApkIdentity(
    val packageName: String,
    val versionCode: Long,
    val signers: Set<String>,
)

internal fun validateUpdateIdentity(installed: ApkIdentity, candidate: ApkIdentity) {
    require(candidate.packageName == installed.packageName) { "安装包与当前应用不匹配，请使用对应版本的更新渠道" }
    require(candidate.versionCode > installed.versionCode) { "安装包不是更新版本" }
    require(installed.signers.isNotEmpty() && candidate.signers == installed.signers) {
        "安装包签名与当前应用不一致"
    }
}

internal fun verifyUpdateFile(file: File, asset: Asset) {
    require(file.isFile && file.length() == asset.size && file.length() in 1..MAX_UPDATE_BYTES) {
        "安装包不完整，请重新下载"
    }
    asset.digest?.let { digest ->
        require(digest.matches(Regex("sha256:[0-9a-fA-F]{64}"))) { "无法识别安装包校验信息" }
        val hash = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(8192)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                hash.update(buffer, 0, read)
            }
        }
        require(
            hash
                .digest()
                .joinToString("") { "%02x".format(it) }
                .equals(digest.substringAfter(':'), true)
        ) {
            "安装包校验失败，请重新下载"
        }
    }
}
