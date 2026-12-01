package com.jinisoft.jinimemo.media

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Base64
import androidx.core.content.FileProvider
import com.jinisoft.jinimemo.ai.ImageStore
import com.jinisoft.jinimemo.data.MediaItem
import com.jinisoft.jinimemo.data.MediaType
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

/**
 * 메모에 붙인 사진·동영상을 폰 안에서 다룹니다.
 *
 * - 사진: 고른 사진을 작게 줄여 base64 로(드라이브 JSON 에도 함께 실립니다).
 * - 동영상: `filesDir/media/` 로 복사해 두고, 목록에 보여 줄 썸네일만 base64 로 만듭니다.
 *   동영상 파일은 폰에만 있고 드라이브로 올리지 않습니다.
 * - 공유·복사: `FileProvider` 로 안전한 주소(content://…fileprovider/…)를 만들어 넘깁니다.
 */
object AttachmentStore {

    private const val VIDEO_DIR = "media"
    private const val SHARE_DIR = "shared"
    private const val MAX_VIDEO_BYTES = 300L * 1024 * 1024
    private const val THUMB_SIDE = 640
    private const val THUMB_QUALITY = 72

    /** 고른 파일(사진 또는 동영상)을 메모 첨부로. */
    fun import(context: Context, uri: Uri): ImportResult {
        val resolver = context.contentResolver
        val mime = runCatching { resolver.getType(uri) }.getOrNull().orEmpty()
        return try {
            when {
                mime.startsWith("video/") -> importVideo(context, uri, mime)
                mime.startsWith("image/") -> {
                    val base64 = ImageStore.fromUri(context, uri)
                    if (base64 == null) ImportResult(null, "사진을 읽지 못했습니다.")
                    else ImportResult(MediaItem(MediaType.PHOTO, base64 = base64), null)
                }
                else -> ImportResult(null, "사진이나 동영상만 붙일 수 있습니다.")
            }
        } catch (e: Exception) {
            ImportResult(null, "첨부하지 못했습니다: ${e.message}")
        }
    }

    private fun importVideo(context: Context, uri: Uri, mime: String): ImportResult {
        val resolver = context.contentResolver
        val size = runCatching { resolver.openAssetFileDescriptor(uri, "r")?.length ?: -1L }.getOrDefault(-1L)
        if (size > MAX_VIDEO_BYTES) {
            return ImportResult(null, "동영상이 너무 큽니다. 300MB 이하만 붙일 수 있습니다.")
        }
        val extension = when {
            mime.contains("mp4") -> "mp4"
            mime.contains("webm") -> "webm"
            mime.contains("3gpp") -> "3gp"
            mime.contains("quicktime") -> "mov"
            else -> "mp4"
        }
        val dir = File(context.filesDir, VIDEO_DIR).apply { mkdirs() }
        val file = File(dir, "v_${UUID.randomUUID().toString().take(8)}.$extension")
        val copied = runCatching {
            resolver.openInputStream(uri)?.use { input ->
                file.outputStream().use { output -> input.copyTo(output) }
            } ?: return ImportResult(null, "동영상을 열지 못했습니다.")
        }.getOrElse { error ->
            file.delete()
            return ImportResult(null, "동영상을 저장하지 못했습니다: ${error.message}")
        }
        if (file.length() <= 0L) {
            file.delete()
            return ImportResult(null, "동영상이 비어 있습니다.")
        }
        val duration = durationOf(file)
        val thumbnail = thumbnailOf(file)
        return ImportResult(
            MediaItem(
                type = MediaType.VIDEO,
                base64 = thumbnail,
                file = file.name,
                durationMs = duration,
            ),
            null,
        )
    }

    private fun durationOf(file: File): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (e: Exception) {
            0L
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun thumbnailOf(file: File): String {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            val frame = retriever.getFrameAtTime(1_000_000L) ?: retriever.frameAtTime ?: return ""
            val scaled = scaleDown(frame)
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, THUMB_QUALITY, out)
            if (scaled !== frame) scaled.recycle()
            frame.recycle()
            Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        } catch (e: Exception) {
            ""
        } finally {
            runCatching { retriever.release() }
        }
    }

    /** 동영상 파일(폰 안). 없으면 null. */
    fun videoFile(context: Context, item: MediaItem): File? {
        if (!item.isVideo || item.file.isBlank()) return null
        val file = File(File(context.filesDir, VIDEO_DIR), item.file)
        return if (file.isFile) file else null
    }

    /** 동영상을 지웁니다(첨부를 지울 때 파일도 함께 정리). */
    fun deleteVideo(context: Context, item: MediaItem) {
        if (!item.isVideo || item.file.isBlank()) return
        runCatching { File(File(context.filesDir, VIDEO_DIR), item.file).delete() }
    }

    /** 다른 앱과 나눌 수 있는 안전한 주소를 만들고 파일을 준비합니다. */
    fun shareUri(context: Context, item: MediaItem): Uri? {
        val authority = "${context.packageName}.fileprovider"
        return try {
            if (item.isVideo) {
                val file = videoFile(context, item) ?: return null
                FileProvider.getUriForFile(context, authority, file)
            } else {
                val bytes = Base64.decode(item.base64, Base64.DEFAULT)
                val dir = File(context.cacheDir, SHARE_DIR).apply { mkdirs() }
                val file = File(dir, "photo_${item.base64.hashCode().toUInt().toString(16)}.jpg")
                if (!file.isFile || file.length() == 0L) {
                    file.writeBytes(bytes)
                }
                FileProvider.getUriForFile(context, authority, file)
            }
        } catch (e: Exception) {
            null
        }
    }

    /** 사진만: `FileProvider` 주소를 클립보드에 이미지로 복사합니다. */
    fun copyPhotoToClipboard(context: Context, item: MediaItem): Boolean {
        if (!item.isPhoto) return false
        return copyUriToClipboard(context, "지니메모 사진", shareUri(context, item))
    }

    /** 동영상: 파일 주소를 클립보드에 복사합니다(붙여넣으면 다른 앱에서 열립니다). */
    fun copyVideoToClipboard(context: Context, item: MediaItem): Boolean {
        if (!item.isVideo) return false
        return copyUriToClipboard(context, "지니메모 동영상", shareUri(context, item))
    }

    private fun copyUriToClipboard(context: Context, label: String, uri: Uri?): Boolean {
        if (uri == null) return false
        return try {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newUri(context.contentResolver, label, uri))
            true
        } catch (e: Exception) {
            false
        }
    }

    /** 다른 앱으로 보내기(`ACTION_SEND`). */
    fun share(context: Context, item: MediaItem): Boolean {
        val uri = shareUri(context, item) ?: return false
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = if (item.isVideo) "video/*" else "image/jpeg"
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

    fun bitmapOf(item: MediaItem): Bitmap? = try {
        if (item.base64.isBlank()) null
        else {
            val bytes = Base64.decode(item.base64, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }
    } catch (e: Exception) {
        null
    }

    private fun scaleDown(bitmap: Bitmap): Bitmap {
        val longest = maxOf(bitmap.width, bitmap.height)
        if (longest <= THUMB_SIDE) return bitmap
        val ratio = THUMB_SIDE.toFloat() / longest
        return Bitmap.createScaledBitmap(
            bitmap,
            (bitmap.width * ratio).toInt().coerceAtLeast(1),
            (bitmap.height * ratio).toInt().coerceAtLeast(1),
            true,
        )
    }

    /** 고른 파일 하나를 처리한 결과. 실패하면 [error] 에 사람이 읽을 안내가 들어갑니다. */
    data class ImportResult(val item: MediaItem?, val error: String?)
}
