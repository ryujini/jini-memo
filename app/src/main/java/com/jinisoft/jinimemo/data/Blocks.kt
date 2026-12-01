package com.jinisoft.jinimemo.data

import org.json.JSONArray
import org.json.JSONObject

/** 메모 본문 안에 넣은 것의 종류. */
enum class BlockType { AUDIO, PHOTO, VIDEO, FILE }

/**
 * 메모 본문의 한 자리에 들어간 음성 메모·사진·동영상·첨부파일 (v1.1.6).
 *
 * - [position] 은 본문([Note.content])에서 이 첨부가 놓이는 글자 위치(0부터)입니다.
 *   본문을 고치면 [Blocks.replaceText] 가 위치를 다시 계산해 저장하므로, 다른 폰과
 *   드라이브로 옮겨도 첨부가 원래 자리에 그대로 돌아옵니다.
 * - 사진은 드라이브 JSON 에 같이 실을 수 있게 작게 줄인 JPEG 를 [base64] 에 담고,
 *   동영상·음성·첨부파일은 앱 안 폴더(`filesDir/media`, `filesDir/attachments`)에
 *   복사해 두고 파일 이름만 [file] 에 적습니다(동영상은 썸네일이 [base64]).
 * - [durationMs] 는 음성·동영상 길이, [sizeBytes] 는 첨부파일 크기입니다.
 *
 * 안드로이드 클래스에 기대지 않는 순수 Kotlin 이라 단위 테스트로 확인합니다.
 */
data class BlockItem(
    val id: String,
    val type: BlockType,
    val position: Int = 0,
    val file: String = "",
    val name: String = "",
    val mime: String = "",
    val sizeBytes: Long = 0L,
    val durationMs: Long = 0L,
    val base64: String = "",
    val addedAt: Long = 0L,
) {
    val isAudio: Boolean get() = type == BlockType.AUDIO
    val isPhoto: Boolean get() = type == BlockType.PHOTO
    val isVideo: Boolean get() = type == BlockType.VIDEO
    val isFile: Boolean get() = type == BlockType.FILE
}

/** 본문을 첨부 자리에서 잘라 놓은 한 토막. [block] 이 있으면 그 자리에 첨부가 들어갑니다. */
data class BodySegment(val text: String = "", val block: BlockItem? = null)

/**
 * 본문에 끼워 넣은 첨부를 JSON 으로 저장하고, 본문을 첨부 자리에서 잘라 화면에 그립니다.
 *
 * 저장 형식(예전 `Note.content` 는 그대로 두고 [Note.blocks] 칸만 더합니다):
 *
 *   {"v":1,"b":[{"i":"...","t":"a","p":42,"f":"a_1a2b.m4a","d":12000},
 *               {"i":"...","t":"f","p":80,"f":"d_9c8d.pdf","n":"보고서.pdf","m":"application/pdf","s":12345}]}
 *
 * 예전 버전은 이 칸을 모르므로 무시하고, 이 앱은 칸이 없는 예전 메모를 빈 목록으로 읽습니다.
 */
object Blocks {

    const val VERSION = 1

    /** 메모 하나에 본문으로 넣을 수 있는 최대 개수. */
    const val MAX_ITEMS = 20

    private const val TYPE_AUDIO = "a"
    private const val TYPE_PHOTO = "p"
    private const val TYPE_VIDEO = "v"
    private const val TYPE_FILE = "f"

    fun encode(items: List<BlockItem>): String {
        if (items.isEmpty()) return ""
        val array = JSONArray()
        for (item in items) {
            array.put(
                JSONObject().apply {
                    put("i", item.id)
                    put("t", codeOf(item.type))
                    put("p", item.position)
                    if (item.file.isNotBlank()) put("f", item.file)
                    if (item.name.isNotBlank()) put("n", item.name)
                    if (item.mime.isNotBlank()) put("m", item.mime)
                    if (item.sizeBytes > 0L) put("s", item.sizeBytes)
                    if (item.durationMs > 0L) put("d", item.durationMs)
                    if (item.base64.isNotBlank()) put("b", item.base64)
                    if (item.addedAt > 0L) put("at", item.addedAt)
                }
            )
        }
        return JSONObject().apply {
            put("v", VERSION)
            put("b", array)
        }.toString()
    }

    /** 읽을 수 없으면 빈 목록(예전 메모·깨진 내용 포함). */
    fun decode(text: String): List<BlockItem> {
        if (text.isBlank()) return emptyList()
        return try {
            val root = JSONObject(text)
            val array = root.optJSONArray("b") ?: JSONArray()
            buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    val id = item.optString("i")
                    if (id.isBlank()) continue
                    val type = when (item.optString("t")) {
                        TYPE_AUDIO -> BlockType.AUDIO
                        TYPE_PHOTO -> BlockType.PHOTO
                        TYPE_VIDEO -> BlockType.VIDEO
                        TYPE_FILE -> BlockType.FILE
                        else -> continue
                    }
                    val file = item.optString("f")
                    val base64 = item.optString("b")
                    // 사진은 그림이, 나머지는 파일이 있어야 보여 줄 수 있습니다.
                    if (type == BlockType.PHOTO && base64.isBlank()) continue
                    if (type != BlockType.PHOTO && file.isBlank()) continue
                    add(
                        BlockItem(
                            id = id,
                            type = type,
                            position = item.optInt("p").coerceAtLeast(0),
                            file = file,
                            name = item.optString("n"),
                            mime = item.optString("m"),
                            sizeBytes = item.optLong("s"),
                            durationMs = item.optLong("d"),
                            base64 = base64,
                            addedAt = item.optLong("at"),
                        )
                    )
                }
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    /**
     * 본문을 첨부 자리에서 잘라 [BodySegment] 목록으로. 마지막은 늘 글자 토막입니다.
     * 위치가 본문 길이를 넘거나 순서가 뒤집혀 있어도(다른 폰에서 고친 경우) 안전하게 맞춥니다.
     */
    fun segments(content: String, items: List<BlockItem>): List<BodySegment> {
        // 위치가 같으면 넣은 순서(addedAt)를 지키고, 그것도 같으면 원래 목록 순서를 지킵니다.
        val sorted = items.sortedWith(
            compareBy({ it.position.coerceIn(0, content.length) }, { it.addedAt })
        )
        val out = ArrayList<BodySegment>(sorted.size * 2 + 1)
        var cursor = 0
        for (item in sorted) {
            val at = item.position.coerceIn(cursor, content.length)
            out.add(BodySegment(text = content.substring(cursor, at)))
            out.add(BodySegment(block = item))
            cursor = at
        }
        out.add(BodySegment(text = content.substring(cursor)))
        return out
    }

    /** 잘라 놓은 토막을 다시 본문 하나로 합칩니다. 첨부 위치는 합치는 김에 다시 계산합니다. */
    fun rebuild(segments: List<BodySegment>): Pair<String, List<BlockItem>> {
        val text = StringBuilder()
        val blocks = ArrayList<BlockItem>()
        for (segment in segments) {
            val block = segment.block
            if (block != null) {
                blocks.add(block.copy(position = text.length))
            } else {
                text.append(segment.text)
            }
        }
        return text.toString() to blocks
    }

    /**
     * 글자 토막 하나를 고친 결과. 첨부는 [index] 앞/뒤 글자 길이에 맞춰 위치가 함께 움직입니다.
     */
    fun replaceText(
        segments: List<BodySegment>,
        index: Int,
        newText: String,
    ): Pair<String, List<BlockItem>> {
        if (index !in segments.indices) return rebuild(segments)
        if (segments[index].block != null) return rebuild(segments)
        val updated = segments.toMutableList()
        updated[index] = BodySegment(text = newText)
        return rebuild(updated)
    }

    /**
     * 본문 [at] 자리에 첨부를 넣습니다.
     * 문단 한가운데면 첨부가 한 줄을 차지하도록 그 앞에 줄바꿈을 넣습니다.
     */
    fun insert(
        content: String,
        items: List<BlockItem>,
        at: Int,
        added: List<BlockItem>,
    ): Pair<String, List<BlockItem>> {
        if (added.isEmpty()) return content to items
        val room = (MAX_ITEMS - items.size).coerceAtLeast(0)
        val fresh = added.take(room)
        if (fresh.isEmpty()) return content to items
        var text = content
        var position = at.coerceIn(0, content.length)
        if (position > 0 && text[position - 1] != '\n') {
            text = text.substring(0, position) + "\n" + text.substring(position)
            position += 1
        }
        val now = System.currentTimeMillis()
        val placed = fresh.mapIndexed { index, item ->
            item.copy(
                position = position,
                addedAt = if (item.addedAt > 0L) item.addedAt else now + index,
            )
        }
        return text to (items + placed)
    }

    /** 첨부 하나를 뺍니다(본문 글자는 그대로). */
    fun remove(items: List<BlockItem>, id: String): List<BlockItem> = items.filterNot { it.id == id }

    /** 화면에 보여 줄 이름. */
    fun titleOf(item: BlockItem): String = when (item.type) {
        BlockType.AUDIO -> "음성 메모"
        BlockType.PHOTO -> item.name.ifBlank { "사진" }
        BlockType.VIDEO -> item.name.ifBlank { "동영상" }
        BlockType.FILE -> item.name.ifBlank { "첨부파일" }
    }

    /** 이름 아래에 보여 줄 한 줄. */
    fun subtitleOf(item: BlockItem): String = when (item.type) {
        BlockType.AUDIO -> listOf(Media.durationLabel(item.durationMs), "본문에서 바로 재생")
            .filter { it.isNotBlank() }.joinToString(" · ")
        BlockType.PHOTO -> "눌러서 크게 보기"
        BlockType.VIDEO -> listOf(Media.durationLabel(item.durationMs), "눌러서 재생")
            .filter { it.isNotBlank() }.joinToString(" · ")
        BlockType.FILE -> listOf(sizeText(item.sizeBytes), "눌러서 열기")
            .filter { it.isNotBlank() }.joinToString(" · ")
    }

    /** 파일 크기를 `12KB`·`1.2MB` 처럼. 모르면 빈 글자. */
    fun sizeText(bytes: Long): String {
        if (bytes <= 0L) return ""
        if (bytes < 1024L) return "${bytes}B"
        val kb = bytes / 1024.0
        if (kb < 1000.0) return trimmed(kb) + "KB"
        return trimmed(kb / 1024.0) + "MB"
    }

    /** 소수 한 자리까지 반올림하고 뒤의 `.0` 은 뺍니다. */
    private fun trimmed(value: Double): String {
        val rounded = kotlin.math.round(value * 10.0) / 10.0
        return if (rounded == rounded.toLong().toDouble()) {
            rounded.toLong().toString()
        } else {
            rounded.toString()
        }
    }

    private fun codeOf(type: BlockType): String = when (type) {
        BlockType.AUDIO -> TYPE_AUDIO
        BlockType.PHOTO -> TYPE_PHOTO
        BlockType.VIDEO -> TYPE_VIDEO
        BlockType.FILE -> TYPE_FILE
    }
}
