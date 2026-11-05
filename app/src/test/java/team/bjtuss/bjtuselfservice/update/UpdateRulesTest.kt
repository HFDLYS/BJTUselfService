package team.bjtuss.bjtuselfservice.update

import java.io.File
import java.security.MessageDigest
import org.junit.Assert.*
import org.junit.Test
import team.bjtuss.bjtuselfservice.repository.Asset
import team.bjtuss.bjtuselfservice.repository.GitHubRelease

class UpdateRulesTest {
    @Test
    fun comparesNumericVersionsAndPrereleases() {
        assertTrue(isNewerVersion("v1.10.0", "v1.9.9"))
        assertTrue(isNewerVersion("v0.0.2", "v0.0.1"))
        assertTrue(isNewerVersion("v1.9.0", "v1.9.0-rc.2"))
        assertTrue(isNewerVersion("v1.9.0-rc.10", "v1.9.0-rc.2"))
        assertFalse(isNewerVersion("v1.9.0-rc.1", "v1.9.0"))
        assertFalse(isNewerVersion("v1.9", "v1.9.0"))
        assertFalse(isNewerVersion("main", "v1.9.0"))
    }

    @Test
    fun selectsReleaseApkWithoutPickingDebugOrWrongAbi() {
        val assets =
            listOf(
                Asset("debug-arm64.apk", "https://github.com/a/debug.apk", 5),
                Asset("release-x86.apk", "https://github.com/a/x86.apk", 5),
                Asset("release-arm64.apk", "http://github.com/a/unsafe.apk", 5),
                Asset("release-arm64-v8a.apk", "https://github.com/a/arm64.apk", 5),
            )
        val release = GitHubRelease(1, "v2.0", null, null, "https://github.com/a", "", "", assets)
        assertEquals(assets.last(), selectUpdateApk(release))
    }

    @Test
    fun rejectsWrongPackageSignatureAndDowngrade() {
        val installed = ApkIdentity("example.test", 1, setOf("A"))
        validateUpdateIdentity(installed, installed.copy(versionCode = 2))
        for (bad in
            listOf(
                installed.copy(packageName = "example.production", versionCode = 2),
                installed.copy(versionCode = 2, signers = setOf("B")),
                installed,
            )) {
            assertThrows(IllegalArgumentException::class.java) {
                validateUpdateIdentity(installed, bad)
            }
        }
    }

    @Test
    fun detectsTruncationAndTamperingBeforeInstallation() {
        val file = File.createTempFile("app-update", ".apk")
        try {
            file.writeText("signed-package-fixture")
            val digest =
                MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") {
                    "%02x".format(it)
                }
            val asset =
                Asset(
                    "release.apk",
                    "https://github.com/a/release.apk",
                    file.length(),
                    "sha256:$digest",
                )
            verifyUpdateFile(file, asset)
            assertThrows(IllegalArgumentException::class.java) {
                verifyUpdateFile(file, asset.copy(size = file.length() + 1))
            }
            assertThrows(IllegalArgumentException::class.java) {
                verifyUpdateFile(file, asset.copy(digest = "sha256:" + "0".repeat(64)))
            }
        } finally {
            file.delete()
        }
    }
}
