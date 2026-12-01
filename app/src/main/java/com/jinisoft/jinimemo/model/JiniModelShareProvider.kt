package com.jinisoft.jinimemo.model

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.FileNotFoundException

/**
 * 이 앱이 내려받아 둔 온디바이스 모델(Qwen2.5-1.5B)을 같은 서명 키의 다른 지니 앱에 나눠 주는 provider.
 *
 *   content://com.jinisoft.jinimemo.modelshare/status        → model_id, file_name, size_bytes, ready(1/0), version
 *   content://com.jinisoft.jinimemo.modelshare/models        → name, size, mime   (지니브라우저 창구 모양)
 *   content://com.jinisoft.jinimemo.modelshare/model         → openFile(uri, "r") 로 읽기 전용 파일
 *   content://com.jinisoft.jinimemo.modelshare/model/<이름>  → 같은 파일(이름으로 고를 때)
 *
 * `com.ryujini.permission.JINI_MODEL_SHARE` 는 protectionLevel=signature 라서,
 * 같은 릴리스 서명 키로 서명된 지니 앱만 이 provider 를 읽을 수 있습니다.
 * 모델이 없거나 아직 받는 중이면 status 가 ready=0 이고 model 은 열리지 않습니다.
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
        val status = store().status()
        return when (pathKind(uri.pathSegments)) {
            PathKind.STATUS -> cursor(statusRow(projection, status))
            PathKind.LISTING -> cursor(listingRow(projection, status))
            else -> null
        }
    }

    private fun cursor(row: Row): Cursor =
        MatrixCursor(row.columns.toTypedArray(), 1).apply {
            row.values?.let { addRow(it.toTypedArray()) }
        }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (pathKind(uri.pathSegments) != PathKind.MODEL) {
            throw FileNotFoundException("모델 파일 경로만 열 수 있습니다: $uri")
        }
        if (mode != "r" && mode != "rt") {
            throw IllegalArgumentException("읽기 전용(\"r\")으로만 열 수 있습니다: $mode")
        }
        val wanted = wantedModelName(uri.pathSegments, uri.getQueryParameter("id"))
        if (wanted != null && wanted != ModelStatus.FILE_NAME && wanted != ModelStatus.MODEL_ID) {
            throw FileNotFoundException("그런 모델이 없습니다: $wanted")
        }
        // 예전 자리(ondevice/)에 받아 둔 모델도 같은 모델로 나눠 줍니다.
        val file: File = store().currentFile() ?: throw FileNotFoundException("모델이 아직 없습니다")
        if (file.length() < ModelStatus.MIN_BYTES) throw FileNotFoundException("모델을 아직 받는 중입니다")
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun getType(uri: Uri): String? = when (pathKind(uri.pathSegments)) {
        PathKind.STATUS -> MIME_ITEM
        PathKind.LISTING -> MIME_DIR
        PathKind.MODEL -> mimeOf(uri.pathSegments.getOrNull(1).orEmpty())
        null -> null
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?
    ): Int = 0

    /** 창구 경로의 종류. 계약에 없는 경로는 null 입니다. */
    enum class PathKind { STATUS, LISTING, MODEL }

    companion object {
        /** `/status` 커서의 열 순서. 계약이므로 바꾸지 않습니다. */
        val COLUMNS = arrayOf("model_id", "file_name", "size_bytes", "ready", "version")

        /** `/models` 목록의 열. 지니브라우저와 같은 모양입니다. */
        val LISTING_COLUMNS = arrayOf("name", "size", "mime")

        const val AUTHORITY_SELF = ModelShare.SELF_AUTHORITY
        const val AUTHORITY_ALIAS = ModelShare.SELF_ALIAS_AUTHORITY

        const val MIME_ITEM = "vnd.android.cursor.item/vnd.ryujini.model"
        const val MIME_DIR = "vnd.android.cursor.dir/vnd.ryujini.model"

        /** 경로(`/status`, `/models`, `/model/<이름>`)를 가립니다. (단위 테스트로 확인합니다.) */
        fun pathKind(segments: List<String>?): PathKind? {
            val head = segments?.firstOrNull() ?: return null
            val depth = segments.size
            return when (head) {
                "status" -> if (depth == 1) PathKind.STATUS else null
                "models" -> if (depth == 1) PathKind.LISTING else null
                "model" -> if (depth <= 2) PathKind.MODEL else null
                else -> null
            }
        }

        /** 어느 모델을 달라는 요청인지(`/model/<이름>` 또는 `?id=`). 없으면 null(사용 중인 모델). */
        fun wantedModelName(segments: List<String>?, id: String?): String? =
            segments?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
                ?: id?.trim()?.takeIf { it.isNotEmpty() }

        /** 커서 한 줄(열 이름 + 값). 모델이 없으면 values 가 null 입니다. */
        data class Row(val columns: List<String>, val values: List<Any?>?)

        /** `/status` 한 줄. 열 이름을 그대로 받아 값만 늘어놓습니다. */
        fun statusRow(projection: Array<out String>?, status: ModelStatus): Row {
            val columns = projection?.takeIf { it.isNotEmpty() }?.toList() ?: COLUMNS.toList()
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
            return Row(columns, values)
        }

        /** `/models` 목록(`name, size, mime`). 모델이 없으면 줄 없이 열 이름만 돌려줍니다. */
        fun listingRow(projection: Array<out String>?, status: ModelStatus): Row {
            val columns = projection?.takeIf { it.isNotEmpty() }?.toList() ?: LISTING_COLUMNS.toList()
            if (!status.ready) return Row(columns, null)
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
            return Row(columns, values)
        }

        fun mimeOf(fileName: String): String = when (fileName.substringAfterLast('.', "").lowercase()) {
            "task" -> "application/x-tflite-task"
            "tflite" -> "application/x-tflite"
            "litertlm" -> "application/x-litertlm"
            "onnx" -> "application/onnx"
            else -> "application/octet-stream"
        }
    }
}
