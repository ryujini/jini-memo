package com.jinisoft.jinimemo.model

import android.content.ContentResolver
import android.content.Context
import android.database.Cursor
import android.net.Uri
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * 온디바이스 Gemma 4 모델 하나를 이 앱 안에서 다루는 곳.
 *
 * 지니 앱들은 각자 같은 모델(수백 MB)을 내려받으면 용량이 네댓 배가 됩니다. 그래서
 *  · 처음 '온디바이스 Gemma 4'를 고른 앱이 한 번만 내려받아 `filesDir/models/` 에 두고,
 *  · 같은 릴리스 서명 키로 서명된 다른 지니 앱들은 [JiniModelShareProvider] 로 그 파일을
 *    그대로 넘겨받습니다(`content://<패키지>.modelshare/model`).
 *
 * 넘겨받은 앱은 자기 저장소에 한 벌 복사해 두고(추론 엔진이 파일 경로를 요구합니다),
 * 다시 다른 앱에 나눠 줍니다. 지니장기·지니브라우저·일영 한글자막·지니포토와 같은 규칙입니다.
 */
data class ModelStatus(
    val ready: Boolean,
    val modelId: String = MODEL_ID,
    val fileName: String = FILE_NAME,
    val sizeBytes: Long = 0L,
    val version: String = FORMAT_VERSION,
    val source: String = ""
) {
    val sizeLabel: String
        get() = sizeText(sizeBytes)

    /** 설정 화면에 한 줄로 보여 줄 안내. */
    val summary: String
        get() = when {
            ready && sizeLabel.isNotEmpty() -> "모델 준비됨 · $sizeLabel"
            ready -> "모델 준비됨"
            else -> "모델 없음 · 아직 내려받지 않았습니다"
        }

    companion object {
        /** 모델 형식이 바뀌면 올립니다. 다르면 다시 받도록 안내합니다. */
        const val FORMAT_VERSION = "1"
        const val MODEL_ID = "gemma-4-liteRT"
        const val FILE_NAME = "gemma4.task"

        /** 이보다 작으면 내려받다 만 파일로 봅니다. */
        const val MIN_BYTES = 50L * 1024 * 1024

        val NONE = ModelStatus(ready = false)

        /** 크기를 사람이 읽는 말로. (예: 555MB, 1.2GB) */
        fun sizeText(bytes: Long): String = when {
            bytes <= 0L -> ""
            bytes >= 1_000_000_000L -> "%.1fGB".format(bytes / 1_000_000_000.0)
            bytes >= 1_000_000L -> "%dMB".format(bytes / 1_000_000L)
            bytes >= 1_000L -> "%dKB".format(bytes / 1_000L)
            else -> "${bytes}B"
        }
    }
}

/** 다른 지니 앱이 나눠 줄 모델 하나(어느 앱이 무엇을 가졌는지). */
data class SharedModel(
    val authority: String,
    val status: ModelStatus
) {
    /** 설정 화면에 보여 줄 앱 이름. */
    val label: String get() = ModelShare.labelOf(authority)
    val sizeLabel: String get() = status.sizeLabel
}

/**
 * 모델 파일 한 벌을 이 앱 저장소에 두고 관리합니다.
 *
 * 폴더(File)만 받는 생성자를 두어, 안드로이드 없이(단위 테스트에서 임시 폴더로) 그대로 확인합니다.
 */
class ModelStore(private val root: File) {

    constructor(context: Context) : this(File(context.filesDir, DIR_NAME))

    val dir: File get() = root
    val file: File get() = File(dir, ModelStatus.FILE_NAME)
    private val partial: File get() = File(dir, ModelStatus.FILE_NAME + ".part")

    fun status(source: String = "local", minBytes: Long = ModelStatus.MIN_BYTES): ModelStatus {
        val f = file
        val ready = f.isFile && f.length() >= minBytes
        return ModelStatus(
            ready = ready,
            sizeBytes = if (f.isFile) f.length() else 0L,
            source = if (ready) source else ""
        )
    }

    fun ready(): Boolean = status().ready

    fun delete() {
        runCatching { file.delete() }
        runCatching { partial.delete() }
    }

    /** URL 에서 내려받아 모델 자리에 놓습니다. 도중에 실패하면 기존 모델은 그대로 둡니다. */
    fun download(url: String, onProgress: (Long, Long) -> Unit = { _, _ -> }): File {
        dir.mkdirs()
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 60_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", USER_AGENT)
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) throw IOException("모델 내려받기 실패(코드 $code)")
            val total = conn.contentLengthLong
            conn.inputStream.use { input ->
                save(input, total, ModelStatus.MIN_BYTES, onProgress)
            }
            return file
        } finally {
            conn.disconnect()
            runCatching { partial.delete() }
        }
    }

    /** 다른 앱(ContentProvider)이나 기기에 있는 파일에서 모델을 복사해 옵니다. */
    fun importFrom(
        input: InputStream,
        totalBytes: Long? = null,
        minBytes: Long = ModelStatus.MIN_BYTES,
        onProgress: (Long, Long) -> Unit = { _, _ -> }
    ): File {
        input.use { save(it, totalBytes ?: -1L, minBytes, onProgress) }
        return file
    }

    private fun save(input: InputStream, total: Long, minBytes: Long, onProgress: (Long, Long) -> Unit) {
        dir.mkdirs()
        runCatching { partial.delete() }
        var done = 0L
        partial.outputStream().use { out ->
            val buf = ByteArray(256 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                out.write(buf, 0, n)
                done += n
                onProgress(done, total)
            }
        }
        if (done < minBytes) {
            throw IOException("받은 모델이 너무 작습니다(${done / 1024}KB)")
        }
        if (total > 0 && done < total) {
            throw IOException("모델을 끝까지 받지 못했습니다(${done / 1_048_576}MB / ${total / 1_048_576}MB)")
        }
        if (file.exists()) file.delete()
        if (!partial.renameTo(file)) throw IOException("모델 파일을 저장하지 못했습니다")
    }

    companion object {
        const val DIR_NAME = "models"

        /**
         * 처음 내려받을 때 기본으로 쓰는 주소 — LiteRT 용 Gemma 3 1B int4 (555MB).
         * 지니장기·지니브라우저·일영 한글자막·지니포토와 같은 주소·같은 파일 이름을 씁니다.
         * 설정에서 주소를 바꾸거나, 기기에 받아 둔 모델 파일을 직접 불러올 수도 있습니다.
         */
        const val DEFAULT_URL =
            "https://huggingface.co/nikhil2024/gemma3-1b-it-litert-mirror/resolve/main/gemma3-1b-it-int4.task"

        const val DEFAULT_URL_LABEL = "Gemma 4 (LiteRT, 약 555MB)"

        const val USER_AGENT = "jini-memo-android"
    }
}

/**
 * 같은 서명 키로 서명된 다른 지니 앱이 나눠 주는 모델을 찾아 옵니다.
 *
 * 각 앱은 `content://<패키지>.modelshare/...` 를 열어 두고,
 * `com.ryujini.permission.JINI_MODEL_SHARE`(signature) 권한이 있는 앱에만 응답합니다.
 *
 * 지니 앱마다 창구 모양이 두 가지라서 둘 다 읽습니다(지니포토의 계약과 같은 방식).
 *  - `/status` → `model_id, file_name, size_bytes, ready, version` (지니장기 · 일영 한글자막 · 지니포토 · 지니메모)
 *  - `/models` → `name, size, mime` 목록 (지니브라우저, 일영 한글자막은 둘 다)
 * 파일은 `/model/<파일 이름>` → `/model?id=` → `/model` 중 열리는 쪽으로 받습니다.
 */
object ModelShare {

    const val AUTHORITY_SUFFIX = ".modelshare"
    const val PERMISSION = "com.ryujini.permission.JINI_MODEL_SHARE"

    /** 이 앱의 공유 주소. 규칙(`<applicationId>.modelshare`)을 그대로 따릅니다. */
    const val SELF_AUTHORITY = "com.jinisoft.jinimemo.modelshare"

    /**
     * 다른 지니 앱이 `com.ryujini.*` 이름 규칙으로 찾아올 때도 열리도록 함께 여는 주소.
     * (매니페스트에서 provider 하나에 두 authority 를 함께 답니다.)
     */
    const val SELF_ALIAS_AUTHORITY = "com.ryujini.jinimemo.modelshare"

    data class ShareApp(val label: String, val authority: String)

    /** 지금 기기에 설치될 수 있는 지니 앱들의 공유 주소. 순서가 곧 "먼저 찾아볼 순서"입니다. */
    val SHARE_APPS: List<ShareApp> = listOf(
        ShareApp("지니브라우저", "com.ryujini.cleanshieldbrowser$AUTHORITY_SUFFIX"),
        ShareApp("지니장기", "com.ryujini.jinijanggi$AUTHORITY_SUFFIX"),
        ShareApp("일영 한글자막", "com.ryujini.jakolivesubtitle$AUTHORITY_SUFFIX"),
        ShareApp("지니포토", "com.ryujini.jiniphoto$AUTHORITY_SUFFIX"),
        ShareApp("지니메모", SELF_AUTHORITY)
    )

    /** 지니 앱 다섯의 공유 주소(이 앱 포함). */
    val AUTHORITIES: List<String> = SHARE_APPS.map { it.authority }

    fun labelOf(authority: String?): String {
        val key = authority?.trim().orEmpty()
        return SHARE_APPS.firstOrNull { it.authority == key }?.label ?: key
    }

    fun isSelf(authority: String?): Boolean =
        authority == SELF_AUTHORITY || authority == SELF_ALIAS_AUTHORITY

    fun statusUri(authority: String): Uri = Uri.parse("content://$authority/status")
    fun modelsUri(authority: String): Uri = Uri.parse("content://$authority/models")
    fun modelUri(authority: String, id: String? = null): Uri {
        val base = "content://$authority/model"
        return Uri.parse(if (id.isNullOrBlank()) base else "$base?id=$id")
    }

    /** 파일 이름을 경로에 붙이는 모양(`/model/<파일 이름>`). 지니브라우저가 이 모양으로 읽습니다. */
    fun modelFileUri(authority: String, fileName: String): Uri {
        val base = Uri.parse("content://$authority/model")
        return if (fileName.isBlank()) base else base.buildUpon().appendPath(fileName).build()
    }

    /** 이 앱을 뺀, 물어볼 다른 지니 앱들(먼저 찾아볼 순서). */
    fun peers(selfAuthority: String? = SELF_AUTHORITY): List<ShareApp> =
        SHARE_APPS.filterNot { isSelf(it.authority) || it.authority == selfAuthority }

    /** 다른 앱이 나눠 줄 모델이 있는지 찾습니다. (이 앱 자신은 뺍니다.) */
    fun findShared(context: Context, selfAuthority: String? = SELF_AUTHORITY): SharedModel? {
        for (app in peers(selfAuthority)) {
            val status = queryStatus(context, app.authority) ?: queryListing(context, app.authority)
            if (status != null && status.ready) return SharedModel(app.authority, status)
        }
        return null
    }

    /** 그 주소의 `/status` 를 읽습니다. 앱이 없거나 권한이 없으면 null. */
    fun queryStatus(context: Context, authority: String): ModelStatus? = try {
        context.contentResolver.query(statusUri(authority), null, null, null, null)?.use { c ->
            if (!c.moveToFirst()) {
                ModelStatus(ready = false, source = authority)
            } else {
                parseStatus(columnNames(c), rowOf(c)).copy(source = authority)
            }
        }
    } catch (e: SecurityException) {
        null
    } catch (e: Exception) {
        null
    }

    /**
     * 그 주소의 `/models` 목록을 읽습니다(지니브라우저 모양).
     * 모델 id·준비 여부를 주지 않으므로 파일 이름에서 id 를 만들고, 가장 큰 모델 파일을 고릅니다.
     */
    fun queryListing(context: Context, authority: String): ModelStatus? = try {
        context.contentResolver.query(modelsUri(authority), null, null, null, null)?.use { c ->
            val columns = columnNames(c)
            var best: ModelStatus? = null
            while (c.moveToNext()) {
                val candidate = parseListing(columns, rowOf(c), authority) ?: continue
                val current = best
                if (current == null || candidate.sizeBytes > current.sizeBytes) best = candidate
            }
            best
        }
    } catch (e: SecurityException) {
        null
    } catch (e: Exception) {
        null
    }

    /** `/status` 커서 한 줄을 [ModelStatus] 로. (시험에서도 그대로 씁니다.) */
    fun parseStatus(columns: List<String>, values: List<String?>): ModelStatus {
        fun text(name: String): String {
            val i = columns.indexOf(name)
            return if (i >= 0 && i < values.size) values[i].orEmpty() else ""
        }
        val readyText = text("ready")
        return ModelStatus(
            ready = readyText == "1" || readyText.equals("true", ignoreCase = true),
            modelId = text("model_id").ifEmpty { ModelStatus.MODEL_ID },
            fileName = text("file_name").ifEmpty { ModelStatus.FILE_NAME },
            sizeBytes = text("size_bytes").toLongOrNull() ?: 0L,
            version = text("version").ifEmpty { ModelStatus.FORMAT_VERSION }
        )
    }

    /** `/models` 목록 한 줄(`name, size, mime`)을 [ModelStatus] 로. 모델 파일이 아니면 null. */
    fun parseListing(columns: List<String>, values: List<String?>, source: String = ""): ModelStatus? {
        fun text(name: String): String {
            val i = columns.indexOf(name)
            return if (i >= 0 && i < values.size) values[i].orEmpty() else ""
        }
        val name = text("name").substringAfterLast('/').trim()
        val size = text("size").toLongOrNull() ?: 0L
        if (name.isEmpty()) return null
        if (!looksLikeModel(name)) return null
        if (size < ModelStatus.MIN_BYTES) return null
        return ModelStatus(
            ready = true,
            modelId = name.substringBeforeLast('.'),
            fileName = name,
            sizeBytes = size,
            source = source
        )
    }

    /** 지니 앱들이 모델 파일로 보는 확장자. */
    val MODEL_EXTENSIONS = setOf("litertlm", "gguf", "ggml", "bin", "task", "tflite", "onnx", "model")

    fun looksLikeModel(fileName: String): Boolean =
        fileName.substringAfterLast('.', "").lowercase() in MODEL_EXTENSIONS

    /**
     * 다른 앱의 모델 파일을 이 앱 저장소로 복사해 옵니다.
     * 창구 모양이 앱마다 달라 `/model/<파일 이름>` → `/model?id=` → `/model` 순서로 시도합니다.
     */
    fun import(
        context: Context,
        shared: SharedModel,
        store: ModelStore,
        onProgress: (Long, Long) -> Unit = { _, _ -> }
    ): File {
        val resolver: ContentResolver = context.contentResolver
        val candidates = listOf(
            modelFileUri(shared.authority, shared.status.fileName),
            modelUri(shared.authority, shared.status.modelId),
            modelUri(shared.authority, null)
        ).distinct()
        var lastError: Exception? = null
        for (uri in candidates) {
            val pfd = try {
                resolver.openFileDescriptor(uri, "r")
            } catch (e: Exception) {
                lastError = e
                null
            } ?: continue
            return pfd.use { descriptor ->
                java.io.FileInputStream(descriptor.fileDescriptor).use { input ->
                    store.importFrom(
                        input,
                        shared.status.sizeBytes.takeIf { it > 0 },
                        onProgress = onProgress
                    )
                }
            }
        }
        throw IOException(
            "${shared.label}의 모델 파일을 열지 못했습니다" +
                (lastError?.message?.let { " ($it)" } ?: "")
        )
    }

    private fun columnNames(c: Cursor): List<String> =
        (0 until c.columnCount).map { c.getColumnName(it) }

    private fun rowOf(c: Cursor): List<String?> =
        (0 until c.columnCount).map { index -> if (c.isNull(index)) null else c.getString(index) }
}
