package com.jinisoft.jinimemo.ui

import android.app.Activity
import android.app.Application
import android.content.IntentSender
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.jinisoft.jinimemo.auth.DriveConsentRequired
import com.jinisoft.jinimemo.auth.GoogleAuth
import com.jinisoft.jinimemo.data.Note
import com.jinisoft.jinimemo.data.NoteText
import com.jinisoft.jinimemo.data.NotesLocalStore
import com.jinisoft.jinimemo.drive.DriveClient
import com.jinisoft.jinimemo.sync.DriveNotesSync
import com.jinisoft.jinimemo.sync.SyncState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

/** 화면이 그리는 데 필요한 모든 상태. */
data class NotesUiState(
    val notes: List<Note> = emptyList(),
    val selectedId: String? = null,
    val title: String = "",
    val content: String = "",
    val query: String = "",
    val panelOpen: Boolean = false,
    val accountEmail: String? = null,
    val signingIn: Boolean = false,
    val syncState: SyncState = SyncState.IDLE,
    val syncMessage: String? = null,
    val savedAt: Long? = null,
    val message: String? = null,
    /** 드라이브 동의 화면을 띄워야 할 때 채워집니다. */
    val pendingConsent: IntentSender? = null,
) {
    /** 목록에 보여 줄 메모(지운 것 제외, 검색어로 거른 것). */
    val visibleNotes: List<Note> get() = NoteText.filter(notes, query)

    val searchActive: Boolean get() = query.isNotBlank()

    /** 지금 편집 중인 메모가 저장소에 있는지. */
    val editingSaved: Boolean get() = notes.any { it.id == selectedId }

    /** 다른 폰과 연결되어 있는지. */
    val synced: Boolean get() = accountEmail != null

    val syncLabel: String
        get() = when {
            accountEmail == null -> "이 폰에만 저장"
            syncState == SyncState.SYNCING -> "드라이브 동기화 중…"
            syncState == SyncState.ERROR -> "동기화 오류"
            syncState == SyncState.SYNCED -> "내 드라이브와 동기화됨"
            else -> "드라이브 연결됨"
        }
}

/**
 * 메모 화면의 상태와 저장·동기화를 맡습니다.
 *
 * - 글자를 치면 0.4초 뒤에 자동 저장합니다(폰 DB). 로그인했다면 잠시 뒤 드라이브에도 올립니다.
 * - 화면을 벗어날 때는 [flush] 로 바로 저장합니다.
 * - 로그인하지 않으면 폰 DB 에만 남습니다.
 */
class NotesViewModel(app: Application) : AndroidViewModel(app) {

    private val store = NotesLocalStore(app)
    private val googleAuth = GoogleAuth(app)
    private val _state = MutableStateFlow(NotesUiState())
    val state: StateFlow<NotesUiState> = _state.asStateFlow()

    private var saveJob: Job? = null

    private val sync = DriveNotesSync(
        store = store,
        drive = DriveClient(tokenProvider = { forceRefresh -> googleAuth.currentToken(forceRefresh) }),
        onLocalChanged = { reload(keepSelection = true) },
        onState = { syncState, message ->
            _state.update { it.copy(syncState = syncState, syncMessage = message) }
        },
    )

    init {
        reload(keepSelection = true)
        googleAuth.currentUser?.let { user ->
            _state.update { it.copy(accountEmail = user.email) }
            viewModelScope.launch {
                try {
                    // 앱을 다시 열었을 때: 이미 동의한 계정이면 조용히 토큰을 받아 동기화를 이어 갑니다.
                    googleAuth.currentToken()
                    sync.start()
                } catch (e: DriveConsentRequired) {
                    _state.update {
                        it.copy(
                            syncState = SyncState.ERROR,
                            syncMessage = "드라이브 접근 권한이 필요합니다. 설정에서 '드라이브 다시 연결'을 눌러 주세요.",
                        )
                    }
                } catch (e: Exception) {
                    _state.update { it.copy(syncState = SyncState.ERROR, syncMessage = e.message) }
                }
            }
        }
    }

    // -- 목록 -------------------------------------------------------------

    fun openPanel() = _state.update { it.copy(panelOpen = true) }

    fun closePanel() = _state.update { it.copy(panelOpen = false) }

    fun togglePanel() = _state.update { it.copy(panelOpen = !it.panelOpen) }

    fun setQuery(query: String) = _state.update { it.copy(query = query) }

    /** 목록에서 메모를 고르면 편집 화면으로 넘어가며 목록이 닫힙니다. */
    fun selectNote(id: String) {
        if (id == _state.value.selectedId) {
            _state.update { it.copy(panelOpen = false) }
            return
        }
        flush()
        val note = _state.value.notes.firstOrNull { it.id == id } ?: return
        _state.update {
            it.copy(
                selectedId = note.id,
                title = note.title,
                content = note.content,
                panelOpen = false,
                savedAt = note.updatedAt.takeIf { time -> time > 0 },
            )
        }
    }

    /** 새 메모. 첫 글자를 칠 때 목록에 나타납니다. */
    fun newNote() {
        flush()
        _state.update {
            it.copy(
                selectedId = UUID.randomUUID().toString(),
                title = "",
                content = "",
                query = "",
                panelOpen = false,
                savedAt = null,
            )
        }
    }

    fun deleteSelected() {
        val current = _state.value
        val id = current.selectedId
        if (id != null && current.editingSaved) {
            val now = System.currentTimeMillis()
            val deleted = Note(id = id, title = current.title, content = current.content, updatedAt = now, deleted = true)
            viewModelScope.launch {
                withContext(Dispatchers.IO) { store.upsert(deleted) }
                reload(keepSelection = false)
                _state.update { it.copy(message = "메모를 삭제했습니다.") }
                sync.publish()
                // 삭제 뒤에도 바로 이어 쓸 수 있게 빈 새 메모를 열어 둡니다.
                if (_state.value.selectedId == null) newNote()
            }
        } else {
            reload(keepSelection = false)
        }
    }

    // -- 편집 -------------------------------------------------------------

    fun setTitle(value: String) {
        _state.update { it.copy(title = value) }
        scheduleSave()
    }

    fun setContent(value: String) {
        _state.update { it.copy(content = value) }
        scheduleSave()
    }

    /** 지금 글자를 그대로 저장합니다. 화면을 나갈 때 부릅니다. */
    fun flush() {
        saveJob?.cancel()
        saveJob = null
        persist()
    }

    private fun scheduleSave() {
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(SAVE_DELAY_MS)
            persist()
        }
    }

    private fun persist() {
        val current = _state.value
        val id = current.selectedId ?: return
        // 아직 아무것도 쓰지 않은 새 메모는 저장하지 않습니다(빈 메모가 쌓이지 않게).
        if (current.title.isBlank() && current.content.isBlank() && !current.editingSaved) return

        val note = Note(
            id = id,
            title = current.title,
            content = current.content,
            updatedAt = System.currentTimeMillis(),
        )
        _state.update { it.copy(savedAt = note.updatedAt) }
        viewModelScope.launch {
            withContext(Dispatchers.IO) { store.upsert(note) }
            val list = withContext(Dispatchers.IO) { store.loadVisible() }
            _state.update { it.copy(notes = list) }
            sync.publish()
        }
    }

    // -- 로그인 -----------------------------------------------------------

    fun signIn(activity: Activity) {
        if (_state.value.signingIn) return
        _state.update { it.copy(signingIn = true) }
        viewModelScope.launch {
            try {
                val user = googleAuth.signIn(activity)
                _state.update { it.copy(accountEmail = user.email) }
                // 드라이브 권한은 따로 확인합니다. 여기서 실패해도 로그인 자체는 유지합니다.
                try {
                    googleAuth.ensureDriveAccess(activity)
                    _state.update {
                        it.copy(signingIn = false, message = "${user.email} 계정으로 로그인했습니다. 메모가 내 드라이브에 저장됩니다.")
                    }
                    sync.start()
                } catch (consent: DriveConsentRequired) {
                    _state.update { it.copy(signingIn = false, pendingConsent = consent.intentSender) }
                } catch (drive: Exception) {
                    _state.update {
                        it.copy(
                            signingIn = false,
                            message = "로그인했습니다. 드라이브 연결은 설정에서 '드라이브 다시 연결'을 눌러 주세요.",
                            syncState = SyncState.ERROR,
                            syncMessage = drive.message,
                        )
                    }
                }
            } catch (e: GetCredentialCancellationException) {
                _state.update { it.copy(signingIn = false, message = "로그인을 취소했습니다.") }
            } catch (e: NoCredentialException) {
                _state.update {
                    it.copy(
                        signingIn = false,
                        message = "이 폰에 Google 계정이 없어 로그인할 수 없습니다. 폰 설정 > 계정에서 Google 계정을 추가해 주세요.",
                    )
                }
            } catch (e: Exception) {
                _state.update { it.copy(signingIn = false, message = "로그인하지 못했습니다: ${e.message}") }
            }
        }
    }

    /** 드라이브 접근 동의를 다시 요청합니다(설정 화면). */
    fun reconnect(activity: Activity) {
        if (_state.value.signingIn) return
        _state.update { it.copy(signingIn = true) }
        viewModelScope.launch {
            try {
                googleAuth.ensureDriveAccess(activity)
                sync.start()
                _state.update { it.copy(signingIn = false, message = "드라이브 동기화를 다시 시작했습니다.") }
            } catch (e: DriveConsentRequired) {
                _state.update { it.copy(signingIn = false, pendingConsent = e.intentSender) }
            } catch (e: Exception) {
                _state.update { it.copy(signingIn = false, message = "연결하지 못했습니다: ${e.message}") }
            }
        }
    }

    /** 동의 화면에서 돌아왔을 때. */
    fun onConsentResult(granted: Boolean) {
        _state.update { it.copy(pendingConsent = null) }
        if (!granted) {
            _state.update { it.copy(message = "드라이브 접근을 허용하지 않아 동기화를 시작할 수 없습니다.") }
            return
        }
        viewModelScope.launch {
            try {
                googleAuth.currentToken(forceRefresh = true)
                sync.start()
                _state.update { it.copy(message = "드라이브 동기화를 시작했습니다.") }
            } catch (e: Exception) {
                _state.update { it.copy(message = "동기화를 시작하지 못했습니다: ${e.message}") }
            }
        }
    }

    fun signOut() {
        sync.stop()
        googleAuth.signOut()
        _state.update {
            it.copy(accountEmail = null, syncState = SyncState.IDLE, message = "로그아웃했습니다. 메모는 이 폰에 그대로 있습니다.")
        }
    }

    fun consumeMessage() = _state.update { it.copy(message = null) }

    /** 앱이 다시 앞으로 나올 때 다른 폰의 변경을 확인합니다. */
    fun refreshNow() {
        if (_state.value.accountEmail != null) sync.pullNow()
    }

    // -- 내부 -------------------------------------------------------------

    private fun reload(keepSelection: Boolean) {
        viewModelScope.launch {
            val list = withContext(Dispatchers.IO) { store.loadVisible() }
            _state.update { current ->
                val stillThere = list.any { it.id == current.selectedId }
                // 아직 저장 전인 새 메모(draft)는 다시 불러와도 편집 중인 내용을 유지합니다.
                val editingDraft = current.selectedId != null && !current.editingSaved
                val selection = if (stillThere || editingDraft) current.selectedId else null
                val note = list.firstOrNull { it.id == selection }
                current.copy(
                    notes = list,
                    selectedId = selection,
                    title = when {
                        note != null -> note.title
                        editingDraft -> current.title
                        else -> ""
                    },
                    content = when {
                        note != null -> note.content
                        editingDraft -> current.content
                        else -> ""
                    },
                )
            }
        }
    }

    private companion object {
        const val SAVE_DELAY_MS = 400L
    }
}
