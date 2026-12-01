package com.jinisoft.jinimemo.model

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException

/**
 * 온디바이스 Gemma 4 모델 — 이 앱에 두는 파일, 다른 지니 앱과 나눠 주는 provider,
 * 그리고 다른 지니 앱의 창구를 읽는 규칙.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ModelShareTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun store(): ModelStore {
        val s = ModelStore(context)
        s.delete()
        return s
    }

    /** 실제 모델 크기만큼(디스크는 sparse) 파일을 만들어 둡니다. */
    private fun writeModel(s: ModelStore, bytes: Long = ModelStatus.MIN_BYTES + 1_048_576L) {
        s.dir.mkdirs()
        java.io.RandomAccessFile(s.file, "rw").use { it.setLength(bytes) }
    }

    /* ---------------- 모델 파일 ---------------- */

    @Test
    fun noModelMeansNotReady() {
        val s = store()
        val status = s.status()
        assertFalse(status.ready)
        assertEquals(0L, status.sizeBytes)
        assertTrue("설정 화면에는 '모델 없음'으로 보여야 합니다", status.summary.contains("모델 없음"))
    }

    @Test
    fun savedModelIsReadyAndReportsItsSize() {
        val s = store()
        s.dir.mkdirs()
        s.file.writeBytes(ByteArray(4096))
        assertTrue("정해 둔 크기보다 크면 준비 완료", s.status(minBytes = 1024).ready)
        assertFalse("아직 작으면(받는 중) 준비 완료가 아닙니다", s.status(minBytes = 1_000_000).ready)
        assertEquals(4096L, s.status().sizeBytes)
        s.delete()
        assertFalse(s.status(minBytes = 1024).ready)
    }

    @Test
    fun importFromStreamWritesTheModelFile() {
        val s = store()
        val payload = ByteArray(4096) { it.toByte() }
        s.importFrom(payload.inputStream(), payload.size.toLong(), minBytes = 1024L)
        assertTrue(s.file.isFile)
        assertEquals(payload.size.toLong(), s.file.length())
        s.delete()
    }

    @Test
    fun importRejectsFileThatIsTooSmall() {
        val s = store()
        val small = ByteArray(1024)
        val error = runCatching { s.importFrom(small.inputStream(), small.size.toLong()) }.exceptionOrNull()
        assertTrue("받다 만 파일은 거부해야 합니다", error is IOException)
        s.delete()
    }

    @Test
    fun modelLivesInTheSameFolderAndNameAsTheOtherJiniApps() {
        val s = store()
        assertEquals(ModelStore.DIR_NAME, s.dir.name)
        assertEquals(ModelStatus.FILE_NAME, s.file.name)
        assertEquals("gemma4.task", ModelStatus.FILE_NAME)
    }

    /* ---------------- 다른 앱의 창구 읽기 ---------------- */

    @Test
    fun statusRowIsReadFromCursorColumns() {
        val columns = listOf("model_id", "file_name", "size_bytes", "ready", "version")
        val values = listOf<String?>("gemma-4-liteRT", "gemma4.task", "582000000", "1", "1")
        val status = ModelShare.parseStatus(columns, values)
        assertTrue(status.ready)
        assertEquals(582000000L, status.sizeBytes)
        assertEquals("582MB", status.sizeLabel)
        assertEquals(ModelStatus.MODEL_ID, status.modelId)
        assertEquals("1", status.version)
    }

    @Test
    fun statusRowWithReadyZeroIsNotReady() {
        val columns = listOf("model_id", "file_name", "size_bytes", "ready")
        val status = ModelShare.parseStatus(columns, listOf(null, null, null, "0"))
        assertFalse(status.ready)
        assertEquals(ModelStatus.MODEL_ID, status.modelId)
    }

    @Test
    fun browserListingRowIsReadAsAModel() {
        val columns = listOf("name", "size", "mime")
        val status = ModelShare.parseListing(
            columns,
            listOf("gemma3-1b-it-int4.task", "582000000", "application/x-tflite-task"),
            source = "com.ryujini.cleanshieldbrowser.modelshare"
        )
        assertNotNull(status)
        assertTrue(status!!.ready)
        assertEquals("gemma3-1b-it-int4.task", status.fileName)
        assertEquals("gemma3-1b-it-int4", status.modelId)
        assertEquals("com.ryujini.cleanshieldbrowser.modelshare", status.source)
    }

    @Test
    fun listingIgnoresFilesThatAreNotModelsOrTooSmall() {
        val columns = listOf("name", "size", "mime")
        assertNull("모델 확장자가 아니면 건너뜁니다", ModelShare.parseListing(columns, listOf("notes.txt", "600000000", "text/plain")))
        assertNull("받다 만 파일은 건너뜁니다", ModelShare.parseListing(columns, listOf("gemma4.task", "1024", "application/octet-stream")))
    }

    @Test
    fun everyJiniAppKnowsTheOthers() {
        val authorities = ModelShare.AUTHORITIES
        assertTrue(
            "지니브라우저·장기·자막·포토·메모의 공유 주소를 모두 알아야 합니다",
            authorities.containsAll(
                listOf(
                    "com.ryujini.cleanshieldbrowser.modelshare",
                    "com.ryujini.jinijanggi.modelshare",
                    "com.ryujini.jakolivesubtitle.modelshare",
                    "com.ryujini.jiniphoto.modelshare",
                    ModelShare.SELF_AUTHORITY
                )
            )
        )
        for (authority in authorities) {
            assertTrue("$authority 는 .modelshare 규칙을 따라야 합니다", authority.endsWith(ModelShare.AUTHORITY_SUFFIX))
        }
        assertEquals("이 앱의 주소는 applicationId 규칙을 따릅니다", "com.jinisoft.jinimemo.modelshare", ModelShare.SELF_AUTHORITY)
    }

    @Test
    fun sharedModelKnowsWhichAppItComesFrom() {
        val shared = SharedModel(
            authority = "com.ryujini.jinijanggi.modelshare",
            status = ModelStatus(ready = true, sizeBytes = 582_000_000L)
        )
        assertEquals("지니장기", shared.label)
        assertEquals("582MB", shared.sizeLabel)
    }

    @Test
    fun thisAppDoesNotShareWithItself() {
        val shared = ModelShare.findShared(context, selfAuthority = JiniModelShareProvider.AUTHORITY_SELF)
        assertNull("자기 자신은 공유 대상에서 뺍니다", shared)
    }

    /* ---------------- 이 앱의 창구(provider) ---------------- */

    @Test
    fun providerServesStatusListingAndModelFile() {
        val s = ModelStore(context)
        s.delete()
        val provider = Robolectric.buildContentProvider(JiniModelShareProvider::class.java).create().get()

        // 모델이 없을 때: status 는 ready=0, 목록은 비어 있고, 파일은 열리지 않습니다.
        val empty = provider.query(ModelShare.statusUri(JiniModelShareProvider.AUTHORITY_SELF), null, null, null, null)!!
        assertTrue(empty.moveToFirst())
        assertEquals(0, empty.getInt(empty.getColumnIndex("ready")))
        empty.close()

        val emptyList = provider.query(ModelShare.modelsUri(JiniModelShareProvider.AUTHORITY_SELF), null, null, null, null)!!
        assertFalse("모델이 없으면 목록도 비어야 합니다", emptyList.moveToFirst())
        emptyList.close()

        val notFound = runCatching {
            provider.openFile(ModelShare.modelUri(JiniModelShareProvider.AUTHORITY_SELF), "r")
        }.exceptionOrNull()
        assertTrue("모델이 없으면 열리지 않아야 합니다", notFound is java.io.FileNotFoundException)

        // 모델 파일을 두면 status·목록에 크기가 나오고, 이름으로도 열 수 있습니다.
        val size = ModelStatus.MIN_BYTES + 1_048_576L
        writeModel(s, size)
        val withModel = provider.query(ModelShare.statusUri(JiniModelShareProvider.AUTHORITY_SELF), null, null, null, null)!!
        assertTrue(withModel.moveToFirst())
        assertEquals(size, withModel.getLong(withModel.getColumnIndex("size_bytes")))
        assertEquals(ModelStatus.FILE_NAME, withModel.getString(withModel.getColumnIndex("file_name")))
        withModel.close()

        val listing = provider.query(ModelShare.modelsUri(JiniModelShareProvider.AUTHORITY_SELF), null, null, null, null)!!
        assertTrue("모델이 있으면 목록에 한 줄이 나와야 합니다", listing.moveToFirst())
        assertEquals(ModelStatus.FILE_NAME, listing.getString(listing.getColumnIndex("name")))
        assertEquals(size, listing.getLong(listing.getColumnIndex("size")))
        listing.close()

        // (모델이 있을 때의 openFile 은 실기기에서 ParcelFileDescriptor.open 으로 열립니다.
        //  Robolectric 은 java.io.FileDescriptor 내부 필드 접근을 막아 여기서는 검증하지 않습니다.)
        s.delete()
    }

    @Test
    fun providerRejectsReadOfAnotherModelName() {
        val s = ModelStore(context)
        s.delete()
        writeModel(s)
        val provider = Robolectric.buildContentProvider(JiniModelShareProvider::class.java).create().get()
        val error = runCatching {
            provider.openFile(ModelShare.modelFileUri(JiniModelShareProvider.AUTHORITY_SELF, "다른모델.task"), "r")
        }.exceptionOrNull()
        assertTrue(error is java.io.FileNotFoundException)
        s.delete()
    }

    @Test
    fun providerOnlyAnswersTheAgreedPaths() {
        val provider = Robolectric.buildContentProvider(JiniModelShareProvider::class.java).create().get()
        val uri = android.net.Uri.parse("content://${JiniModelShareProvider.AUTHORITY_SELF}/무엇")
        assertNull("약속에 없는 경로는 답하지 않습니다", provider.query(uri, null, null, null, null))
    }

    @Test
    fun providerIsReachableUnderBothAuthorities() {
        assertEquals("com.jinisoft.jinimemo.modelshare", JiniModelShareProvider.AUTHORITY_SELF)
        assertEquals("com.ryujini.jinimemo.modelshare", JiniModelShareProvider.AUTHORITY_ALIAS)
        assertEquals(
            "권한 이름은 다른 지니 앱과 같아야 합니다",
            "com.ryujini.permission.JINI_MODEL_SHARE",
            ModelShare.PERMISSION
        )
    }

    @Test
    fun modelFileWrittenAnywhereElseIsIgnored() {
        val s = store()
        File(context.filesDir, "다른곳.task").writeBytes(ByteArray(4096))
        assertFalse("모델 폴더 밖의 파일은 모델로 보지 않습니다", s.status(minBytes = 1024).ready)
    }
}
