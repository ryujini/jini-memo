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

/** v1.1.0: 손글씨·사진에서 읽은 글자도 검색되고, 잠긴 메모는 내용을 가립니다. */
class NoteTextV110Test {

    @Test
    fun `손글씨에서 읽은 글자로도 검색된다`() {
        val note = Note(id = "1", content = "", ocrText = "회의는 금요일 세 시")

        assertTrue(NoteText.matches(note, "금요일"))
        assertEquals(listOf("1"), NoteText.filter(listOf(note), "금요일").map { it.id })
    }

    @Test
    fun `사진에서 읽은 글자로도 검색된다`() {
        val note = Note(id = "1", title = "영수증", imageText = "커피 4500원")

        assertTrue(NoteText.matches(note, "4500"))
    }

    @Test
    fun `본문이 없으면 읽어 낸 글자를 미리보기로 보여 준다`() {
        val note = Note(id = "1", ocrText = "장보기 우유 계란")

        assertEquals("장보기 우유 계란", NoteText.preview(note))
        assertTrue(NoteText.displayTitle(note).contains("장보기"))
    }

    @Test
    fun `잠긴 메모는 목록에서 내용을 가린다`() {
        val note = Note(id = "1", content = "아무도 보면 안 되는 내용", locked = true, pinHash = Pin.create("1234"))

        assertEquals(NoteText.LOCKED_PREVIEW, NoteText.preview(note))
    }

    @Test
    fun `손글씨만 있는 메모는 손글씨 메모로 보여 준다`() {
        val note = Note(id = "1", ink = Ink.encode(listOf(InkStroke(listOf(InkPoint(1f, 1f), InkPoint(2f, 2f)), 0, 3f))))

        assertEquals("✍ 손글씨 메모", NoteText.preview(note))
    }

    @Test
    fun `빈 메모 판단에 손글씨와 사진도 들어간다`() {
        assertFalse(Note(id = "1", ocrText = "읽은 글자").isEmpty)
        assertFalse(Note(id = "2", image = "base64").isEmpty)
        assertTrue(Note(id = "3").isEmpty)
    }
}
