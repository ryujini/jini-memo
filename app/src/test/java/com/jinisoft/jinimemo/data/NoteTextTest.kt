package com.jinisoft.jinimemo.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteTextTest {

    private fun note(
        id: String = "1",
        title: String = "",
        content: String = "",
        updatedAt: Long = 0L,
        deleted: Boolean = false,
    ) = Note(id = id, title = title, content = content, updatedAt = updatedAt, deleted = deleted)

    @Test
    fun `제목이 있으면 앞뒤 공백을 지운 제목을 보여 준다`() {
        assertEquals("장보기 목록", NoteText.displayTitle(note(title = "  장보기 목록  ")))
    }

    @Test
    fun `제목이 없으면 본문 첫 줄을 제목처럼 보여 준다`() {
        val note = note(content = "\n\n  오늘 할 일  \n두 번째 줄")

        assertEquals("오늘 할 일", NoteText.displayTitle(note))
    }

    @Test
    fun `제목도 본문도 없으면 제목 없음으로 보여 준다`() {
        assertEquals(NoteText.UNTITLED, NoteText.displayTitle(note(content = "   \n  ")))
    }

    @Test
    fun `본문 첫 줄이 길면 줄여서 보여 준다`() {
        val note = note(content = "가".repeat(100))

        val title = NoteText.displayTitle(note)

        assertEquals(61, title.length)
        assertTrue(title.endsWith("…"))
    }

    @Test
    fun `미리보기는 줄바꿈과 여러 칸 띄우기를 한 칸으로 줄인다`() {
        val note = note(content = "첫 줄\n\n   둘째   줄")

        assertEquals("첫 줄 둘째 줄", NoteText.preview(note))
    }

    @Test
    fun `본문이 없으면 내용 없음으로 보여 준다`() {
        assertEquals(NoteText.EMPTY_PREVIEW, NoteText.preview(note(content = "  ")))
    }

    @Test
    fun `미리보기가 길면 줄인다`() {
        val preview = NoteText.preview(note(content = "나".repeat(200)))

        assertEquals(NoteText.MAX_PREVIEW + 1, preview.length)
        assertTrue(preview.endsWith("…"))
    }

    @Test
    fun `검색은 제목과 본문을 모두 보고 대소문자를 가리지 않는다`() {
        val note = note(title = "회의 메모", content = "다음 주 Monday 일정")

        assertTrue(NoteText.matches(note, "회의"))
        assertTrue(NoteText.matches(note, "monday"))
        assertTrue(NoteText.matches(note, "  일정 "))
        assertFalse(NoteText.matches(note, "장보기"))
    }

    @Test
    fun `검색어가 비면 모든 메모가 걸린다`() {
        assertTrue(NoteText.matches(note(title = "아무거나"), ""))
        assertTrue(NoteText.matches(note(title = "아무거나"), "   "))
    }

    @Test
    fun `목록은 지운 메모를 빼고 최신 순으로, 검색어로 거른다`() {
        val notes = listOf(
            note(id = "1", title = "오래된 메모", updatedAt = 100),
            note(id = "2", title = "새 메모", content = "검색어 들어 있음", updatedAt = 300),
            note(id = "3", title = "지운 메모", updatedAt = 400, deleted = true),
        )

        val all = NoteText.filter(notes, "")
        assertEquals(listOf("2", "1"), all.map { it.id })

        val searched = NoteText.filter(notes, "검색어")
        assertEquals(listOf("2"), searched.map { it.id })

        assertEquals(emptyList<Note>(), NoteText.filter(notes, "없는말"))
    }
}
