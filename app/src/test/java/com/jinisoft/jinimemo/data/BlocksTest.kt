package com.jinisoft.jinimemo.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 본문 안에 넣은 첨부(음성·사진·동영상·파일)의 저장·복원과 위치 계산. */
class BlocksTest {

    private fun audio(id: String, position: Int, duration: Long = 3000L) = BlockItem(
        id = id,
        type = BlockType.AUDIO,
        position = position,
        file = "a_$id.m4a",
        name = "음성 메모",
        mime = "audio/mp4",
        durationMs = duration,
    )

    private fun photo(id: String, position: Int) = BlockItem(
        id = id,
        type = BlockType.PHOTO,
        position = position,
        name = "IMG_$id.jpg",
        mime = "image/jpeg",
        base64 = "AAAA",
    )

    private fun document(id: String, position: Int) = BlockItem(
        id = id,
        type = BlockType.FILE,
        position = position,
        file = "d_$id.pdf",
        name = "보고서.pdf",
        mime = "application/pdf",
        sizeBytes = 12345L,
    )

    @Test
    fun `저장한 첨부를 그대로 다시 읽는다`() {
        val items = listOf(audio("1", 0), photo("2", 5), document("3", 12))
        val restored = Blocks.decode(Blocks.encode(items))
        assertEquals(items.size, restored.size)
        assertEquals(BlockType.AUDIO, restored[0].type)
        assertEquals(3000L, restored[0].durationMs)
        assertEquals("audio/mp4", restored[0].mime)
        assertEquals("AAAA", restored[1].base64)
        assertEquals("보고서.pdf", restored[2].name)
        assertEquals(12345L, restored[2].sizeBytes)
        assertEquals(12, restored[2].position)
    }

    @Test
    fun `빈 값과 깨진 값은 빈 목록`() {
        assertEquals(emptyList<BlockItem>(), Blocks.decode(""))
        assertEquals(emptyList<BlockItem>(), Blocks.decode("이건 JSON 이 아님"))
        assertEquals(emptyList<BlockItem>(), Blocks.decode("{\"v\":1}"))
    }

    @Test
    fun `사진은 그림이 없으면 버리고 나머지는 파일이 없으면 버린다`() {
        val json = """
            {"v":1,"b":[
              {"i":"a","t":"p","p":0},
              {"i":"b","t":"a","p":0,"d":1000},
              {"i":"c","t":"f","p":0,"f":"d_c.pdf","n":"c.pdf"}
            ]}
        """.trimIndent()
        val restored = Blocks.decode(json)
        assertEquals(1, restored.size)
        assertEquals("c", restored[0].id)
    }

    @Test
    fun `본문을 첨부 자리에서 자른다`() {
        val content = "첫 줄\n둘째 줄\n셋째 줄"
        val items = listOf(audio("1", 4))
        val segments = Blocks.segments(content, items)
        assertEquals(3, segments.size)
        assertEquals("첫 줄\n", segments[0].text)
        assertEquals("1", segments[1].block?.id)
        assertEquals("둘째 줄\n셋째 줄", segments[2].text)
    }

    @Test
    fun `위치가 본문보다 크거나 뒤집혀도 순서대로 붙는다`() {
        val content = "가나다"
        val items = listOf(audio("1", 99), audio("2", 1))
        val segments = Blocks.segments(content, items)
        val blocks = segments.mapNotNull { it.block }
        assertEquals(listOf("2", "1"), blocks.map { it.id })
        val joined = segments.joinToString("") { it.text }
        assertEquals(content, joined)
    }

    @Test
    fun `글자를 고치면 뒤 첨부 위치가 함께 움직인다`() {
        val (content, items) = "앞\n뒤" to listOf(audio("1", 2))
        val segments = Blocks.segments(content, items)
        // 앞 토막에 글자를 더합니다.
        val (newContent, newItems) = Blocks.replaceText(segments, 0, "앞에 글자를 더함\n")
        assertEquals("앞에 글자를 더함\n뒤", newContent)
        assertEquals("앞에 글자를 더함\n".length, newItems.first().position)
    }

    @Test
    fun `문단 한가운데 넣으면 줄을 나누고 그 자리에 놓는다`() {
        val (content, items) = Blocks.insert("가나다라", emptyList(), 2, listOf(audio("1", 0)))
        assertEquals("가나\n다라", content)
        assertEquals(3, items.first().position)
        // 화면에서 자른 모습도 첨부가 새 줄 첫 자리에 옵니다.
        val segments = Blocks.segments(content, items)
        assertEquals("가나\n", segments[0].text)
        assertEquals("다라", segments[2].text)
    }

    @Test
    fun `문단 첫머리에 넣으면 줄바꿈을 더하지 않는다`() {
        val (content, items) = Blocks.insert("가나다", emptyList(), 0, listOf(photo("1", 0)))
        assertEquals("가나다", content)
        assertEquals(0, items.first().position)
    }

    @Test
    fun `여러 개를 한 번에 넣으면 넣은 순서를 지킨다`() {
        val (_, items) = Blocks.insert("본문", emptyList(), 2, listOf(audio("1", 0), audio("2", 0)))
        val segments = Blocks.segments("본문", items)
        val ids = segments.mapNotNull { it.block?.id }
        assertEquals(listOf("1", "2"), ids)
    }

    @Test
    fun `최대 개수를 넘는 첨부는 넣지 않는다`() {
        val existing = (1..Blocks.MAX_ITEMS).map { audio("$it", 0) }
        val (content, items) = Blocks.insert("본문", existing, 0, listOf(audio("new", 0)))
        assertEquals("본문", content)
        assertEquals(Blocks.MAX_ITEMS, items.size)
    }

    @Test
    fun `첨부 하나를 지운다`() {
        val items = listOf(audio("1", 0), audio("2", 1))
        assertEquals(listOf("2"), Blocks.remove(items, "1").map { it.id })
    }

    @Test
    fun `보여 줄 이름과 크기`() {
        assertEquals("음성 메모", Blocks.titleOf(audio("1", 0)))
        assertEquals("사진", Blocks.titleOf(BlockItem(id = "p", type = BlockType.PHOTO, base64 = "x")))
        assertEquals("보고서.pdf", Blocks.titleOf(document("1", 0)))
        assertEquals("12KB", Blocks.sizeText(12 * 1024L))
        assertEquals("1.2MB", Blocks.sizeText((1.2 * 1024 * 1024).toLong()))
        assertEquals("", Blocks.sizeText(0L))
        assertTrue(Blocks.subtitleOf(audio("1", 0, 65_000L)).contains("1:05"))
    }
}
