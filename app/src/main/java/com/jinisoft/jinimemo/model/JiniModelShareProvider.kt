package com.jinisoft.jinimemo.model

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.jinisoft.jinimemo.BuildConfig
import java.io.File
import java.io.FileNotFoundException

/**
 * 이 앱이 내려받아 둔 온디바이스 Gemma 4 모델을 같은 서명 키의 다른 지니 앱에 나눠 주는 provider.
 *
 *   content://com.jinisoft.jinimemo.modelshare/status        → model_id, file_name, size_bytes, ready(1/0), version
 *   content://com.jinisoft.jinimemo.modelshare/models        → name, size, mime   (지니브라우저 창구 모양)
 *   content://com.jinisoft.jinimemo.modelshare/model         → openFile(uri, "r") 로 읽기 전용 파일
 *   content://com.jinisoft.jinimemo.modelshare/model/<이름>  → 같은 파일(이름으로 고를 때)
 *
 * `com.ryujini.permission.JINI_MODEL_SHARE` 는 protectionLevel=signature 라서,
 * 같은 릴리스 서명 키로 서명된 지니 앱만 이 provider 를 읽을 수 있습니다.
 * 모델이 없거나 내려받는 중이면 status 가 ready=0 이고 model 은 열리지 않습니다.
 */
class JiniModelShareProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    private fun store(): ModelStore = ModelStore(requireNotNull(context))

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? {
        val segments = uri.pathSegments
        val head = segments.firstOrNull() ?: return null
        return when (head) {
            "status" -> if (segments.size == 1) statusCursor(projection) else null
            "models" -> if (segments.size == 1) listingCursor(projection) else null
            else -> null
        }
    }

    /** `/status` — 앱마다 같은 다섯 열. */
    private fun statusCursor(projection: Array<out String>?): Cursor {
        val columns = projection?.takeIf { it.isNotEmpty() }?.toList() ?: COLUMNS.toList()
        val status = store().status()
        val values = columns.map { column ->
            when (column) {
                "model_id" -> status.modelId
                "file_name" -> status.fileName
                "size_bytes" -> status.sizeBytes
                "ready" -> if (status.ready) 1 else 0
                "version" -> status.version
                else -> null
            }
        }
        return MatrixCursor(columns.toTypedArray(), 1).apply { addRow(values.toTypedArray()) }
    }

    /** `/models` — 지니브라우저가 읽는 목록(`name, size, mime`). */
    private fun listingCursor(projection: Array<out String>?): Cursor {
        val columns = projection?.takeIf { it.isNotEmpty() }?.toList() ?: LISTING_COLUMNS.toList()
        val status = store().status()
        val cursor = MatrixCursor(columns.toTypedArray())
        if (!status.ready) return cursor
        val values = columns.map { column ->
            when (column) {
                "name" -> status.fileName
                "size" -> status.sizeBytes
                "mime" -> mimeOf(status.fileName)
                "model_id" -> status.modelId
                "ready" -> 1
                "version" -> status.version
                else -> null
            }
        }
        cursor.addRow(values.toTypedArray())
        return cursor
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val segments = uri.pathSegments
        if (segments.firstOrNull() != "model") throw FileNotFoundException("모델 파일 경로만 열 수 있습니다: $uri")
        if (mode != "r" && mode != "rt") throw IllegalArgumentException("읽기 전용(\"r\")으로만 열 수 있습니다: $mode")
        val wanted = segments.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
            ?: uri.getQueryParameter("id")?.trim()?.takeIf { it.isNotEmpty() }
        val store = store()
        val file: File = store.file
        if (!file.isFile) throw FileNotFoundException("모델이 아직 없습니다")
        if (wanted != null && wanted != ModelStatus.FILE_NAME && wanted != ModelStatus.MODEL_ID) {
            throw FileNotFoundException("그런 모델이 없습니다: $wanted")
        }
        if (file.length() < ModelStatus.MIN_BYTES) throw FileNotFoundException("모델을 아직 받는 중입니다")
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun getType(uri: Uri): String? = when (uri.pathSegments.firstOrNull()) {
        "status" -> "vnd.android.cursor.item/vnd.ryujini.gemma"
        "models" -> "vnd.android.cursor.dir/vnd.ryujini.model"
        "model" -> mimeOf(uri.pathSegments.getOrNull(1).orEmpty())
        else -> null
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?
    ): Int = 0

    companion object {
        /** `/status` 커서의 열 순서. 계약이므로 바꾸지 않습니다. */
        val COLUMNS = arrayOf("model_id", "file_name", "size_bytes", "ready", "version")

        /** `/models` 목록의 열. 지니브라우저와 같은 모양입니다. */
        val LISTING_COLUMNS = arrayOf("name", "size", "mime")

        const val AUTHORITY_SELF = ModelShare.SELF_AUTHORITY
        const val AUTHORITY_ALIAS = ModelShare.SELF_ALIAS_AUTHORITY

        /** 앱 버전은 모델 형식이 아니라 창구를 여는 앱의 버전을 알려 줍니다. */
        val VERSION: String get() = BuildConfig.VERSION_NAME

        fun mimeOf(fileName: String): String = when (fileName.substringAfterLast('.', "").lowercase()) {
            "task" -> "application/x-tflite-task"
            "tflite" -> "application/x-tflite"
            "litertlm" -> "application/x-litertlm"
            "onnx" -> "application/onnx"
            else -> "application/octet-stream"
        }
    }
}
