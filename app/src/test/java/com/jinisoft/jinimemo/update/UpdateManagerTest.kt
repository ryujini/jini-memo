package com.jinisoft.jinimemo.update

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * 새 버전 미리 받기에서 파일·기억(`SharedPreferences`)·설치 인텐트를 다루는 부분.
 * `DownloadManager` 없이 앱 전용 폴더(`cacheDir/updates`)와 `FileProvider` 만 씁니다.
 */
@RunWith(RobolectricTestRunner::class)
class UpdateManagerTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun fakeApk(version: String): java.io.File =
        UpdateManager.apkFile(context, version).apply {
            parentFile?.mkdirs()
            writeBytes(byteArrayOf(0x50, 0x4B, 0x03, 0x04))
        }

    @Test
    fun `다 받은 버전과 파일 자리를 함께 기억한다`() {
        val file = fakeApk("9.9.9")
        UpdateManager.rememberReady(context, "9.9.9")
        assertEquals("9.9.9", UpdateManager.readyVersion(context))
        assertEquals(file.absolutePath, UpdateManager.downloadedFile(context, "9.9.9")?.absolutePath)
    }

    @Test
    fun `파일이 지워졌으면 준비된 버전으로 보지 않는다`() {
        UpdateManager.rememberReady(context, "8.8.8")
        UpdateManager.apkFile(context, "8.8.8").delete()
        assertNull(UpdateManager.readyVersion(context))
    }

    @Test
    fun `나중에를 누른 그 버전은 다시 묻지 않는다`() {
        UpdateManager.defer(context, "1.1.6")
        assertTrue(UpdateManager.isDeferred(context, "1.1.6"))
        assertFalse(UpdateManager.isDeferred(context, "1.1.7"))
    }

    @Test
    fun `설치 인텐트는 앱 전용 폴더의 APK 를 가리킨다`() {
        val file = fakeApk("1.1.7")
        val intent = UpdateManager.installIntent(context, file)
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals("application/vnd.android.package-archive", intent.type)
        assertTrue(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertTrue(intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
        val uri = intent.data
        assertNotNull(uri)
        assertTrue(uri.toString().startsWith("content://"))
        assertTrue(uri.toString().contains("updates"))
    }

    @Test
    fun `새 버전을 받으면 예전 APK 는 지운다`() {
        val old = fakeApk("1.1.4")
        val fresh = fakeApk("1.1.7")
        UpdateManager.rememberReady(context, "1.1.7")
        assertFalse(old.exists())
        assertTrue(fresh.exists())
    }

    @Test
    fun `APK 이름은 버전을 따른다`() {
        assertEquals("jini-memo-v1.1.6.apk", UpdateManager.apkName("1.1.6"))
    }
}
