package com.jinisoft.jinimemo.media

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import androidx.core.content.FileProvider
import com.jinisoft.jinimemo.data.BlockItem
import com.jinisoft.jinimemo.data.BlockType
import java.io.File
import java.util.UUID

/**
 * 본문 안에 넣은 음성 메모·사진·동영상·첨부파일을 폰 안에서 다룹니다.
 *
 * - 사진: 고른 사진을 작게 줄여 base64 로(드라이브 JSON 에도 함께 실립니다).
 * - 동영상: `filesDir/media/` 에 복사하고 썸네일만 base64 로. 파일은 폰에만 있습니다.
 * - 음성 메모: 녹음한 `filesDir/media/a_*.m4a`.
 * - 첨부파일: `filesDir/attachments/` 에 원래 이름은 살리고 안전한 이름으로 복사합니다.
 * - 열기·공유: `FileProvider` 로 안전한 주소(content://…fileprovider/…)를 만들어 넘깁니다.
 */
object BlockStore {

    private const val MEDIA_DIR = "media"
    private const val FILE_DIR = "attachments"

    /** 첨부파일 하나의 최대 크기. */
    private const val MAX_FILE_BYTES = 100L * 1024 * 1024

    /** 사진·동영상을 고른 결과. 실패하면 [error] 에 사람이 읽을 안내가 들어갑니다. */
    data class BlockImport(val item: BlockItem?, val error: String? = null)

    /** 고른 사진·동영상 하나를 본문에 넣을 첨부로. */
    fun importMedia(context: Context, uri: Uri): BlockImport {
        val name = displayName(context, uri)
        val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull().orEmpty()
        val result = AttachmentStore.import(context, uri)
        val media = result.item ?: return BlockImport(null, result.error)
        return if (media.isPhoto) {
            BlockImport(
                BlockItem(
                    id = newId(),
                    type = BlockType.PHOTO,
                    name = name,
                    mime = mime.ifBlank { "image/jpeg" },
                    base64 = media.base64,
                )
            )
        } else {
            BlockImport(
                BlockItem(
                    id = newId(),
                    type = BlockType.VIDEO,
                    name = name,
                    mime = mime.ifBlank { "video/mp4" },
                    base64 = media.base64,
                    file = media.file,
                    durationMs = media.durationMs,
                    sizeBytes = sizeOf(context, uri),
                )
            )
        }
    }

    /** 고른 문서·파일 하나를 본문에 넣을 첨부로(앱 안 폴더로 복사). */
    fun importDocument(context: Context, uri: Uri): BlockImport {
        val resolver = context.contentResolver
        val name = displayName(context, uri).ifBlank { "첨부파일" }
        val mime = runCatching { resolver.getType(uri) }.getOrNull().orEmpty()
        val size = sizeOf(context, uri)
        if (size > MAX_FILE_BYTES) {
            return BlockImport(null, "파일이 너무 큽니다. 100MB 이하만 넣을 수 있습니다.")
        }
        val dir = File(context.filesDir, FILE_DIR).apply { mkdirs() }
        val file = File(dir, "d_${newId().take(8)}.${extensionOf(name, mime)}")
        try {
            val input = resolver.openInputStream(uri) ?: return BlockImport(null, "파일을 열지 못했습니다.")
            input.use { source -> file.outputStream().use { target -> source.copyTo(target) } }
        } catch (e: Exception) {
            file.delete()
            return BlockImport(null, "파일을 넣지 못했습니다: ${e.message ?: e.javaClass.simpleName}")
        }
        if (file.length() <= 0L) {
            file.delete()
            return BlockImport(null, "비어 있는 파일입니다.")
        }
        return BlockImport(
            BlockItem(
                id = newId(),
                type = BlockType.FILE,
                file = file.name,
                name = name,
                mime = mime,
                sizeBytes = file.length(),
            )
        )
    }

    /** 녹음을 저장할 새 파일 자리(아직 만들어지지 않았습니다). */
    fun newAudioFile(context: Context): File {
        val dir = File(context.filesDir, MEDIA_DIR).apply { mkdirs() }
        return File(dir, "a_${newId().take(8)}.m4a")
    }

    /** 녹음이 끝난 파일을 본문에 넣을 음성 메모로. */
    fun audioItem(file: File, durationMs: Long): BlockItem = BlockItem(
        id = newId(),
        type = BlockType.AUDIO,
        file = file.name,
        name = "음성 메모",
        mime = "audio/mp4",
        sizeBytes = file.length(),
        durationMs = durationMs,
    )

    /** 첨부가 가리키는 폰 안 파일. 없으면 null. */
    fun fileOf(context: Context, item: BlockItem): File? {
        if (item.file.isBlank()) return null
        val dir = when (item.type) {
            BlockType.AUDIO, BlockType.VIDEO -> File(context.filesDir, MEDIA_DIR)
            BlockType.FILE -> File(context.filesDir, FILE_DIR)
            BlockType.PHOTO -> return null
        }
        val file = File(dir, item.file)
        return if (file.isFile) file else null
    }

    /** 본문에서 지운 첨부의 파일을 함께 정리합니다. */
    fun delete(context: Context, item: BlockItem) {
        if (item.type == BlockType.PHOTO) return
        runCatching { fileOf(context, item)?.delete() }
    }

    /** 다른 앱에 넘길 안전한 주소. */
    fun shareUri(context: Context, item: BlockItem): Uri? {
        val file = fileOf(context, item) ?: return null
        return try {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        } catch (e: Exception) {
            null
        }
    }

    /** 첨부파일을 폰의 기본 앱으로 엽니다. 열 앱이 없으면 false. */
    fun open(context: Context, item: BlockItem): Boolean {
        val uri = shareUri(context, item) ?: return false
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeOf(item))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(
                Intent.createChooser(intent, "열기")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            true
        } catch (e: Exception) {
            false
        }
    }

    /** 다른 앱으로 보내기(`ACTION_SEND`). */
    fun share(context: Context, item: BlockItem): Boolean {
        val uri = shareUri(context, item) ?: return false
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeOf(item)
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return try {
            context.startActivity(
                Intent.createChooser(intent, "공유하기").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            true
        } catch (e: Exception) {
            false
        }
    }

    /** 사진·동영상 썸네일(base64)을 그림으로. */
    fun bitmapOf(item: BlockItem): Bitmap? = try {
        if (item.base64.isBlank()) {
            null
        } else {
            val bytes = Base64.decode(item.base64, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }
    } catch (e: Exception) {
        null
    }

    private fun mimeOf(item: BlockItem): String {
        if (item.mime.isNotBlank()) return item.mime
        return when (item.type) {
            BlockType.AUDIO -> "audio/mp4"
            BlockType.PHOTO -> "image/jpeg"
            BlockType.VIDEO -> "video/mp4"
            BlockType.FILE -> "application/octet-stream"
        }
    }

    private fun displayName(context: Context, uri: Uri): String = try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0 && cursor.moveToFirst()) cursor.getString(index).orEmpty() else ""
            }
            .orEmpty()
    } catch (e: Exception) {
        ""
    }

    private fun sizeOf(context: Context, uri: Uri): Long = try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)
            ?.use { cursor ->
                val index = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (index >= 0 && cursor.moveToFirst() && !cursor.isNull(index)) cursor.getLong(index) else 0L
            } ?: -1L
    } catch (e: Exception) {
        -1L
    }

    private fun extensionOf(name: String, mime: String): String {
        val fromName = name.substringAfterLast('.', "").trim().lowercase()
        if (fromName.length in 1..5 && fromName.all { it.isLetterOrDigit() }) return fromName
        return when {
            mime.contains("pdf") -> "pdf"
            mime.contains("word") -> "docx"
            mime.contains("sheet") -> "xlsx"
            mime.contains("presentation") -> "pptx"
            mime.contains("text") -> "txt"
            mime.contains("zip") -> "zip"
            else -> "bin"
        }
    }

    private fun newId(): String = UUID.randomUUID().toString()
}
