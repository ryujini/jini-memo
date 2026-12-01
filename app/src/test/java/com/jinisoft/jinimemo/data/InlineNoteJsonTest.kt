package com.jinisoft.jinimemo.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 본문 안 첨부(`blocks`)가 드라이브 JSON 에도 함께 실려 다른 폰에서 그대로 돌아오는지,
 * 예전(v3) 파일을 읽어도 메모가 그대로 살아 있는지 확인합니다.
 */
class InlineNoteJsonTest {

    private val block = BlockItem(
        id = "blk-1",
        type = BlockType.AUDIO,
        position = 3,
        file = "a_1234.m4a",
        name = "음성 메모",
        mime = "audio/mp4",
        durationMs = 4500L,
    )

    @Test
    fun `본문 안 첨부가 드라이브 JSON 을 거쳐 그대로 돌아온다`() {
        val note = Note(
            id = "n1",
            title = "제목",
            content = "앞\n뒤",
            blocks = Blocks.encode(listOf(block)),
            updatedAt = 1000L,
        )
        val snapshot = NotesJson.decode(NotesJson.encode(listOf(note)))
        val restored = snapshot?.notes?.firstOrNull()
        assertEquals("n1", restored?.id)
        assertEquals("앞\n뒤", restored?.content)
        val blocks = Blocks.decode(restored?.blocks.orEmpty())
        assertEquals(1, blocks.size)
        assertEquals("blk-1", blocks[0].id)
        assertEquals(3, blocks[0].position)
        assertEquals(4500L, blocks[0].durationMs)
        assertTrue(restored?.hasBlocks == true)
    }

    @Test
    fun `예전 파일에는 blocks 칸이 없어도 메모가 살아 있다`() {
        val old = """
            {"version":3,"savedAt":10,"notes":[
              {"id":"old","title":"예전 메모","content":"본문","updatedAt":5,"deleted":false}
            ]}
        """.trimIndent()
        val restored = NotesJson.decode(old)?.notes?.firstOrNull()
        assertEquals("old", restored?.id)
        assertEquals("본문", restored?.content)
        assertEquals("", restored?.blocks)
        assertEquals(false, restored?.hasBlocks)
    }

    @Test
    fun `읽을 수 없는 파일은 null`() {
        assertNull(NotesJson.decode("깨진 파일"))
    }

    @Test
    fun `본문 안 첨부만 있는 메모는 빈 메모가 아니다`() {
        val note = Note(id = "n", blocks = Blocks.encode(listOf(block)))
        assertEquals(false, note.isEmpty)
    }
}
