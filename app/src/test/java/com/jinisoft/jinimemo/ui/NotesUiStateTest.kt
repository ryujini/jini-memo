package com.jinisoft.jinimemo.ui

import com.jinisoft.jinimemo.data.Note
import com.jinisoft.jinimemo.sync.SyncState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotesUiStateTest {

    private fun note(id: String, title: String, updatedAt: Long, deleted: Boolean = false) =
        Note(id = id, title = title, content = "", updatedAt = updatedAt, deleted = deleted)

    private val notes = listOf(
        note("1", "첫 번째", 100),
        note("2", "두 번째", 300),
        note("3", "지운 메모", 400, deleted = true),
    )

    @Test
    fun `목록은 지운 것을 빼고 최신 순으로 보여 준다`() {
        val state = NotesUiState(notes = notes)

        assertEquals(listOf("2", "1"), state.visibleNotes.map { it.id })
    }

    @Test
    fun `검색어로 목록을 거른다`() {
        val state = NotesUiState(notes = notes, query = "두 번")

        assertEquals(listOf("2"), state.visibleNotes.map { it.id })
        assertTrue(state.searchActive)
    }

    @Test
    fun `로그인하지 않았으면 폰에만 저장으로 표시한다`() {
        val state = NotesUiState(notes = notes)

        assertFalse(state.synced)
        assertEquals("이 폰에만 저장", state.syncLabel)
    }

    @Test
    fun `로그인했으면 동기화 상태를 보여 준다`() {
        val synced = NotesUiState(accountEmail = "a@b.com", syncState = SyncState.SYNCED)
        assertEquals("내 드라이브와 동기화됨", synced.syncLabel)

        val syncing = NotesUiState(accountEmail = "a@b.com", syncState = SyncState.SYNCING)
        assertEquals("드라이브 동기화 중…", syncing.syncLabel)

        val error = NotesUiState(accountEmail = "a@b.com", syncState = SyncState.ERROR)
        assertEquals("동기화 오류", error.syncLabel)
    }

    @Test
    fun `편집 중인 메모가 저장소에 있는지 구분한다`() {
        val saved = NotesUiState(notes = notes, selectedId = "1")
        val draft = NotesUiState(notes = notes, selectedId = "새-id")

        assertTrue(saved.editingSaved)
        assertFalse(draft.editingSaved)
    }
}
