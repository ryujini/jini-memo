package com.jinisoft.jinimemo.data

/**
 * 음성 메모를 넣은 **바로 다음 칸**에 받아쓴 글자를 넣고, 커서를 그 아래 새 칸으로 옮깁니다.
 *
 * 본문은 글자 한 덩어리이고 첨부는 [BlockItem.position] 자리에 끼어 있습니다.
 * 첨부의 위치(P)는 "이 글자 앞"을 뜻하므로, P 자리에 글자를 넣으면 화면에서는 첨부 **다음**에 붙습니다.
 * 뒤에 있는 첨부들은 글자가 늘어난 만큼 위치를 밀어 원래 자리를 지킵니다.
 *
 * 안드로이드 클래스에 기대지 않는 순수 Kotlin 이라 단위 테스트로 확인합니다.
 */
object Transcript {

    data class Result(
        val content: String,
        val blocks: List<BlockItem>,
        /** 받아쓴 글자 뒤(새 칸)의 커서 위치. */
        val cursor: Int,
    )

    /**
     * [block] 바로 다음에 [text] 를 넣습니다.
     * 첨부가 문단 한가운데 있으면 앞뒤로 줄바꿈을 넣어 한 칸을 차지하게 합니다.
     * [text] 가 비어 있으면 아무것도 넣지 않고 [block] 뒤에 빈 칸만 만듭니다.
     */
    fun afterBlock(
        content: String,
        blocks: List<BlockItem>,
        block: BlockItem,
        text: String,
    ): Result {
        val at = block.position.coerceIn(0, content.length)
        val spoken = text.trim()
        val prefix = if (at > 0 && content[at - 1] != '\n') "\n" else ""
        val body = buildString {
            append(spoken)
            if (spoken.isNotEmpty()) append('\n')
        }
        val inserted = prefix + body
        if (inserted.isEmpty()) return Result(content, blocks, at)

        val updated = content.substring(0, at) + inserted + content.substring(at)
        val shifted = blocks.map { item ->
            if (item.id == block.id) return@map item
            val after = item.position > at ||
                (item.position == at && item.addedAt > block.addedAt)
            if (after) item.copy(position = item.position + inserted.length) else item
        }
        return Result(content = updated, blocks = shifted, cursor = at + inserted.length)
    }

    /** 본문에서 음성 메모 한 건의 받아쓴 글자를 지웁니다(첨부는 그대로). */
    fun removeText(content: String, text: String): String {
        val spoken = text.trim()
        if (spoken.isEmpty()) return content
        val index = content.indexOf(spoken)
        if (index < 0) return content
        val start = index
        var end = index + spoken.length
        // 받아쓴 글자 뒤에 붙인 줄바꿈만 함께 지웁니다(앞 줄바꿈은 남겨 문단을 지킵니다).
        if (end < content.length && content[end] == '\n') end += 1
        return content.removeRange(start, end)
    }
}
