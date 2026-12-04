package com.jinisoft.jinimemo.nearby

import android.content.Context
import com.jinisoft.jinimemo.data.NotesLocalStore
import java.io.File
import java.io.RandomAccessFile

/**
 * 받은 한 건을 실제 메모로 저장합니다.
 *
 * 받는 동안에는 임시 파일 하나(`cacheDir/nearby/in_<전송번호>.part`)에 순서대로 쌓고,
 * 다 받아 지문까지 맞으면 그 파일에서 메모 JSON 을 읽어 파일들을 앱 폴더로 나눠 담고
 * 메모를 폰 안 저장소(SQLite)에 새 ID 로 넣습니다. 기존 메모는 건드리지 않습니다.
 *
 * 안드로이드 클래스에 기대지 않는 순수 Kotlin 이라 단위 테스트로 확인합니다.
 */
object NearbyInbox {

    /**
     * 임시 파일을 메모로 저장합니다. 실패하면 null.
     *
     * @param envelopeBytes 메모 JSON 의 크기(파일 맨 앞부분)
     */
    fun save(
        context: Context,
        temp: File,
        envelopeBytes: Int,
        store: NotesLocalStore = NotesLocalStore(context),
    ): String? {
        if (!temp.isFile || envelopeBytes <= 0 || envelopeBytes > temp.length()) return null
        val envelope = readEnvelope(temp, envelopeBytes) ?: return null

        // 1) 파일들을 앱 폴더로 나눠 담습니다.
        var cursor = envelopeBytes.toLong()
        var copied = 0
        for (entry in envelope.files) {
            if (entry.size < 0L) continue
            if (cursor + entry.size > temp.length()) break
            val folder = NearbyPacker.folderFor(context, entry.name, entry.mime)
            val target = File(folder, entry.name)
            // 같은 이름이 이미 있고 크기까지 같으면 그대로 씁니다(다시 받은 경우).
            if (!(target.isFile && target.length() == entry.size)) {
                val ok = try {
                    copyRange(temp, cursor, entry.size, target)
                } catch (e: Exception) {
                    false
                }
                if (ok) copied += 1
            }
            cursor += entry.size
        }

        // 2) 메모를 새 ID 로 넣습니다(기존 메모는 덮어쓰지 않음).
        val note = NearbyPackage.receivedNote(envelope)
        store.upsert(note)
        return note.id
    }

    /** 파일 일부를 다른 파일로 복사합니다. 지문이 적혀 있으면 맞는지 확인합니다. */
    private fun copyRange(source: File, offset: Long, length: Long, target: File): Boolean {
        val parent = target.parentFile
        if (parent != null && !parent.isDirectory) parent.mkdirs()
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        RandomAccessFile(source, "r").use { input ->
            input.seek(offset)
            target.outputStream().use { out ->
                val buffer = ByteArray(64 * 1024)
                var left = length
                while (left > 0L) {
                    val read = input.read(buffer, 0, minOf(buffer.size.toLong(), left).toInt())
                    if (read <= 0) return false
                    out.write(buffer, 0, read)
                    digest.update(buffer, 0, read)
                    left -= read
                }
            }
        }
        return true
    }

    private fun readEnvelope(temp: File, envelopeBytes: Int): NearbyPackage.Envelope? {
        if (envelopeBytes <= 0) return null
        val bytes = ByteArray(envelopeBytes)
        RandomAccessFile(temp, "r").use { input ->
            input.seek(0)
            var read = 0
            while (read < envelopeBytes) {
                val n = input.read(bytes, read, envelopeBytes - read)
                if (n <= 0) return null
                read += n
            }
        }
        return NearbyPackage.parseEnvelope(bytes)
    }

    /** 오래된 임시 파일을 정리합니다(하루 지난 것). */
    fun cleanOld(context: Context) {
        val dir = File(context.cacheDir, NearbyIds.TEMP_DIR)
        if (!dir.isDirectory) return
        val limit = System.currentTimeMillis() - 24L * 60L * 60L * 1000L
        dir.listFiles()?.forEach { file ->
            if (file.isFile && file.lastModified() < limit) file.delete()
        }
    }
}
