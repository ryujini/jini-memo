package com.jinisoft.jinimemo.nearby

import com.jinisoft.jinimemo.data.Note
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest
import java.util.UUID

/**
 * 보낼 한 건의 모양: 메모 한 장(JSON) + 그 안에서 가리키는 파일들(바이트).
 *
 * 보내는 순서는 늘 같습니다.
 *
 *   [ 메모 JSON ][ 파일1 ][ 파일2 ] …
 *
 * 메모 JSON 에는 제목·본문·작성/수정 시각·손글씨·손글씨 글자·사진(base64)·사진 글자·
 * 사진/동영상 목록·본문 블록이 모두 들어가고, 파일 목록에는 이름·종류·크기·지문만 적습니다.
 * 받는 쪽은 JSON 을 먼저 읽어 파일 개수와 크기를 알고, 그 뒤 바이트를 차례로 나눠 저장합니다.
 *
 * 안드로이드 클래스에 기대지 않는 순수 Kotlin 이라 단위 테스트로 확인합니다.
 */
object NearbyPackage {

    const val KIND = "note"

    /** 형식 판. 칸이 늘면 올립니다. */
    const val VERSION = 2

    /** 메모 JSON 의 최대 크기(사진 여러 장이 base64 로 들어가도 이 안). */
    const val MAX_ENVELOPE_BYTES = 48 * 1024 * 1024

    /** 바이트를 읽어 오는 곳(메모리 또는 파일). */
    interface Source {
        val size: Long
        fun read(offset: Long, length: Int): ByteArray
    }

    class MemorySource(private val bytes: ByteArray) : Source {
        override val size: Long get() = bytes.size.toLong()
        override fun read(offset: Long, length: Int): ByteArray {
            if (offset < 0L || offset >= bytes.size) return ByteArray(0)
            val from = offset.toInt()
            val to = minOf(bytes.size, from + length)
            return bytes.copyOfRange(from, to)
        }
    }

    /** 앱 안에 이미 있는 파일(동영상·음성 메모·첨부파일)을 그대로 읽습니다. */
    class FileSource(private val file: File) : Source {
        override val size: Long get() = if (file.isFile) file.length() else 0L

        override fun read(offset: Long, length: Int): ByteArray {
            if (!file.isFile || offset < 0L || offset >= size) return ByteArray(0)
            val want = minOf(length.toLong(), size - offset).toInt()
            if (want <= 0) return ByteArray(0)
            return RandomAccessFile(file, "r").use { raf ->
                raf.seek(offset)
                val buffer = ByteArray(want)
                var read = 0
                while (read < want) {
                    val n = raf.read(buffer, read, want - read)
                    if (n <= 0) break
                    read += n
                }
                if (read == want) buffer else buffer.copyOf(read)
            }
        }
    }

    /** 함께 보낼 파일 하나. [name] 은 메모 JSON 이 가리키는 이름 그대로입니다. */
    data class Part(val name: String, val mime: String, val source: Source) {
        val size: Long get() = source.size
    }

    /** 메모 JSON 의 파일 목록 한 줄. */
    data class FileEntry(val name: String, val mime: String, val size: Long, val sha256: String)

    /** 보낼 준비가 끝난 한 건. */
    class Packed(val envelope: ByteArray, val parts: List<Part>) {

        val totalBytes: Long = envelope.size.toLong() + parts.sumOf { it.size }

        /** 메모 JSON 에 들어 있는 파일 수. */
        val fileCount: Int get() = parts.size

        /** [offset] 부터 [length] 바이트(메모 JSON 과 파일을 이어 붙인 것 기준). */
        fun slice(offset: Long, length: Int): ByteArray {
            if (offset < 0L || length <= 0 || offset >= totalBytes) return ByteArray(0)
            val want = minOf(length.toLong(), totalBytes - offset).toInt()
            val out = ByteArray(want)
            var written = 0
            var position = offset

            // 1) 메모 JSON
            if (position < envelope.size) {
                val take = minOf((envelope.size - position).toInt(), want)
                System.arraycopy(envelope, position.toInt(), out, written, take)
                written += take
                position += take
            }

            // 2) 파일들 (메모 JSON 뒤에 차례대로 이어짐)
            var partStart = envelope.size.toLong()
            for (part in parts) {
                if (written >= want) break
                val partEnd = partStart + part.size
                if (position < partEnd) {
                    val within = (position - partStart).coerceAtLeast(0L)
                    val take = minOf((part.size - within).toInt(), want - written)
                    if (take > 0) {
                        val bytes = part.source.read(within, take)
                        if (bytes.isNotEmpty()) {
                            System.arraycopy(bytes, 0, out, written, bytes.size)
                            written += bytes.size
                            position += bytes.size
                        }
                    }
                }
                partStart = partEnd
            }
            return if (written == want) out else out.copyOf(written)
        }

        /** 전체 지문(메모 JSON + 파일들). 받는 쪽이 마지막에 대조합니다. */
        fun sha256(): String {
            val digest = MessageDigest.getInstance("SHA-256")
            digest.update(envelope)
            val buffer = ByteArray(64 * 1024)
            for (part in parts) {
                var offset = 0L
                while (offset < part.size) {
                    val bytes = part.source.read(offset, buffer.size)
                    if (bytes.isEmpty()) break
                    digest.update(bytes)
                    offset += bytes.size
                }
            }
            return Sha256.hex(digest.digest())
        }
    }

    /** 메모 JSON 을 읽은 결과. */
    data class Envelope(
        val note: Note,
        val files: List<FileEntry>,
        val createdAt: Long,
    )

    /** 받은 메모를 새 메모로. 잠금은 받는 폰의 것이므로 풀린 채로 둡니다. */
    fun receivedNote(envelope: Envelope, newId: String = UUID.randomUUID().toString(), now: Long = System.currentTimeMillis()): Note =
        envelope.note.copy(
            id = newId,
            locked = false,
            pinHash = "",
            deleted = false,
            updatedAt = now,
        )

    /**
     * 메모와 파일 목록으로 보낼 한 건을 만듭니다.
     * 파일 지문은 만들 때 한 번 계산해 JSON 에 적어 둡니다.
     */
    fun pack(note: Note, parts: List<Part>, createdAt: Long = System.currentTimeMillis()): Packed {
        val entries = JSONArray()
        for (part in parts) {
            entries.put(
                JSONObject().apply {
                    put("n", part.name)
                    put("m", part.mime)
                    put("s", part.size)
                    put("h", sha256Of(part))
                }
            )
        }
        val envelope = JSONObject().apply {
            put("v", VERSION)
            put("k", KIND)
            put("c", createdAt)
            put("note", noteJson(note))
            put("files", entries)
        }.toString().toByteArray(Charsets.UTF_8)
        return Packed(envelope, parts)
    }

    /** 메모 JSON 만 풀어 읽습니다(파일 바이트는 따로). */
    fun parseEnvelope(bytes: ByteArray): Envelope? = try {
        val text = String(bytes, Charsets.UTF_8)
        val root = JSONObject(text)
        if (root.optString("k") != KIND) {
            null
        } else {
            val noteJson = root.optJSONObject("note")
            if (noteJson == null) {
                null
            } else {
                val array = root.optJSONArray("files") ?: JSONArray()
                val files = buildList {
                    for (index in 0 until array.length()) {
                        val item = array.optJSONObject(index) ?: continue
                        val name = item.optString("n")
                        if (name.isBlank()) continue
                        add(
                            FileEntry(
                                name = name,
                                mime = item.optString("m"),
                                size = item.optLong("s", 0L),
                                sha256 = item.optString("h"),
                            )
                        )
                    }
                }
                Envelope(
                    note = noteOf(noteJson),
                    files = files,
                    createdAt = root.optLong("c", 0L),
                )
            }
        }
    } catch (e: Exception) {
        null
    }

    private fun noteJson(note: Note): JSONObject = JSONObject().apply {
        put("id", note.id)
        put("ti", note.title)
        put("co", note.content)
        put("in", note.ink)
        put("oc", note.ocrText)
        put("im", note.image)
        put("it", note.imageText)
        put("me", note.media)
        put("bl", note.blocks)
        put("up", note.updatedAt)
    }

    private fun noteOf(json: JSONObject): Note = Note(
        id = json.optString("id"),
        title = json.optString("ti"),
        content = json.optString("co"),
        ink = json.optString("in"),
        ocrText = json.optString("oc"),
        image = json.optString("im"),
        imageText = json.optString("it"),
        media = json.optString("me"),
        blocks = json.optString("bl"),
        locked = false,
        pinHash = "",
        updatedAt = json.optLong("up", 0L),
        deleted = false,
    )

    private fun sha256Of(part: Part): String {
        val digest = MessageDigest.getInstance("SHA-256")
        var offset = 0L
        while (offset < part.size) {
            val bytes = part.source.read(offset, 64 * 1024)
            if (bytes.isEmpty()) break
            digest.update(bytes)
            offset += bytes.size
        }
        return Sha256.hex(digest.digest())
    }
}
