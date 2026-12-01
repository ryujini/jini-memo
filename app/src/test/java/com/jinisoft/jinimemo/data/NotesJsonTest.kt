package com.jinisoft.jinimemo.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NotesJsonTest {

    @Test
    fun `저장한 메모를 그대로 다시 읽는다`() {
        val notes = listOf(
            Note(id = "a", title = "장보기", content = "우유\n계란", updatedAt = 1000, deleted = false),
            Note(id = "b", title = "", content = "지운 메모", updatedAt = 2000, deleted = true),
        )

        val decoded = NotesJson.decode(NotesJson.encode(notes, savedAt = 1234))

        assertEquals(1234L, decoded?.savedAt)
        assertEquals(notes, decoded?.notes)
    }

    @Test
    fun `한글과 줄바꿈이 깨지지 않는다`() {
        val note = Note(id = "k", title = "메모 제목 ‘따옴표’", content = "첫 줄\n둘째 줄 \"인용\"", updatedAt = 5)

        val decoded = NotesJson.decode(NotesJson.encode(listOf(note)))

        assertEquals(note, decoded?.notes?.single())
    }

    @Test
    fun `메모가 없어도 읽을 수 있다`() {
        val decoded = NotesJson.decode(NotesJson.encode(emptyList(), savedAt = 1))

        assertEquals(0, decoded?.notes?.size)
        assertEquals(1L, decoded?.savedAt)
    }

    @Test
    fun `빈 파일이나 깨진 내용은 null 로 돌려준다`() {
        assertNull(NotesJson.decode(""))
        assertNull(NotesJson.decode("not json"))
        assertNull(NotesJson.decode("{]"))
    }

    @Test
    fun `id 가 없는 메모는 건너뛴다`() {
        val decoded = NotesJson.decode("""{"version":1,"savedAt":0,"notes":[{"title":"아이디 없음"},{"id":"ok","title":"정상"}]}""")

        assertEquals(listOf("ok"), decoded?.notes?.map { it.id })
    }

    @Test
    fun `저장 형식에 버전이 들어간다`() {
        val text = NotesJson.encode(listOf(Note(id = "a", updatedAt = 1)))

        assertTrue(text.contains("\"version\":${NotesJson.VERSION}"))
        assertTrue(text.contains("\"notes\""))
    }
}
