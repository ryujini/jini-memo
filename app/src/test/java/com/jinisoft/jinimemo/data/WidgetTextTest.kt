package com.jinisoft.jinimemo.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetTextTest {

    private val notes = listOf(
        Note(id = "old", title = "예전 메모", content = "예전 내용", updatedAt = 100),
        Note(id = "new", title = "최근 메모", content = "최근 내용", updatedAt = 300),
        Note(id = "gone", title = "지운 메모", content = "지운 내용", updatedAt = 500, deleted = true),
    )

    @Test
    fun `고정한 메모가 없으면 가장 최근 메모를 보여 준다`() {
        val content = WidgetText.content(notes, pinnedId = null)

        assertEquals("new", content.noteId)
        assertEquals("최근 메모", content.title)
        assertEquals("최근 내용", content.body)
        assertTrue(content.hasNote)
        assertFalse(content.locked)
    }

    @Test
    fun `지운 메모는 고르지 않는다`() {
        val content = WidgetText.content(notes, pinnedId = "gone")

        assertEquals("new", content.noteId)
    }

    @Test
    fun `고정한 메모가 있으면 그 메모를 보여 준다`() {
        val content = WidgetText.content(notes, pinnedId = "old")

        assertEquals("old", content.noteId)
        assertEquals("예전 메모", content.title)
    }

    @Test
    fun `잠긴 메모는 내용을 숨기고 잠김만 알려 준다`() {
        val locked = Note(
            id = "lock",
            title = "비밀",
            content = "아무도 보면 안 되는 내용",
            locked = true,
            pinHash = "salt:hash",
            updatedAt = 900,
        )

        val content = WidgetText.content(listOf(locked), pinnedId = null)

        assertEquals("lock", content.noteId)
        assertEquals(WidgetText.LOCKED_TEXT, content.title)
        assertEquals("", content.body)
        assertTrue(content.hasNote)
        assertTrue(content.locked)
    }

    @Test
    fun `메모가 없으면 새 메모를 권하는 안내를 보여 준다`() {
        val content = WidgetText.content(emptyList(), pinnedId = null)

        assertNull(content.noteId)
        assertEquals(WidgetText.EMPTY_TITLE, content.title)
        assertEquals(WidgetText.EMPTY_BODY, content.body)
        assertFalse(content.hasNote)
    }

    @Test
    fun `긴 미리보기는 잘라서 보여 준다`() {
        val long = Note(id = "long", title = "긴 메모", content = "가".repeat(400), updatedAt = 10)

        val content = WidgetText.content(listOf(long), pinnedId = null)

        assertTrue(content.body.endsWith("…"))
        assertTrue(content.body.length <= WidgetText.MAX_BODY + 1)
    }

    @Test
    fun `제목이 비면 본문 첫 줄을 제목처럼 보여 준다`() {
        val note = Note(id = "t", title = "", content = "첫 줄\n둘째 줄", updatedAt = 10)

        val content = WidgetText.content(listOf(note), pinnedId = null)

        assertEquals("첫 줄", content.title)
        assertEquals("첫 줄 둘째 줄", content.body)
    }
}
