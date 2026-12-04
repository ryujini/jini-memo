package com.jinisoft.jinimemo.nearby

import android.content.Context
import com.jinisoft.jinimemo.data.BlockType
import com.jinisoft.jinimemo.data.Blocks
import com.jinisoft.jinimemo.data.Media
import com.jinisoft.jinimemo.data.Note
import java.io.File

/**
 * 메모 한 장을 보낼 수 있는 바이트 덩어리로 묶습니다.
 *
 * - 제목·본문·수정 시각·손글씨·손글씨 글자·사진(base64)·사진 글자·사진/동영상 목록·본문 블록은
 *   메모 JSON 에 그대로 담깁니다.
 * - 메모 JSON 이 파일 이름으로 가리키는 것(동영상·음성 메모·첨부파일)은 앱 안 폴더에서 찾아
 *   바이트로 함께 보냅니다. 사진은 이미 base64 로 JSON 안에 들어 있어 따로 보내지 않습니다.
 */
object NearbyPacker {

    /** 동영상·음성을 두는 폴더. */
    private const val MEDIA_DIR = "media"

    /** 문서·첨부파일을 두는 폴더. */
    private const val FILE_DIR = "attachments"

    /** 한 건에 함께 보낼 수 있는 최대 크기(300MB + 메모 JSON). */
    private const val MAX_TOTAL_BYTES = 320L * 1024 * 1024

    data class PackResult(val packed: NearbyPackage.Packed?, val error: String? = null)

    /**
     * 메모를 보낼 준비합니다. 잠긴 메모는 부르는 쪽에서 잠금을 푼 뒤에 부릅니다.
     * 너무 크면 [PackResult.error] 에 안내가 들어갑니다.
     */
    fun pack(context: Context, note: Note): PackResult {
        val parts = ArrayList<NearbyPackage.Part>()
        val seen = HashSet<String>()

        // 사진 줄의 동영상
        for (item in Media.decode(note.media)) {
            val name = item.file
            if (name.isBlank() || !seen.add(name)) continue
            val file = findFile(context, name) ?: continue
            parts += NearbyPackage.Part(name = name, mime = if (item.isVideo) "video/mp4" else "image/jpeg", source = NearbyPackage.FileSource(file))
        }

        // 본문 안에 넣은 음성·동영상·첨부파일
        for (block in Blocks.decode(note.blocks)) {
            if (block.type == BlockType.PHOTO) continue // 사진은 base64 로 JSON 에 들어 있습니다.
            val name = block.file
            if (name.isBlank() || !seen.add(name)) continue
            val file = findFile(context, name) ?: continue
            val mime = block.mime.ifBlank {
                when (block.type) {
                    BlockType.AUDIO -> "audio/mp4"
                    BlockType.VIDEO -> "video/mp4"
                    else -> "application/octet-stream"
                }
            }
            parts += NearbyPackage.Part(name = name, mime = mime, source = NearbyPackage.FileSource(file))
        }

        val packed = NearbyPackage.pack(note = note, parts = parts)
        if (packed.totalBytes > MAX_TOTAL_BYTES) {
            return PackResult(null, "메모가 너무 큽니다(${sizeText(packed.totalBytes)}). 300MB 이하만 보낼 수 있습니다.")
        }
        return PackResult(packed)
    }

    /** 앱 안 폴더(media·attachments)에서 파일을 찾습니다. */
    fun findFile(context: Context, name: String): File? {
        if (name.isBlank()) return null
        val media = File(File(context.filesDir, MEDIA_DIR), name)
        if (media.isFile) return media
        val attachment = File(File(context.filesDir, FILE_DIR), name)
        if (attachment.isFile) return attachment
        return null
    }

    /** 받은 파일을 둘 폴더. 동영상·음성은 media, 나머지는 attachments. */
    fun folderFor(context: Context, name: String, mime: String): File {
        val isMedia = mime.startsWith("video/") || mime.startsWith("audio/") ||
            name.endsWith(".mp4") || name.endsWith(".m4a") || name.endsWith(".mp3") ||
            name.endsWith(".3gp") || name.endsWith(".aac")
        return File(context.filesDir, if (isMedia) MEDIA_DIR else FILE_DIR).apply { mkdirs() }
    }

    private fun sizeText(bytes: Long): String {
        if (bytes < 1024L) return "${bytes}B"
        val kb = bytes / 1024.0
        if (kb < 1000.0) return "${kb.toInt()}KB"
        val mb = kb / 1024.0
        return if (mb < 1000.0) "${(mb * 10).toInt() / 10.0}MB" else "${(mb / 1024 * 10).toInt() / 10.0}GB"
    }
}
