package com.jinisoft.jinimemo.data

import org.junit.Assert.assertEquals
import org.junit.Test

class TranscriptTest {

    private val audio = BlockItem(id = "a1", type = BlockType.AUDIO, position = 6, durationMs = 12_000, addedAt = 10)

    @Test
    fun `음성 블록 바로 다음 칸에 받아쓴 글자가 들어간다`() {
        val result = Transcript.afterBlock("회의 준비", listOf(audio), audio, "내일 세시에 회의")

        assertEquals("회의 준비\n내일 세시에 회의\n", result.content)
        assertEquals(result.content.length, result.cursor)
        assertEquals(listOf(audio), result.blocks)
    }

    @Test
    fun `뒤에 있는 첨부는 자리를 지킨다`() {
        val photo = BlockItem(id = "p1", type = BlockType.PHOTO, position = 6, base64 = "img", addedAt = 20)
        val result = Transcript.afterBlock("회의 준비", listOf(audio, photo), audio, "받아쓴 글")

        assertEquals("회의 준비\n받아쓴 글\n", result.content)
        assertEquals(6, result.blocks.first { it.id == "a1" }.position)
        // 사진은 글자가 늘어난 만큼 뒤로 밀립니다.
        assertEquals(6 + "받아쓴 글\n".length + 1, result.blocks.first { it.id == "p1" }.position)
    }

    @Test
    fun `받아쓴 글이 없으면 빈 칸만 만든다`() {
        val result = Transcript.afterBlock("메모", listOf(audio), audio, "   ")

        assertEquals("메모\n", result.content)
        assertEquals(result.content.length, result.cursor)
    }

    @Test
    fun `이미 줄이 끝나 있으면 줄바꿈을 겹치지 않는다`() {
        val block = audio.copy(position = 3)
        val result = Transcript.afterBlock("메모\n", listOf(block), block, "다음 말")

        assertEquals("메모\n다음 말\n", result.content)
    }

    @Test
    fun `받아쓴 글자를 지운다`() {
        val content = "회의 준비\n내일 세시에 회의\n다음 메모"
        assertEquals("회의 준비\n다음 메모", Transcript.removeText(content, "내일 세시에 회의"))
        assertEquals(content, Transcript.removeText(content, "없는 글"))
    }
}
