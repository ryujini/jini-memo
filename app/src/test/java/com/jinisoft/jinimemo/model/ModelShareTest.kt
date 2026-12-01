package com.jinisoft.jinimemo.model

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.io.IOException

/**
 * 온디바이스 Qwen2.5-1.5B 모델 — 이 앱에 두는 파일, 다른 지니 앱과 나눠 주는 provider 계약,
 * 그리고 다른 지니 앱의 창구를 읽는 규칙.
 *
 * 안드로이드 기기 없이 임시 폴더로 확인합니다(모델 저장소는 폴더만 받습니다).
 */
class ModelShareTest {

    private lateinit var root: File

    @Before
    fun setUp() {
        root = File.createTempFile("jini-model", "").let { file ->
            file.delete()
            File(file.parentFile, file.name + "-dir").apply { mkdirs() }
        }
    }

    @After
    fun tearDown() {
        root.deleteRecursively()
    }

    private fun store(): ModelStore = ModelStore(root).apply { delete() }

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
        assertFalse("실패해도 반쪽 파일을 남기지 않습니다", s.file.exists())
        s.delete()
    }

    @Test
    fun failedImportKeepsTheModelThatWasAlreadyThere() {
        val s = store()
        writeModel(s)
        val before = s.file.length()
        runCatching { s.importFrom(ByteArray(10).inputStream(), minBytes = ModelStatus.MIN_BYTES) }
        assertEquals("실패한 내려받기가 기존 모델을 지우면 안 됩니다", before, s.file.length())
        s.delete()
    }

    @Test
    fun modelLivesInTheSameFolderAndNameAsTheOtherJiniApps() {
        val s = store()
        assertEquals("모델 폴더 이름은 다른 지니 앱과 같습니다", "models", ModelStore.DIR_NAME)
        assertEquals("모델 파일은 그 폴더 안에 있습니다", s.dir, s.file.parentFile)
        assertEquals(ModelStatus.FILE_NAME, s.file.name)
        assertEquals("qwen2.5-1.5b-instruct-q8.task", ModelStatus.FILE_NAME)
        assertEquals("qwen2.5-1.5b-instruct", ModelStatus.MODEL_ID)
    }

    @Test
    fun modelFileWrittenAnywhereElseIsIgnored() {
        val s = store()
        File(root.parentFile, "다른곳.task").writeBytes(ByteArray(4096))
        assertFalse("모델 폴더 밖의 파일은 모델로 보지 않습니다", s.status(minBytes = 1024).ready)
    }

    @Test
    fun theSharedModelIsTheQwenOneAllFiveAppsAgreeOn() {
        assertEquals("Qwen2.5-1.5B Instruct", ModelStatus.LABEL)
        assertEquals("약 1.6GB", ModelStatus.SIZE_LABEL)
        assertTrue(ModelStore.DEFAULT_URL.contains("Qwen2.5-1.5B-Instruct"))
        assertTrue(ModelStatus.MIN_BYTES >= 300L * 1024 * 1024)
    }

    @Test
    fun sizeTextReadsLikeTheSettingsScreen() {
        assertEquals("555MB", ModelStatus.sizeText(555_000_000L))
        assertEquals("1.6GB", ModelStatus.sizeText(1_600_000_000L))
        assertEquals("", ModelStatus.sizeText(0L))
    }

    /* ---------------- 다른 앱의 창구 읽기 ---------------- */

    @Test
    fun statusRowIsReadFromCursorColumns() {
        val columns = listOf("model_id", "file_name", "size_bytes", "ready", "version")
        val values = listOf<String?>("qwen2.5-1.5b-instruct", "qwen2.5-1.5b-instruct-q8.task", "1600000000", "1", "2")
        val status = ModelShare.parseStatus(columns, values)
        assertTrue(status.ready)
        assertEquals(1_600_000_000L, status.sizeBytes)
        assertEquals("1.6GB", status.sizeLabel)
        assertEquals(ModelStatus.MODEL_ID, status.modelId)
        assertEquals("2", status.version)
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
            listOf("qwen2.5-1.5b-instruct-q8.task", "1600000000", "application/x-tflite-task"),
            source = "com.ryujini.cleanshieldbrowser.modelshare"
        )
        assertTrue(status != null && status.ready)
        assertEquals("qwen2.5-1.5b-instruct-q8.task", status!!.fileName)
        assertEquals("qwen2.5-1.5b-instruct-q8", status.modelId)
        assertEquals("com.ryujini.cleanshieldbrowser.modelshare", status.source)
    }

    @Test
    fun listingIgnoresFilesThatAreNotModelsOrTooSmall() {
        val columns = listOf("name", "size", "mime")
        assertNull("모델 확장자가 아니면 건너뜁니다", ModelShare.parseListing(columns, listOf("notes.txt", "600000000", "text/plain")))
        assertNull("받다 만 파일은 건너뜁니다", ModelShare.parseListing(columns, listOf("qwen2.5-1.5b-instruct-q8.task", "1024", "application/octet-stream")))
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
    fun thisAppDoesNotAskItselfForAModel() {
        val peers = ModelShare.peers()
        assertEquals("브라우저·장기·자막·포토 네 앱에 물어봅니다", 4, peers.size)
        assertFalse("자기 자신은 묻지 않습니다", peers.any { it.authority == ModelShare.SELF_AUTHORITY })
        assertFalse("이름 규칙의 자기 주소도 묻지 않습니다", peers.any { it.authority == ModelShare.SELF_ALIAS_AUTHORITY })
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

    /* ---------------- 이 앱의 창구(provider) 계약 ---------------- */

    @Test
    fun providerAnswersOnlyTheAgreedPaths() {
        assertEquals(
            JiniModelShareProvider.PathKind.STATUS,
            JiniModelShareProvider.pathKind(listOf("status"))
        )
        assertEquals(
            JiniModelShareProvider.PathKind.LISTING,
            JiniModelShareProvider.pathKind(listOf("models"))
        )
        assertEquals(
            JiniModelShareProvider.PathKind.MODEL,
            JiniModelShareProvider.pathKind(listOf("model"))
        )
        assertEquals(
            JiniModelShareProvider.PathKind.MODEL,
            JiniModelShareProvider.pathKind(listOf("model", "qwen2.5-1.5b-instruct-q8.task"))
        )
        assertNull("약속에 없는 경로는 답하지 않습니다", JiniModelShareProvider.pathKind(listOf("무엇")))
        assertNull("status 아래 하위 경로는 없습니다", JiniModelShareProvider.pathKind(listOf("status", "x")))
        assertNull("경로가 없으면 답하지 않습니다", JiniModelShareProvider.pathKind(emptyList()))
    }

    @Test
    fun providerFindsTheModelNameFromPathOrId() {
        assertEquals(
            "qwen2.5-1.5b-instruct-q8.task",
            JiniModelShareProvider.wantedModelName(listOf("model", "qwen2.5-1.5b-instruct-q8.task"), null)
        )
        assertEquals(
            "qwen2.5-1.5b-instruct",
            JiniModelShareProvider.wantedModelName(listOf("model"), "qwen2.5-1.5b-instruct")
        )
        assertNull("이름을 주지 않으면 사용 중인 모델입니다", JiniModelShareProvider.wantedModelName(listOf("model"), null))
    }

    @Test
    fun statusCursorHoldsTheAgreedColumns() {
        val ready = ModelStatus(ready = true, sizeBytes = 582_000_000L)
        val row = JiniModelShareProvider.statusRow(null, ready)
        assertEquals(JiniModelShareProvider.COLUMNS.toList(), row.columns)
        assertEquals("준비됨은 1", 1, row.values?.get(3))
        assertEquals(582_000_000L, row.values?.get(2))

        val empty = JiniModelShareProvider.statusRow(null, ModelStatus.NONE)
        assertEquals("모델이 없으면 0", 0, empty.values?.get(3))
    }

    @Test
    fun listingCursorHasOneRowWhenTheModelIsReady() {
        val ready = ModelStatus(ready = true, sizeBytes = 582_000_000L)
        val row = JiniModelShareProvider.listingRow(null, ready)
        assertEquals(JiniModelShareProvider.LISTING_COLUMNS.toList(), row.columns)
        assertEquals(ModelStatus.FILE_NAME, row.values?.get(0))
        assertEquals(582_000_000L, row.values?.get(1))
        assertEquals("application/x-tflite-task", row.values?.get(2))

        val empty = JiniModelShareProvider.listingRow(null, ModelStatus.NONE)
        assertNull("모델이 없으면 목록은 비어 있어야 합니다", empty.values)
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

    /* ---------------- 예전 버전이 받아 둔 모델 ---------------- */

    @Test
    fun legacyOnDeviceModelIsFoundWithoutDownloadingAgain() {
        val legacyDir = File(root.parentFile, "ondevice").apply { mkdirs() }
        val legacyFile = File(legacyDir, ModelStatus.FILE_NAME)
        java.io.RandomAccessFile(legacyFile, "rw").use { it.setLength(ModelStatus.MIN_BYTES + 1024L) }

        val s = ModelStore(root, legacyFile)

        assertTrue(s.status().ready)
        assertEquals(legacyFile.absolutePath, s.currentFile()?.absolutePath)

        assertTrue(s.adoptLegacy())
        assertTrue(s.file.isFile)
        assertTrue(s.status().ready)
        legacyFile.delete()
        legacyDir.delete()
    }

    @Test
    fun adoptingLegacyDoesNothingWhenThereIsNoLegacyModel() {
        val s = ModelStore(root, File(root.parentFile, "ondevice/" + ModelStatus.FILE_NAME))
        assertFalse(s.adoptLegacy())
        assertFalse(s.file.exists())
    }

    @Test
    fun settingsPathIsAdoptedToo() {
        val picked = File(root.parentFile, "picked-model.task")
        java.io.RandomAccessFile(picked, "rw").use { it.setLength(ModelStatus.MIN_BYTES + 1024L) }

        val s = ModelStore(root, null)
        assertTrue(s.adoptLegacy(picked))
        assertTrue(s.file.isFile)
        picked.delete()
    }
}
