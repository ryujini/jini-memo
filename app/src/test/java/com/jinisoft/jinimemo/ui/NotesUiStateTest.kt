package com.jinisoft.jinimemo.ui

import com.jinisoft.jinimemo.data.MediaItem
import com.jinisoft.jinimemo.data.MediaType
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

    @Test
    fun `잠긴 메모는 암호를 물어야 열린다`() {
        val locked = Note(id = "9", title = "잠긴 메모", locked = true, pinHash = "salt:hash", updatedAt = 500)
        val state = NotesUiState(notes = listOf(locked), selectedId = "1")

        assertTrue(state.requiresPin(locked))
        assertTrue(state.copy(unlockedIds = setOf("9")).requiresPin(locked).not())
        assertFalse(state.requiresPin(locked.copy(locked = false)))
    }

    @Test
    fun `방금 잠근 메모는 풀어 둔 목록에서 빠져 다시 열 때 암호를 묻는다`() {
        val locked = Note(id = "9", title = "잠긴 메모", locked = true, pinHash = "salt:hash", updatedAt = 500)
        // 목록에서 열어 암호를 풀어 둔 상태에서, 다시 잠금을 걸면
        val unlocked = NotesUiState(notes = listOf(locked), unlockedIds = setOf("9", "2"))
        assertFalse(unlocked.requiresPin(locked))

        val afterLock = unlocked.copy(unlockedIds = unlocked.unlockedAfterLock("9"))
        assertEquals(setOf("2"), afterLock.unlockedIds)
        assertTrue(afterLock.requiresPin(locked))
    }

    @Test
    fun `드라이브에서 처음 불러오는 동안 로딩을 표시한다`() {
        assertFalse(NotesUiState().loadingFromDrive)

        val loading = NotesUiState(
            accountEmail = "a@b.com",
            syncState = SyncState.SYNCING,
            loadingFromDrive = true,
        )
        assertTrue(loading.loadingFromDrive)
    }

    @Test
    fun `잠긴 메모는 편집 화면에서도 내용을 가린다`() {
        val locked = NotesUiState(selectedId = "9", locked = true, pinHash = "salt:hash")
        assertFalse(locked.currentReadable)

        val unlocked = locked.copy(unlockedIds = setOf("9"))
        assertTrue(unlocked.currentReadable)
    }

    @Test
    fun `붙인 사진과 동영상을 상태에서 구분한다`() {
        val empty = NotesUiState(notes = notes)
        assertFalse(empty.hasAttachments)
        assertFalse(empty.hasVideoAttachment)

        val withPhoto = empty.copy(
            attachments = listOf(MediaItem(MediaType.PHOTO, base64 = "abc")),
        )
        assertTrue(withPhoto.hasAttachments)
        assertFalse(withPhoto.hasVideoAttachment)

        val withVideo = empty.copy(
            attachments = listOf(MediaItem(MediaType.VIDEO, file = "v_1.mp4")),
        )
        assertTrue(withVideo.hasAttachments)
        assertTrue(withVideo.hasVideoAttachment)
    }

    @Test
    fun `위젯에 고정한 메모를 상태에 담는다`() {
        assertEquals("", NotesUiState().widgetNoteId)

        val pinned = NotesUiState(widgetNoteId = "1")
        assertEquals("1", pinned.widgetNoteId)
    }
}
