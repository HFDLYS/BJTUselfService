package team.bjtuss.bjtuselfservice.update

import android.os.Environment
import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class UpdateFileProviderTest {
    @Test
    fun sharesOnlyTheDedicatedUpdateDirectory() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val root = requireNotNull(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS))
        val apk = File(root, "updates/provider-boundary-test.apk")
        val other = File(root, "outside-update-folder.txt")
        apk.parentFile!!.mkdirs()
        try {
            apk.writeText("fixture")
            other.writeText("private")
            val authority = "${context.packageName}.updates"
            val uri = FileProvider.getUriForFile(context, authority, apk)
            assertEquals(authority, uri.authority)
            assertEquals(
                "fixture",
                context.contentResolver.openInputStream(uri)!!.bufferedReader().use {
                    it.readText()
                },
            )
            assertThrows(IllegalArgumentException::class.java) {
                FileProvider.getUriForFile(context, authority, other)
            }
        } finally {
            apk.delete()
            other.delete()
        }
    }
}
