package com.jinisoft.jinimemo.ui

import android.app.Activity
import android.app.Application
import android.content.IntentSender
import android.net.Uri
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.jinisoft.jinimemo.ai.AiRouting
import com.jinisoft.jinimemo.ai.BasicCleanup
import com.jinisoft.jinimemo.ai.EventDraft
import com.jinisoft.jinimemo.ai.EventJson
import com.jinisoft.jinimemo.ai.EventParser
import com.jinisoft.jinimemo.ai.GeminiClient
import com.jinisoft.jinimemo.ai.ImageStore
import com.jinisoft.jinimemo.ai.InkImage
import com.jinisoft.jinimemo.ai.OfflineText
import com.jinisoft.jinimemo.ai.Summarizer
import com.jinisoft.jinimemo.auth.CalendarConsentRequired
import com.jinisoft.jinimemo.auth.DriveConsentRequired
import com.jinisoft.jinimemo.auth.GoogleAuth
import com.jinisoft.jinimemo.calendar.CalendarApiException
import com.jinisoft.jinimemo.calendar.GoogleCalendarClient
import com.jinisoft.jinimemo.calendar.PhoneCalendar
import com.jinisoft.jinimemo.data.Ink
import com.jinisoft.jinimemo.data.InkStroke
import com.jinisoft.jinimemo.data.BlockItem
import com.jinisoft.jinimemo.data.Blocks
import com.jinisoft.jinimemo.data.Media
import com.jinisoft.jinimemo.data.MediaItem
import com.jinisoft.jinimemo.data.Note
import com.jinisoft.jinimemo.data.NoteText
import com.jinisoft.jinimemo.data.NotesLocalStore
import com.jinisoft.jinimemo.data.Pin
import com.jinisoft.jinimemo.data.Transcript
import com.jinisoft.jinimemo.data.Version
import com.jinisoft.jinimemo.drive.DriveClient
import com.jinisoft.jinimemo.media.AttachmentStore
import com.jinisoft.jinimemo.media.AudioPlayer
import com.jinisoft.jinimemo.media.AudioTranscriber
import com.jinisoft.jinimemo.net.NetworkGate
import com.jinisoft.jinimemo.media.BlockStore
import com.jinisoft.jinimemo.media.VoiceRecorder
import com.jinisoft.jinimemo.nearby.NearbyPermissions
import com.jinisoft.jinimemo.nearby.NearbyReceiveService
import com.jinisoft.jinimemo.nearby.NearbySender
import com.jinisoft.jinimemo.nearby.NearbySensitivity
import com.jinisoft.jinimemo.settings.AiModel
import com.jinisoft.jinimemo.settings.AppSettings
import com.jinisoft.jinimemo.settings.SettingsStore
import com.jinisoft.jinimemo.settings.ThemeMode
import com.jinisoft.jinimemo.sync.DriveNotesSync
import com.jinisoft.jinimemo.sync.SyncState
import com.jinisoft.jinimemo.tts.NoteTts
import com.jinisoft.jinimemo.update.UpdateBus
import com.jinisoft.jinimemo.update.UpdateChecker
import com.jinisoft.jinimemo.update.UpdateManager
import com.jinisoft.jinimemo.update.UpdateService
import com.jinisoft.jinimemo.widget.MemoWidgetProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale
import java.util.UUID

/** 편집 화면에서 글을 쓰는지, 손으로 쓰는지. */
enum class EditorMode { TEXT, INK }

/** 손글씨 도구. */
enum class InkTool { PEN, HIGHLIGHTER, ERASER, LASSO }

/** 목록에서 꾹 눌러 암호를 걸 때 / 풀 때 / 잠긴 메모를 열 때. */
enum class PinMode { LOCK, UNLOCK, OPEN }

data class PinPrompt(
    val noteId: String,
    val mode: PinMode,
    val title: String = "",
    val error: String? = null,
)

/** AI 요약 팝업. */
data class SummaryDialog(
    val noteId: String,
    val loading: Boolean = true,
    val engine: String = "",
    val text: String? = null,
    val error: String? = null,
)

/** 동의 화면이 어느 권한을 위한 것인지. */
enum class ConsentPurpose { DRIVE, CALENDAR }

/** 일정을 어디에 등록할지. */
enum class ScheduleTarget(val label: String) {
    GOOGLE("구글 캘린더"),
    PHONE("폰 캘린더"),
}

/** 목록에서 '일정 등록'을 눌렀을 때 띄우는 확인 팝업. */
data class ScheduleDialog(
    val noteId: String,
    val loading: Boolean = true,
    val engine: String = "",
    val title: String = "",
    /** 시작·끝 시각(밀리초). */
    val start: Long = 0L,
    val end: Long = 0L,
    val description: String = "",
    val target: ScheduleTarget = ScheduleTarget.PHONE,
    val targetName: String = "",
    val hint: String? = null,
    val error: String? = null,
    val saving: Boolean = false,
    val done: Boolean = false,
    /** 구글 캘린더가 실패했을 때 폰 캘린더로 대신 등록할 수 있는지. */
    val canFallback: Boolean = false,
)

/** 본문 입력 커서를 어디로 옮길지 알려 주는 요청(토큰이 바뀔 때마다 한 번씩). */
data class CursorFocus(val token: Long, val offset: Int)

/** 'AI 본문 내용 정리' 결과 팝업(요약과 별개). */
data class CleanupDialog(
    val noteId: String,
    val loading: Boolean = true,
    val engine: String = "",
    val text: String? = null,
    val error: String? = null,
)

/** 손글씨에서 읽은 글자를 보여 주는 팝업. */
data class OcrDialog(
    val noteId: String,
    val loading: Boolean = true,
    val text: String? = null,
    val error: String? = null,
)

/** 최신 버전 확인·미리 받기·설치 대기 상태. */
data class UpdateUi(
    val checking: Boolean = false,
    val checked: Boolean = false,
    val info: UpdateChecker.Info? = null,
    val error: String? = null,
    val latest: Boolean = false,
    /** 미리 받는 중인지, 얼마나 받았는지. */
    val downloading: Boolean = false,
    val percent: Float? = null,
    val label: String = "",
    /** 다 받아서 바로 설치할 수 있는 버전. */
    val readyVersion: String? = null,
    /** 앱 안에 "지금 바로 업데이트할까요?" 를 띄울 버전. */
    val offerVersion: String? = null,
    val installing: Boolean = false,
)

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
    /** 드라이브에서 메모를 처음 불러오는 중(로그인·앱 시작 직후). 화면에 로딩을 보여 줍니다. */
    val loadingFromDrive: Boolean = false,
    val savedAt: Long? = null,
    val message: String? = null,
    /** 드라이브 동의 화면을 띄워야 할 때 채워집니다. */
    val pendingConsent: IntentSender? = null,
    /** 그 동의가 드라이브 접근인지, 구글 캘린더 접근인지. */
    val consentPurpose: ConsentPurpose = ConsentPurpose.DRIVE,

    // -- 일정 등록 --------------------------------------------------------
    val schedule: ScheduleDialog? = null,
    /** 캘린더 권한을 요청해야 할 때(화면이 권한 창을 띄웁니다). */
    val calendarPermissionPending: Boolean = false,

    // -- 받아쓰기 --------------------------------------------------------
    /** 지금 글자로 바꾸는 중인 음성 메모 ID. */
    val transcribingId: String? = null,
    /** 본문 커서를 옮겨 달라는 요청(받아쓴 글자 뒤 새 칸으로). */
    val cursorFocus: CursorFocus? = null,

    // -- 손글씨 ----------------------------------------------------------
    val editorMode: EditorMode = EditorMode.TEXT,
    val strokes: List<InkStroke> = emptyList(),
    val selectedStrokes: Set<Int> = emptySet(),
    val inkTool: InkTool = InkTool.PEN,
    val inkColor: Int = Ink.DEFAULT_COLOR,
    val inkWidth: Float = Ink.DEFAULT_WIDTH_DP,
    val ocrText: String = "",

    // -- 사진·동영상 -------------------------------------------------------
    /** 메모에 붙인 사진·동영상(붙인 순서). 첫 사진은 저장할 때 [Note.image] 칸으로도 함께 둡니다. */
    val attachments: List<MediaItem> = emptyList(),
    val imageText: String = "",

    // -- 본문 안에 넣은 첨부 (v1.1.6) --------------------------------------
    /** 본문 안에 넣은 음성 메모·사진·동영상·첨부파일([BlockItem.position] 자리에 그립니다). */
    val blocks: List<BlockItem> = emptyList(),
    /** 마지막으로 커서가 있던 본문 글자 위치. 삽입 메뉴가 이 자리에 넣습니다. */
    val cursorAt: Int = 0,
    /** 음성 메모를 녹음하는 중인지. */
    val recording: Boolean = false,
    val recordingStartedAt: Long = 0L,

    // -- 잠금 ------------------------------------------------------------
    val locked: Boolean = false,
    val pinHash: String = "",
    val unlockedIds: Set<String> = emptySet(),
    val pinPrompt: PinPrompt? = null,

    // -- AI · 설정 · 업데이트 --------------------------------------------
    val aiModel: AiModel = AiModel.BASIC,
    val theme: ThemeMode = ThemeMode.LIGHT,
    /** 설정에 내가 저장해 둔 제미나이 키가 있는지(키 지우기 단추·안내문). */
    val geminiKeySet: Boolean = false,
    /** 앱을 빌드할 때 넣어 둔 기본 제미나이 키가 있는지. */
    val geminiBuiltIn: Boolean = false,
    /** 설정 › 인터넷의 '외부 인터넷 연결 허용'(기본 켜짐). */
    val internetAllowed: Boolean = true,
    val summary: SummaryDialog? = null,
    val cleanup: CleanupDialog? = null,
    val ocrDialog: OcrDialog? = null,
    val update: UpdateUi = UpdateUi(),

    // -- 읽어 주기 -------------------------------------------------------
    val ttsSpeaking: Boolean = false,
    val ttsVoice: String? = null,

    val busyLabel: String? = null,

    /** 홈 화면 위젯에 고정해 보여 줄 메모 ID(비어 있으면 최근 메모). */
    val widgetNoteId: String = "",

    /** 근거리 수신 대기 상태(v1.2.0). */
    val nearbyReceiveEnabled: Boolean = false,
    val nearbySensitivity: NearbySensitivity = NearbySensitivity.NORMAL,
    /** 근거리 수신 대기 안내 문구(권한이 없거나 블루투스가 꺼졌을 때). */
    val nearbyStatus: String = "",

    /** 위젯에서 메모를 열어 달라고 할 때마다 1씩 늘어납니다(설정 화면을 벗어나는 신호). */
    val openEditorSignal: Int = 0,
) {
    /** 지금 메모에 붙인 사진·동영상이 있는지. */
    val hasAttachments: Boolean get() = attachments.isNotEmpty()

    /** 본문 안에 넣은 첨부가 있는지. */
    val hasInlineBlocks: Boolean get() = blocks.isNotEmpty()

    /** 지금 메모에 붙인 동영상이 있는지. */
    val hasVideoAttachment: Boolean get() = attachments.any { it.isVideo }

    /** 목록에 보여 줄 메모(지운 것 제외, 검색어로 거른 것). */
    val visibleNotes: List<Note> get() = NoteText.filter(notes, query)

    val searchActive: Boolean get() = query.isNotBlank()

    /** 지금 편집 중인 메모가 저장소에 있는지. */
    val editingSaved: Boolean get() = notes.any { it.id == selectedId }

    /** 다른 폰과 연결되어 있는지. */
    val synced: Boolean get() = accountEmail != null

    /** 지금 메모에 암호가 걸려 있는지. */
    val currentLocked: Boolean get() = Pin.isLocked(locked, pinHash)

    /** 지금 메모가 이번에 풀렸는지(잠겨 있어도 내용을 보여 줄 수 있는지). */
    val currentReadable: Boolean
        get() = !currentLocked || selectedId == null || selectedId in unlockedIds

    /** 이 메모를 열 때 암호를 물어야 하는지. 잠긴 메모라도 이번에 이미 푼 메모면 묻지 않습니다. */
    fun requiresPin(note: Note): Boolean = note.isLocked && note.id !in unlockedIds

    /** 잠금을 건 메모는 '이번에 푼 메모'에서 빼야, 다시 열 때 암호를 묻습니다. */
    fun unlockedAfterLock(noteId: String): Set<String> = unlockedIds - noteId

    val hasHandwriting: Boolean get() = strokes.isNotEmpty()

    val syncLabel: String
        get() = when {
            accountEmail == null -> "이 폰에만 저장"
            syncState == SyncState.SYNCING -> "드라이브 동기화 중…"
            syncState == SyncState.ERROR -> "동기화 오류"
            syncState == SyncState.SYNCED -> "내 드라이브와 동기화됨"
            else -> "드라이브 연결됨"
        }

    val updateLabel: String
        get() = when {
            update.checking -> "확인 중…"
            update.downloading && update.percent != null -> "새 버전 내려받는 중 ${(update.percent * 100).toInt()}%"
            update.downloading -> update.label.ifBlank { "새 버전 받는 중…" }
            update.error != null -> "확인 실패"
            update.readyVersion != null -> "새 버전 v${update.readyVersion} 준비됨"
            update.latest -> "최신 버전입니다"
            update.info != null -> "새 버전 v${update.info.version}"
            else -> "아직 확인하지 않음"
        }
}

/**
 * 메모 화면의 상태와 저장·동기화·손글씨·AI·읽어 주기를 맡습니다.
 *
 * - 글자를 치면 0.4초 뒤에 자동 저장합니다(폰 DB). 로그인했다면 잠시 뒤 드라이브에도 올립니다.
 * - 손글씨는 획을 그을 때마다 저장하고, 잠시 멈추면 글자로 읽어 검색에 쓰이게 합니다.
 * - 화면을 벗어날 때는 [flush] 로 바로 저장합니다.
 */
class NotesViewModel(app: Application) : AndroidViewModel(app) {

    private val store = NotesLocalStore(app)
    private val settingsStore = SettingsStore(app)
    private val googleAuth = GoogleAuth(app)
    private val _state = MutableStateFlow(NotesUiState())
    val state: StateFlow<NotesUiState> = _state.asStateFlow()

    /** 근거리 전송(v1.2.0). */
    private val nearbySender = NearbySender(app.applicationContext)

    private var saveJob: Job? = null
    private var inkOcrJob: Job? = null
    private var widgetRefreshJob: Job? = null
    /** 위젯에서 눌러 열려고 기다리는 메모 ID(목록을 아직 못 읽었을 때). */
    private var pendingOpenId: String? = null
    /** 앱을 열면서 '가장 최근 메모 열기'를 이미 해 봤는지(한 번만). */
    private var startNotePicked = false
    private var settings: AppSettings = AppSettings()
    /** 드라이브에서 처음 불러오는 중인지. 다 불러오면 화면의 로딩 표시를 감춥니다. */
    private var initialSyncPending = false
    /** 삽입 메뉴로 고른 사진·파일을 넣을 자리(고르는 화면을 다녀오는 동안 기억). */
    private var pendingInsertAt: Int? = null
    /** 본문 자리에서 녹음하는 음성 메모. */
    private var recorder: VoiceRecorder? = null
    /** 받아쓴 글자 뒤로 커서를 옮길 때 쓰는 번호(바뀔 때마다 한 번씩). */
    private var cursorToken = 0L
    /** 폰 시간대. 구글·폰 캘린더에 일정을 넣을 때 같이 보냅니다. */
    private val zone: ZoneId get() = ZoneId.systemDefault()

    private val tts = NoteTts(app) { speaking, voice, error ->
        _state.update { it.copy(ttsSpeaking = speaking, ttsVoice = voice) }
        if (error != null) _state.update { it.copy(message = error) }
    }

    private val sync = DriveNotesSync(
        store = store,
        drive = DriveClient(tokenProvider = { forceRefresh -> googleAuth.currentToken(forceRefresh) }),
        onLocalChanged = { reload() },
        onState = { syncState, message ->
            if (syncState != SyncState.SYNCING) initialSyncPending = false
            _state.update {
                it.copy(
                    syncState = syncState,
                    syncMessage = message,
                    loadingFromDrive = initialSyncPending,
                )
            }
        },
    )

    init {
        settings = settingsStore.load()
        _state.update {
            it.copy(
                theme = settings.theme,
                aiModel = settings.aiModel,
                geminiKeySet = settings.geminiKeySaved,
                geminiBuiltIn = settings.geminiBuiltIn,
                internetAllowed = settings.internetAllowed,
                widgetNoteId = settings.widgetNoteId,
                nearbyReceiveEnabled = settings.nearbyReceiveEnabled,
                nearbySensitivity = settings.nearbySensitivity,
            )
        }
        watchUpdates()
        autoCheckUpdate()
        reload()
        googleAuth.currentUser?.let { user ->
            _state.update { it.copy(accountEmail = user.email) }
            if (!NetworkGate.isAllowed) {
                // '외부 인터넷 연결 허용'이 꺼져 있으면 로그인만 기억하고 동기화는 멈춰 둡니다.
                _state.update {
                    it.copy(
                        syncState = SyncState.IDLE,
                        syncMessage = NetworkGate.blockedMessage("드라이브 동기화"),
                        message = NetworkGate.blockedMessage("드라이브 동기화"),
                    )
                }
                return@let
            }
            viewModelScope.launch {
                try {
                    // 앱을 다시 열었을 때: 이미 동의한 계정이면 조용히 토큰을 받아 동기화를 이어 갑니다.
                    googleAuth.currentToken()
                    beginSync()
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

    /** 목록에서 메모를 고르면 편집 화면으로 넘어가며 목록이 닫힙니다. 잠긴 메모는 암호를 먼저 묻습니다. */
    fun selectNote(id: String) {
        val note = _state.value.notes.firstOrNull { it.id == id } ?: return
        if (_state.value.requiresPin(note)) {
            _state.update { it.copy(pinPrompt = PinPrompt(noteId = id, mode = PinMode.OPEN, title = NoteText.displayTitle(note))) }
            return
        }
        startNotePicked = true
        flush()
        _state.update { it.copy(panelOpen = false) }
        applyNote(note)
    }

    /** 새 메모. 첫 글자를 칠 때 목록에 나타납니다. */
    fun newNote() {
        // 사용자가 스스로 새 메모를 골랐으니, '가장 최근 메모 열기'는 더 하지 않습니다.
        startNotePicked = true
        flush()
        stopTts()
        _state.update {
            it.copy(
                selectedId = UUID.randomUUID().toString(),
                // 잠긴 메모를 떠나면 풀어 둔 표시도 지워, 다시 열 때 암호를 묻게 합니다.
                unlockedIds = it.unlockedIds - (it.selectedId ?: ""),
                title = "",
                content = "",
                strokes = emptyList(),
                selectedStrokes = emptySet(),
                ocrText = "",
                attachments = emptyList(),
                imageText = "",
                blocks = emptyList(),
                cursorAt = 0,
                recording = false,
                recordingStartedAt = 0L,
                locked = false,
                pinHash = "",
                editorMode = EditorMode.TEXT,
                inkTool = InkTool.PEN,
                query = "",
                panelOpen = false,
                savedAt = null,
            )
        }
    }

    fun deleteSelected() {
        val id = _state.value.selectedId ?: return
        deleteNote(id)
    }

    /** 목록에서 꾹 눌러 지우기. */
    fun deleteNote(id: String) {
        val current = _state.value
        val wasSelected = id == current.selectedId
        val note = current.notes.firstOrNull { it.id == id }
        if (note == null) {
            // 아직 저장되지 않은 새 메모를 지우는 경우: 편집 화면만 비웁니다.
            if (wasSelected) {
                _state.update { it.copy(selectedId = null) }
                newNote()
            }
            return
        }
        if (wasSelected) flush()
        val deleted = note.copy(updatedAt = System.currentTimeMillis(), deleted = true)
        viewModelScope.launch {
            withContext(Dispatchers.IO) { store.upsert(deleted) }
            // 지운 메모를 보고 있었다면 바로 새 메모를 열어 이어 쓸 수 있게 합니다.
            if (wasSelected) {
                _state.update { it.copy(selectedId = null) }
                newNote()
            }
            reload()
            _state.update { it.copy(message = "메모를 삭제했습니다.") }
            sync.publish()
            // 위젯에 보이던 메모를 지웠으면 위젯도 바로 새로 그립니다.
            MemoWidgetProvider.refreshAll(getApplication())
        }
    }

    // -- 편집 -------------------------------------------------------------

    fun setTitle(value: String) {
        // 새 메모 상태(아직 ID 없음)에서 바로 글을 쓰면 이때 ID 를 만들어 저장·목록에 올립니다.
        ensureEditingId()
        _state.update { it.copy(title = value) }
        scheduleSave()
    }

    fun setContent(value: String) {
        ensureEditingId()
        _state.update { it.copy(content = value) }
        scheduleSave()
    }

    /**
     * 지금 편집 중인 메모의 ID. 앱을 처음 열었거나 새 메모를 연 직후처럼 ID 가 비어 있으면
     * 바로 새 UUID 를 만들어 둡니다. 그래야 `+` 를 누르지 않고 글을 써도 저장됩니다.
     */
    private fun ensureEditingId(): String {
        _state.value.selectedId?.let { return it }
        val id = UUID.randomUUID().toString()
        _state.update { it.copy(selectedId = id) }
        return id
    }

    /** 글/손글씨 전환. 손글씨로 넘어가면 키보드를 닫습니다. */
    fun setEditorMode(mode: EditorMode) {
        _state.update { it.copy(editorMode = mode, selectedStrokes = emptySet()) }
    }

    /** 다른 곳(근거리 수신 서비스 등)에서 저장된 메모를 목록에 반영합니다. */
    fun reloadNotes() {
        reload()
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

    /** 지금 상태를 메모로 저장합니다(제목·본문·손글씨·사진·잠금). */
    private fun persist() {
        viewModelScope.launch { persistNow() }
    }

    /** 저장이 끝날 때까지 기다리는 저장. 잠금·요약처럼 저장 순서가 중요한 곳에서 씁니다. */
    private suspend fun persistNow() {
        saveJob?.cancel()
        saveJob = null
        // 첫 진입·새 메모 상태에서도 저장이 건너뛰지 않게 ID 를 먼저 확보합니다.
        val id = ensureEditingId()
        val current = _state.value
        val inkJson = if (current.strokes.isEmpty()) "" else Ink.encode(current.strokes)
        // 첫 사진은 예전 버전과 호환되는 image 칸에, 나머지 사진·동영상은 media 칸에 둡니다.
        val (imageField, mediaJson) = Media.fieldsOf(current.attachments)
        // 본문 안에 넣은 첨부는 글자 위치와 함께 blocks 칸에 둡니다.
        val blocksJson = Blocks.encode(current.blocks)
        val imageText = if (imageField.isBlank()) "" else current.imageText
        if (current.title.isBlank() && current.content.isBlank() && inkJson.isBlank() &&
            current.ocrText.isBlank() && imageField.isBlank() && mediaJson.isBlank() &&
            blocksJson.isBlank() && !current.editingSaved
        ) {
            return
        }

        val note = Note(
            id = id,
            title = current.title,
            content = current.content,
            ink = inkJson,
            ocrText = current.ocrText,
            image = imageField,
            imageText = imageText,
            media = mediaJson,
            blocks = blocksJson,
            locked = current.locked,
            pinHash = current.pinHash,
            updatedAt = System.currentTimeMillis(),
        )
        _state.update { it.copy(savedAt = note.updatedAt) }
        withContext(Dispatchers.IO) { store.upsert(note) }
        val list = withContext(Dispatchers.IO) { store.loadVisible() }
        _state.update { it.copy(notes = list) }
        sync.publish()
        refreshWidgetSoon()
    }

    // -- 손글씨 -----------------------------------------------------------

    fun setInkTool(tool: InkTool) = _state.update {
        it.copy(
            inkTool = tool,
            inkColor = when (tool) {
                InkTool.HIGHLIGHTER -> Ink.HIGHLIGHTER_COLOR
                else -> if (it.inkColor == Ink.HIGHLIGHTER_COLOR) Ink.DEFAULT_COLOR else it.inkColor
            },
            inkWidth = when (tool) {
                InkTool.HIGHLIGHTER -> Ink.HIGHLIGHTER_WIDTH_DP
                InkTool.PEN -> if (it.inkWidth > 8f) Ink.DEFAULT_WIDTH_DP else it.inkWidth
                else -> it.inkWidth
            },
        )
    }

    fun setInkColor(color: Int) = _state.update { it.copy(inkColor = color) }

    fun setInkWidth(width: Float) = _state.update { it.copy(inkWidth = width) }

    /** 획 하나를 그었을 때. */
    fun addStroke(stroke: InkStroke) {
        if (!stroke.isDrawable) return
        ensureEditingId()
        _state.update { it.copy(strokes = it.strokes + stroke, selectedStrokes = emptySet()) }
        persist()
        scheduleInkOcr()
    }

    /** 지우개가 지운 획들. */
    fun eraseStrokes(indices: Set<Int>) {
        if (indices.isEmpty()) return
        _state.update { current ->
            current.copy(
                strokes = current.strokes.filterIndexed { index, _ -> index !in indices },
                selectedStrokes = emptySet(),
            )
        }
        persist()
        scheduleInkOcr()
    }

    fun undoStroke() {
        _state.update { it.copy(strokes = it.strokes.dropLast(1), selectedStrokes = emptySet()) }
        persist()
        scheduleInkOcr()
    }

    fun clearInk() {
        _state.update { it.copy(strokes = emptyList(), selectedStrokes = emptySet(), ocrText = "") }
        persist()
    }

    /** 올가미로 감싼 획을 고릅니다. */
    fun selectWithLasso(points: List<com.jinisoft.jinimemo.data.InkPoint>) {
        val picked = Ink.selected(_state.value.strokes, points)
        _state.update { it.copy(selectedStrokes = picked) }
        if (picked.isEmpty()) {
            _state.update { it.copy(message = "올가미 안에 손글씨가 없습니다.") }
        }
    }

    fun clearSelection() = _state.update { it.copy(selectedStrokes = emptySet()) }

    /** 고른 손글씨를 글자로 바꿉니다(수동 실행: 결과 창을 띄웁니다). */
    fun convertSelection() {
        val current = _state.value
        val strokes = current.selectedStrokes.sorted().mapNotNull { current.strokes.getOrNull(it) }
        if (strokes.isEmpty()) {
            _state.update { it.copy(message = "먼저 올가미로 손글씨를 골라 주세요.") }
            return
        }
        recognizeInk(strokes, showDialog = true)
    }

    /** 손글씨 전체를 글자로 읽습니다(수동 실행). */
    fun readAllHandwriting() {
        val strokes = _state.value.strokes
        if (strokes.isEmpty()) {
            _state.update { it.copy(message = "손글씨가 없습니다.") }
            return
        }
        recognizeInk(strokes, showDialog = true)
    }

    private fun scheduleInkOcr() {
        inkOcrJob?.cancel()
        inkOcrJob = viewModelScope.launch {
            delay(INK_OCR_DELAY_MS)
            val current = _state.value
            if (current.strokes.isEmpty() || current.currentLocked) return@launch
            if (current.selectedId == null) return@launch
            recognizeInk(current.strokes, showDialog = false)
        }
    }

    /** 고른 손글씨를 AI 로 글자로 바꿉니다. 설정에 따라 Gemini 또는 폰 안 ML Kit 을 씁니다. */
    private fun recognizeInk(strokes: List<InkStroke>, showDialog: Boolean) {
        val current = _state.value
        val noteId = current.selectedId ?: return
        if (showDialog) {
            _state.update { it.copy(ocrDialog = OcrDialog(noteId = noteId, loading = true)) }
        } else {
            _state.update { it.copy(busyLabel = "손글씨를 글자로 읽는 중…") }
        }
        viewModelScope.launch {
            // 진행 표시는 무슨 일이 있어도(시간 초과·예외·취소) withBusy 의 finally 에서 지웁니다.
            val result = _state.withBusy(if (showDialog) null else "손글씨를 글자로 읽는 중…") {
                try {
                    // '외부 인터넷 연결 허용'이 꺼져 있으면 제미나이 대신 폰 안 ML Kit 으로 읽습니다.
                    val useGemini = current.aiModel == AiModel.GEMINI && settings.geminiReady &&
                        NetworkGate.isAllowed
                    if (useGemini) {
                        val bitmap = withContext(Dispatchers.Default) { InkImage.render(strokes) }
                        if (bitmap == null) {
                            AiAnswer(null, "손글씨 그림을 만들지 못했습니다.")
                        } else {
                            val png = InkImage.toPng(bitmap)
                            val answer = GeminiClient.readInk(settings.activeGeminiKey, png)
                            AiAnswer(answer.text, answer.error)
                        }
                    } else {
                        val answer = OfflineText.readHandwriting(getApplication(), strokes) { status ->
                            // 모델을 내려받는 동안의 안내는 화면에 그대로 보여 줍니다.
                            if (!showDialog) _state.update { it.copy(busyLabel = status) }
                        }
                        AiAnswer(answer.text, answer.error)
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AiAnswer(null, "손글씨를 읽지 못했습니다: ${e.message ?: e.javaClass.simpleName}")
                }
            }

            val text = result.text
            if (!text.isNullOrBlank()) {
                if (_state.value.selectedId == noteId) {
                    _state.update { it.copy(ocrText = mergeOcr(it.ocrText, text)) }
                    persist()
                } else {
                    updateNote(noteId) { note -> note.copy(ocrText = mergeOcr(note.ocrText, text)) }
                }
            }
            if (showDialog) {
                _state.update {
                    it.copy(
                        ocrDialog = OcrDialog(
                            noteId = noteId,
                            loading = false,
                            text = text,
                            error = if (text.isNullOrBlank()) result.error else null,
                        )
                    )
                }
            } else if (text.isNullOrBlank() && result.error != null) {
                // 자동 인식 실패는 조용히 넘어갑니다(글씨를 다 쓰기 전일 수 있음).
            }
        }
    }

    private fun mergeOcr(existing: String, added: String): String {
        val old = existing.trim()
        val new = added.trim()
        if (new.isEmpty()) return old
        if (old.isEmpty()) return new
        if (old.contains(new)) return old
        if (new.contains(old)) return new
        return old + "\n" + new
    }

    // -- 사진·동영상 --------------------------------------------------------

    /**
     * 고른 사진·동영상 여러 개를 한 번에 붙입니다(사진·비디오 단추).
     * 삽입 메뉴에서 골랐으면([pendingInsertAt]) 본문 그 자리에 넣고,
     * 아니면 예전처럼 메모 위 사진 줄에 붙입니다.
     */
    fun attachMedia(uris: List<Uri>) {
        if (uris.isEmpty()) return
        if (pendingInsertAt != null) {
            insertInlineMedia(uris)
            return
        }
        if (_state.value.selectedId == null) newNote()
        val room = (Media.MAX_ITEMS - _state.value.attachments.size).coerceAtLeast(0)
        if (room == 0) {
            _state.update {
                it.copy(message = "첨부는 메모 하나에 ${Media.MAX_ITEMS}개까지 붙일 수 있습니다.")
            }
            return
        }
        val picked = uris.take(room)
        viewModelScope.launch {
            _state.update { it.copy(busyLabel = "사진·비디오를 준비하는 중…") }
            val results = withContext(Dispatchers.IO) {
                picked.map { uri -> AttachmentStore.import(getApplication(), uri) }
            }
            val added = results.mapNotNull { it.item }
            val error = results.firstNotNullOfOrNull { it.error }
            if (added.isEmpty()) {
                _state.update {
                    it.copy(busyLabel = null, message = error ?: "사진이나 동영상을 붙이지 못했습니다.")
                }
                return@launch
            }
            _state.update { it.copy(attachments = it.attachments + added, busyLabel = null) }
            persist()

            val skipped = picked.size - added.size
            _state.update {
                it.copy(
                    message = when {
                        error != null -> error
                        skipped > 0 -> "${added.size}개를 붙였어요. 첨부는 ${Media.MAX_ITEMS}개까지입니다."
                        else -> "사진·비디오 ${added.size}개를 붙였습니다."
                    }
                )
            }

            // 사진이 처음 붙었으면 그 사진 속 글자를 읽어 검색과 AI 요약에 쓰이게 합니다.
            val firstPhoto = added.firstOrNull { it.isPhoto }
            if (firstPhoto != null && _state.value.imageText.isBlank()) readPhotoText(firstPhoto)
        }
    }

    /** 붙인 사진 속 글자를 읽어 [NotesUiState.imageText] 에 담습니다. */
    private fun readPhotoText(item: MediaItem) {
        viewModelScope.launch {
            val answer = _state.withBusy("사진 속 글자를 읽는 중…") {
                try {
                    val bitmap = withContext(Dispatchers.Default) { AttachmentStore.bitmapOf(item) }
                    if (bitmap == null) {
                        AiAnswer(null, null)
                    } else if (_state.value.aiModel == AiModel.GEMINI && settings.geminiReady && NetworkGate.isAllowed) {
                        val result = GeminiClient.readImage(settings.activeGeminiKey, ImageStore.toPng(bitmap))
                        AiAnswer(result.text, result.error)
                    } else {
                        val result = OfflineText.readImage(bitmap)
                        AiAnswer(result.text, result.error)
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AiAnswer(null, null)
                }
            }
            _state.update { it.copy(imageText = answer.text.orEmpty()) }
            persist()
        }
    }

    /** 첨부 하나를 지웁니다(동영상이면 폰 안 파일도 함께 정리). */
    fun removeAttachment(index: Int) {
        val item = _state.value.attachments.getOrNull(index) ?: return
        viewModelScope.launch {
            withContext(Dispatchers.IO) { AttachmentStore.deleteVideo(getApplication(), item) }
            _state.update { current ->
                val rest = current.attachments.filterIndexed { position, _ -> position != index }
                current.copy(
                    attachments = rest,
                    // 사진이 하나도 남지 않았으면 사진에서 읽은 글자도 지웁니다.
                    imageText = if (rest.any { it.isPhoto }) current.imageText else "",
                )
            }
            persist()
            _state.update { it.copy(message = "첨부를 지웠습니다.") }
        }
    }

    // -- 본문 안에 넣은 첨부 (v1.1.6) ---------------------------------------

    /** 본문 글자 토막이 바뀌면 본문과 첨부 위치를 함께 저장합니다. */
    fun setBody(content: String, blocks: List<BlockItem>) {
        ensureEditingId()
        _state.update { it.copy(content = content, blocks = blocks) }
        scheduleSave()
    }

    /** 커서 위치를 기억해 둡니다(삽입 메뉴가 이 자리에 넣습니다). */
    fun setBodyCursor(offset: Int) {
        if (_state.value.cursorAt != offset) _state.update { it.copy(cursorAt = offset) }
    }

    /** 삽입 메뉴를 열기 직전: 지금 커서 자리를 기억합니다. */
    fun beginInlineInsert() {
        pendingInsertAt = _state.value.cursorAt.coerceIn(0, _state.value.content.length)
    }

    /** 사진·파일 고르기를 취소했을 때. */
    fun cancelInlineInsert() {
        pendingInsertAt = null
    }

    /** 넣을 자리(삽입 메뉴로 고른 자리, 없으면 지금 커서 자리). */
    private fun insertPoint(): Int =
        (pendingInsertAt ?: _state.value.cursorAt).coerceIn(0, _state.value.content.length)

    /** 본문 [at] 자리에 첨부를 넣고 저장합니다. */
    private fun insertBlocksAt(at: Int, items: List<BlockItem>) {
        if (items.isEmpty()) return
        val current = _state.value
        val (content, blocks) = Blocks.insert(current.content, current.blocks, at, items)
        _state.update { it.copy(content = content, blocks = blocks, cursorAt = at) }
        persist()
    }

    /** 삽입 메뉴에서 고른 사진·동영상을 본문 그 자리에 넣습니다. */
    private fun insertInlineMedia(uris: List<Uri>) {
        val at = insertPoint()
        viewModelScope.launch {
            _state.update { it.copy(busyLabel = "사진·비디오를 준비하는 중…") }
            val room = (Blocks.MAX_ITEMS - _state.value.blocks.size).coerceAtLeast(0)
            val picked = uris.take(room)
            val results = withContext(Dispatchers.IO) {
                picked.map { uri -> BlockStore.importMedia(getApplication(), uri) }
            }
            val added = results.mapNotNull { it.item }
            val error = results.firstNotNullOfOrNull { it.error }
            pendingInsertAt = null
            _state.update { it.copy(busyLabel = null) }
            if (added.isEmpty()) {
                _state.update { it.copy(message = error ?: "사진이나 동영상을 넣지 못했습니다.") }
                return@launch
            }
            insertBlocksAt(at, added)
            _state.update {
                it.copy(
                    message = when {
                        error != null -> error
                        uris.size > added.size -> "${added.size}개를 넣었어요. 본문에는 ${Blocks.MAX_ITEMS}개까지 넣을 수 있습니다."
                        else -> "본문에 ${added.size}개를 넣었습니다."
                    }
                )
            }
        }
    }

    /** 삽입 메뉴에서 고른 문서·파일을 본문 그 자리에 넣습니다. */
    fun attachDocuments(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val at = insertPoint()
        viewModelScope.launch {
            _state.update { it.copy(busyLabel = "파일을 넣는 중…") }
            val room = (Blocks.MAX_ITEMS - _state.value.blocks.size).coerceAtLeast(0)
            val picked = uris.take(room)
            val results = withContext(Dispatchers.IO) {
                picked.map { uri -> BlockStore.importDocument(getApplication(), uri) }
            }
            val added = results.mapNotNull { it.item }
            val error = results.firstNotNullOfOrNull { it.error }
            pendingInsertAt = null
            _state.update { it.copy(busyLabel = null) }
            if (added.isEmpty()) {
                _state.update { it.copy(message = error ?: "파일을 넣지 못했습니다.") }
                return@launch
            }
            insertBlocksAt(at, added)
            _state.update {
                it.copy(
                    message = when {
                        error != null -> error
                        else -> "첨부파일 ${added.size}개를 본문에 넣었습니다."
                    }
                )
            }
        }
    }

    /** 본문에서 첨부를 지웁니다(음성·동영상·파일은 폰 안 파일도 함께 정리). */
    fun removeBlock(item: BlockItem) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { BlockStore.delete(getApplication(), item) }
            if (AudioPlayer.isActive(item.id)) AudioPlayer.stop()
            _state.update { it.copy(blocks = Blocks.remove(it.blocks, item.id)) }
            persist()
            _state.update { it.copy(message = "본문에서 지웠습니다.") }
        }
    }

    /** 본문에 넣은 음성 메모를 그 자리에서 재생/멈춤. */
    fun toggleBlockAudio(item: BlockItem) {
        val file = BlockStore.fileOf(getApplication(), item)
        if (file == null) {
            _state.update { it.copy(message = "음성 파일을 찾지 못했습니다.") }
            return
        }
        if (!AudioPlayer.toggle(item.id, file)) {
            _state.update { it.copy(message = "음성 메모를 재생하지 못했습니다.") }
        }
    }

    /** 삽입 메뉴의 `🎤 음성 메모` — 지금 자리에서 바로 녹음을 시작합니다. */
    fun startVoiceRecording() {
        if (_state.value.recording) return
        val at = insertPoint()
        val created = VoiceRecorder(getApplication())
        if (created.start() == null) {
            pendingInsertAt = null
            _state.update {
                it.copy(message = "녹음을 시작하지 못했습니다. 마이크를 쓰는 다른 앱을 닫고 다시 해 보세요.")
            }
            return
        }
        AudioPlayer.stop()
        recorder = created
        pendingInsertAt = at
        _state.update {
            it.copy(
                recording = true,
                recordingStartedAt = System.currentTimeMillis(),
                cursorAt = at,
            )
        }
    }

    /** 녹음을 끝내고 그 자리에 음성 메모를 넣습니다. */
    fun stopVoiceRecording() {
        val current = recorder ?: return
        recorder = null
        val result = current.stop()
        _state.update { it.copy(recording = false) }
        if (result == null) {
            pendingInsertAt = null
            _state.update { it.copy(message = "녹음을 저장하지 못했습니다.") }
            return
        }
        val (file, duration) = result
        if (duration < 600L) {
            file.delete()
            pendingInsertAt = null
            _state.update { it.copy(message = "녹음이 너무 짧아 넣지 않았습니다.") }
            return
        }
        val item = current.itemOf(file, duration)
        insertBlocksAt(insertPoint(), listOf(item))
        pendingInsertAt = null
        _state.update { it.copy(message = "음성 메모를 본문에 넣었습니다.") }
        // 음성 블록 **바로 다음 칸**에 받아쓴 글자를 채우고 커서를 그 아래로 옮깁니다.
        transcribeVoiceBlock(itemId = item.id, file = file)
    }

    /**
     * 음성 메모를 시스템 기본 언어로 받아씁니다.
     *
     * 1. 안드로이드 13 이상: 녹음 파일을 PCM 으로 풀어 `SpeechRecognizer` 에 넣습니다(마이크를 다시 열지 않음).
     * 2. 안드로이드 12 이하이거나 1이 실패했고 제미나이 키가 있으면: 녹음 파일(m4a)을 제미나이로 보냅니다.
     * 3. 둘 다 안 되면 녹음만 남기고 안내를 보여 줍니다.
     */
    private fun transcribeVoiceBlock(itemId: String, file: File) {
        viewModelScope.launch {
            if (NetworkGate.isBlocked) {
                // 외부 인터넷 연결이 꺼져 있으면 음성 인식 서비스를 부르지 않습니다(녹음은 본문에 그대로).
                _state.update {
                    it.copy(
                        transcribingId = null,
                        busyLabel = null,
                        message = NetworkGate.blockedMessage("음성 받아쓰기") + " 녹음은 본문에 넣었습니다.",
                    )
                }
                return@launch
            }
            _state.update { it.copy(transcribingId = itemId, busyLabel = "음성 메모를 받아쓰는 중…") }
            val locale = Locale.getDefault()
            var text: String? = null
            var error: String? = null

            // 긴 녹음은 7초 조각으로 나눠 받아씁니다. 지금 몇 조각째인지 화면에 보여 줍니다.
            val local = AudioTranscriber.transcribe(getApplication(), file, locale) { done, total ->
                if (total > 1) {
                    _state.update {
                        it.copy(busyLabel = "음성 메모를 받아쓰는 중… ($done/$total)")
                    }
                }
            }
            text = local.text
            error = local.error

            // 녹음 파일을 클라우드로 보내는 일이라, 사용자가 제미나이 API 모델을 골라 둔 경우에만 대신 받아씁니다.
            if (text.isNullOrBlank() && _state.value.aiModel == AiModel.GEMINI && settings.geminiReady &&
                NetworkGate.isAllowed
            ) {
                val bytes = withContext(Dispatchers.IO) { runCatching { file.readBytes() }.getOrNull() }
                if (bytes != null) {
                    if (bytes.size > GeminiClient.MAX_AUDIO_BYTES) {
                        error = error ?: "녹음이 너무 길어 글로 바꾸지 못했습니다."
                    } else {
                        val answer = GeminiClient.transcribeAudio(
                            apiKey = settings.activeGeminiKey,
                            audio = bytes,
                            mime = "audio/mp4",
                            languageTag = locale.toLanguageTag(),
                        )
                        if (!answer.text.isNullOrBlank()) {
                            text = answer.text
                            error = null
                        } else if (error == null) {
                            error = answer.error
                        }
                    }
                }
            }

            _state.update { it.copy(transcribingId = null, busyLabel = null) }
            val spoken = text
            if (spoken.isNullOrBlank()) {
                _state.update {
                    it.copy(message = error ?: "음성 메모는 넣었지만 받아쓰지는 못했습니다.")
                }
                return@launch
            }
            insertTranscript(itemId, spoken)
            _state.update {
                it.copy(message = "음성 메모를 넣고 받아쓴 글자를 다음 칸에 채웠습니다.")
            }
        }
    }

    /** 받아쓴 글자를 음성 블록 바로 다음 칸에 넣고, 커서를 그 아래 새 칸으로 옮깁니다. */
    private fun insertTranscript(itemId: String, text: String) {
        val current = _state.value
        val block = current.blocks.firstOrNull { it.id == itemId } ?: return
        val result = Transcript.afterBlock(current.content, current.blocks, block, text)
        _state.update {
            it.copy(
                content = result.content,
                blocks = result.blocks,
                cursorAt = result.cursor,
                cursorFocus = CursorFocus(token = ++cursorToken, offset = result.cursor),
            )
        }
        persist()
    }

    /** 녹음을 버립니다. */
    fun cancelVoiceRecording() {
        recorder?.cancel()
        recorder = null
        pendingInsertAt = null
        _state.update { it.copy(recording = false) }
    }

    /** 마이크 권한을 거절했을 때. */
    fun voicePermissionDenied() {
        pendingInsertAt = null
        _state.update { it.copy(message = "마이크 권한을 허용해야 음성 메모를 녹음할 수 있습니다.") }
    }

    // -- 홈 화면 위젯 ------------------------------------------------------

    /** 위젯에 고정해 보여 줄 메모를 정합니다(null 이면 가장 최근 메모를 보여 줌). */
    fun setWidgetNote(noteId: String?) {
        val id = noteId?.takeIf { it.isNotBlank() } ?: ""
        settings = settings.copy(widgetNoteId = id)
        settingsStore.save(settings)
        _state.update {
            it.copy(
                widgetNoteId = id,
                message = if (id.isBlank()) "위젯에 고정한 메모를 풀었습니다." else "이 메모를 홈 화면 위젯에 고정했습니다.",
            )
        }
        MemoWidgetProvider.refreshAll(getApplication())
    }

    /** 위젯에서 누른 메모를 엽니다(메모 목록을 아직 못 읽었으면 다 읽은 뒤에 엽니다). */
    fun requestOpenNote(id: String) {
        pendingOpenId = id
        _state.update { it.copy(openEditorSignal = it.openEditorSignal + 1) }
        tryOpenPending()
    }

    /** 위젯의 `+ 새 메모` 로 바로 새 메모를 씁니다. */
    fun requestNewNote() {
        newNote()
        _state.update { it.copy(openEditorSignal = it.openEditorSignal + 1) }
    }

    private fun tryOpenPending() {
        val id = pendingOpenId ?: return
        val note = _state.value.notes.firstOrNull { it.id == id } ?: return
        pendingOpenId = null
        selectNote(note.id)
    }

    /** 글자를 칠 때마다 위젯을 다시 그리면 무거우니 잠깐 모아서 한 번만 새로 그립니다. */
    private fun refreshWidgetSoon() {
        widgetRefreshJob?.cancel()
        widgetRefreshJob = viewModelScope.launch {
            delay(WIDGET_REFRESH_DELAY_MS)
            MemoWidgetProvider.refreshAll(getApplication())
        }
    }

    // -- 잠금 -------------------------------------------------------------

    fun requestLock(noteId: String) {
        val note = _state.value.notes.firstOrNull { it.id == noteId } ?: return
        if (note.isLocked) {
            requestUnlock(noteId)
            return
        }
        _state.update {
            it.copy(pinPrompt = PinPrompt(noteId = noteId, mode = PinMode.LOCK, title = NoteText.displayTitle(note)))
        }
    }

    fun requestUnlock(noteId: String) {
        val note = _state.value.notes.firstOrNull { it.id == noteId } ?: return
        _state.update {
            it.copy(pinPrompt = PinPrompt(noteId = noteId, mode = PinMode.UNLOCK, title = NoteText.displayTitle(note)))
        }
    }

    fun closePinPrompt() = _state.update { it.copy(pinPrompt = null) }

    /** 잠금 설정. PIN 을 두 번 받아 확인한 뒤 저장합니다. */
    fun confirmLock(pin: String, confirm: String) {
        val prompt = _state.value.pinPrompt ?: return
        val problem = when {
            !Pin.isValid(pin) -> "암호는 4~8자리 숫자로 정해 주세요."
            pin != confirm -> "두 번 넣은 암호가 다릅니다."
            else -> null
        }
        if (problem != null) {
            _state.update { it.copy(pinPrompt = prompt.copy(error = problem)) }
            return
        }
        val hash = Pin.create(pin)
        viewModelScope.launch {
            val wasSelected = prompt.noteId == _state.value.selectedId
            if (wasSelected) persistNow()
            updateNote(prompt.noteId) { it.copy(locked = true, pinHash = hash) }
            // 잠근 메모는 '이번에 푼 메모'에서 뺍니다. 넣어 두면 다시 눌렀을 때 암호를 묻지 않습니다.
            _state.update { s ->
                s.copy(
                    pinPrompt = null,
                    unlockedIds = s.unlockedAfterLock(prompt.noteId),
                    locked = if (wasSelected) true else s.locked,
                    pinHash = if (wasSelected) hash else s.pinHash,
                )
            }
            if (wasSelected) {
                // 잠그자마자 내용이 그대로 보이지 않도록 편집 화면을 비우고 새 메모로 넘어갑니다.
                _state.update { it.copy(selectedId = null) }
                newNote()
            }
            _state.update { it.copy(message = "메모를 암호로 잠갔습니다. 다시 열려면 암호가 필요합니다.") }
            MemoWidgetProvider.refreshAll(getApplication())
        }
    }

    /** 잠금 해제(암호 확인 후 잠금을 없앱니다). */
    fun confirmRemoveLock(pin: String) {
        val prompt = _state.value.pinPrompt ?: return
        val note = _state.value.notes.firstOrNull { it.id == prompt.noteId }
        if (note == null || !Pin.verify(pin, note.pinHash)) {
            _state.update { it.copy(pinPrompt = prompt.copy(error = "암호가 맞지 않습니다.")) }
            return
        }
        viewModelScope.launch {
            if (prompt.noteId == _state.value.selectedId) persistNow()
            updateNote(prompt.noteId) { it.copy(locked = false, pinHash = "") }
            _state.update { s ->
                s.copy(
                    pinPrompt = null,
                    unlockedIds = s.unlockedIds - prompt.noteId,
                    locked = if (s.selectedId == prompt.noteId) false else s.locked,
                    pinHash = if (s.selectedId == prompt.noteId) "" else s.pinHash,
                    message = "메모 잠금을 풀었습니다.",
                )
            }
            MemoWidgetProvider.refreshAll(getApplication())
        }
    }

    /** 잠긴 메모를 열 때 암호 확인. */
    fun confirmOpen(pin: String) {
        val prompt = _state.value.pinPrompt ?: return
        val note = _state.value.notes.firstOrNull { it.id == prompt.noteId } ?: return
        if (!Pin.verify(pin, note.pinHash)) {
            _state.update { it.copy(pinPrompt = prompt.copy(error = "암호가 맞지 않습니다.")) }
            return
        }
        _state.update {
            it.copy(
                pinPrompt = null,
                unlockedIds = it.unlockedIds + prompt.noteId,
                panelOpen = false,
            )
        }
        applyNote(note)
    }

    // -- 일정 등록 ---------------------------------------------------------

    private fun engineLabel(plan: AiRouting.Plan): String = when (plan.engine) {
        AiRouting.Engine.GEMINI -> "제미나이 API (${GeminiClient.MODEL})"
        AiRouting.Engine.BASIC -> "기본 날짜·시간 파서"
    }

    private fun targetNameOf(target: ScheduleTarget): String = when (target) {
        ScheduleTarget.GOOGLE -> "구글 캘린더(내 기본 캘린더)"
        ScheduleTarget.PHONE -> "폰 기본 캘린더"
    }

    /**
     * 목록에서 꾹 눌러 '일정 등록'.
     * 설정의 AI 모델로 본문에서 제목·시작·끝·설명을 뽑아 확인 팝업을 띄웁니다. 넣는 것은 '등록'을 누른 뒤입니다.
     */
    fun requestSchedule(noteId: String) {
        val note = _state.value.notes.firstOrNull { it.id == noteId } ?: return
        if (_state.value.requiresPin(note)) {
            _state.update {
                it.copy(
                    pinPrompt = PinPrompt(noteId = noteId, mode = PinMode.OPEN, title = NoteText.displayTitle(note)),
                    message = "잠긴 메모입니다. 암호를 풀면 일정으로 만들 수 있습니다.",
                )
            }
            return
        }
        if (noteId == _state.value.selectedId) flush()

        val plan = AiRouting.plan(
            model = _state.value.aiModel,
            geminiKey = settings.activeGeminiKey,
            online = NetworkGate.isAllowed,
        )
        val target = if (_state.value.accountEmail != null) ScheduleTarget.GOOGLE else ScheduleTarget.PHONE
        _state.update {
            it.copy(
                schedule = ScheduleDialog(
                    noteId = noteId,
                    loading = true,
                    engine = engineLabel(plan),
                    target = target,
                    targetName = targetNameOf(target),
                )
            )
        }
        viewModelScope.launch {
            if (noteId == _state.value.selectedId) persistNow()
            val fresh = withContext(Dispatchers.IO) { store.find(noteId) } ?: note
            val source = listOf(fresh.content, fresh.ocrText, fresh.imageText)
                .filter { it.isNotBlank() }
                .joinToString("\n")
                .trim()
            if (source.isBlank()) {
                _state.update {
                    it.copy(schedule = null, message = "일정으로 만들 글이 없습니다. 본문을 먼저 써 주세요.")
                }
                return@launch
            }
            val now = ZonedDateTime.now(zone)
            var engineNote: String? = null
            val fallback = plan.engine != AiRouting.Engine.BASIC
            val draft: EventDraft = when {
                !plan.ready -> {
                    engineNote = plan.problem
                    EventParser.parse(source, now)
                }
                plan.engine == AiRouting.Engine.GEMINI -> {
                    val answer = GeminiClient.extractEvent(settings.activeGeminiKey, EventJson.geminiPrompt(source, now))
                    val text = answer.text
                    if (text.isNullOrBlank()) {
                        engineNote = (answer.error ?: "제미나이 답이 비었습니다.") + " 기본 파서로 뽑았습니다."
                        EventParser.parse(source, now)
                    } else {
                        val (parsed, used) = EventJson.toDraft(text, source, now)
                        if (!used) engineNote = "제미나이 답을 읽지 못해 기본 파서로 뽑았습니다."
                        parsed
                    }
                }
                else -> EventParser.parse(source, now)
            }
            if (fallback && draft.title.isBlank()) {
                engineNote = engineNote ?: "제목을 찾지 못했습니다. 직접 넣어 주세요."
            }

            val hint = buildList {
                if (!draft.dateFound) add("본문에서 날짜를 찾지 못해 내일로 잡았습니다. 직접 골라 주세요.")
                if (!draft.timeFound) add("본문에서 시간을 찾지 못해 오전 9시로 잡았습니다.")
                engineNote?.let { add(it) }
            }.joinToString(" ")

            val title = draft.title.trim().ifBlank {
                NoteText.displayTitle(fresh).takeUnless { it == NoteText.UNTITLED }.orEmpty()
            }
            _state.update { current ->
                current.copy(
                    schedule = current.schedule?.copy(
                        loading = false,
                        title = title,
                        start = toMillis(draft.start),
                        end = toMillis(draft.end),
                        description = draft.description,
                        target = if (current.accountEmail != null) ScheduleTarget.GOOGLE else ScheduleTarget.PHONE,
                        targetName = targetNameOf(if (current.accountEmail != null) ScheduleTarget.GOOGLE else ScheduleTarget.PHONE),
                        hint = hint.takeIf { it.isNotBlank() },
                    )
                )
            }
        }
    }

    fun updateScheduleTitle(value: String) = _state.update { current ->
        current.copy(schedule = current.schedule?.copy(title = value, error = null))
    }

    fun updateScheduleStart(millis: Long) = _state.update { current ->
        val dialog = current.schedule ?: return@update current
        val duration = (dialog.end - dialog.start).coerceAtLeast(30 * 60 * 1000L)
        current.copy(schedule = dialog.copy(start = millis, end = millis + duration, error = null))
    }

    fun updateScheduleEnd(millis: Long) = _state.update { current ->
        current.copy(schedule = current.schedule?.copy(end = millis, error = null))
    }

    fun updateScheduleDescription(value: String) = _state.update { current ->
        current.copy(schedule = current.schedule?.copy(description = value))
    }

    fun closeSchedule() = _state.update { it.copy(schedule = null) }

    /** 확인 팝업의 '등록'. 구글이면 구글 캘린더 API, 아니면 폰 캘린더에 넣습니다. */
    fun registerSchedule() {
        val dialog = _state.value.schedule ?: return
        if (dialog.loading || dialog.saving || dialog.done) return
        if (dialog.title.isBlank()) {
            _state.update { it.copy(schedule = dialog.copy(error = "일정 제목을 넣어 주세요.")) }
            return
        }
        if (dialog.end <= dialog.start) {
            _state.update { it.copy(schedule = dialog.copy(error = "끝 시간이 시작보다 빠릅니다. 시간을 다시 골라 주세요.")) }
            return
        }
        if (dialog.target == ScheduleTarget.PHONE && !PhoneCalendar.hasPermission(getApplication())) {
            _state.update { it.copy(schedule = dialog.copy(error = null), calendarPermissionPending = true) }
            return
        }
        _state.update { it.copy(schedule = dialog.copy(saving = true, error = null, canFallback = false)) }
        viewModelScope.launch {
            val event = EventDraft(
                title = dialog.title.trim(),
                start = toLocal(dialog.start),
                end = toLocal(dialog.end),
                description = dialog.description.trim(),
            )
            if (dialog.target == ScheduleTarget.GOOGLE) {
                if (NetworkGate.isBlocked) {
                    _state.update {
                        it.copy(
                            schedule = it.schedule?.copy(
                                saving = false,
                                error = NetworkGate.blockedMessage("구글 캘린더 등록"),
                                canFallback = true,
                            ),
                        )
                    }
                    return@launch
                }
                try {
                    val client = GoogleCalendarClient(
                        tokenProvider = { force -> googleAuth.calendarToken(force) },
                    )
                    // v1.1.9: 화면(메인) 스레드에서 네트워크를 부르지 않도록 IO 스레드로 분리합니다.
                    withContext(Dispatchers.IO) { client.createEvent(event, zone) }
                    finishSchedule("구글 캘린더에 일정을 등록했습니다.")
                } catch (consent: CalendarConsentRequired) {
                    _state.update {
                        it.copy(
                            pendingConsent = consent.intentSender,
                            consentPurpose = ConsentPurpose.CALENDAR,
                            schedule = it.schedule?.copy(
                                saving = false,
                                error = "구글 캘린더 접근을 허용하면 이 일정을 등록합니다.",
                            ),
                        )
                    }
                } catch (e: CalendarApiException) {
                    _state.update {
                        it.copy(
                            schedule = it.schedule?.copy(
                                saving = false,
                                error = e.message,
                                canFallback = e.code == 403 || e.code == 404,
                            )
                        )
                    }
                } catch (e: Exception) {
                    _state.update {
                        it.copy(
                            schedule = it.schedule?.copy(
                                saving = false,
                                error = "구글 캘린더에 등록하지 못했습니다: ${e.message ?: e.javaClass.simpleName}",
                                canFallback = true,
                            )
                        )
                    }
                }
            } else {
                try {
                    withContext(Dispatchers.IO) { PhoneCalendar.insert(getApplication(), event, zone) }
                    finishSchedule("폰 캘린더에 일정을 등록했습니다.")
                } catch (e: Exception) {
                    _state.update {
                        it.copy(
                            schedule = it.schedule?.copy(
                                saving = false,
                                error = "폰 캘린더에 등록하지 못했습니다: ${e.message ?: e.javaClass.simpleName}",
                            )
                        )
                    }
                }
            }
        }
    }

    /** 구글 캘린더가 막혔을 때 폰 캘린더로 대신 등록합니다. */
    fun usePhoneCalendarFallback() {
        _state.update { current ->
            current.copy(
                schedule = current.schedule?.copy(
                    target = ScheduleTarget.PHONE,
                    targetName = targetNameOf(ScheduleTarget.PHONE),
                    canFallback = false,
                    error = null,
                )
            )
        }
        registerSchedule()
    }

    /** 캘린더 권한 창을 띄우라는 요청을 화면이 가져갔을 때. */
    fun calendarPermissionShown() = _state.update { it.copy(calendarPermissionPending = false) }

    fun onCalendarPermissionResult(granted: Boolean) {
        _state.update { it.copy(calendarPermissionPending = false) }
        if (granted) {
            registerSchedule()
        } else {
            _state.update {
                it.copy(schedule = it.schedule?.copy(error = "캘린더 권한을 허용하지 않아 등록하지 못했습니다."))
            }
        }
    }

    private fun finishSchedule(message: String) {
        _state.update {
            it.copy(
                schedule = it.schedule?.copy(saving = false, done = true, error = null),
                message = message,
            )
        }
    }

    private fun toMillis(time: LocalDateTime): Long = time.atZone(zone).toInstant().toEpochMilli()

    private fun toLocal(millis: Long): LocalDateTime =
        java.time.Instant.ofEpochMilli(millis).atZone(zone).toLocalDateTime()

    // -- AI 요약 -----------------------------------------------------------

    /** 목록에서 꾹 눌러 AI 요약. 결과는 팝업으로 보여 주고, 적용을 누르면 본문이 바뀝니다. */
    fun summarizeNote(noteId: String) {
        val note = _state.value.notes.firstOrNull { it.id == noteId } ?: return
        if (_state.value.requiresPin(note)) {
            _state.update {
                it.copy(
                    pinPrompt = PinPrompt(noteId = noteId, mode = PinMode.OPEN, title = NoteText.displayTitle(note)),
                    message = "잠긴 메모입니다. 암호를 풀면 요약할 수 있습니다.",
                )
            }
            return
        }
        if (noteId == _state.value.selectedId) flush()

        val model = _state.value.aiModel
        // 고른 모델이 지금 실제로 쓸 수 있는지(모델 파일·API 키)를 함께 봅니다.
        // API 키는 내가 넣은 키가 먼저, 비어 있으면 앱에 넣어 둔 기본 키를 씁니다.
        val plan = AiRouting.plan(
            model = model,
            geminiKey = settings.activeGeminiKey,
            online = NetworkGate.isAllowed,
        )
        _state.update {
            it.copy(
                summary = SummaryDialog(
                    noteId = noteId,
                    loading = true,
                    engine = plan.label,
                ),
            )
        }
        viewModelScope.launch {
            if (noteId == _state.value.selectedId) persistNow()
            val fresh = withContext(Dispatchers.IO) { store.find(noteId) }
            val source = listOfNotNull(fresh?.content, fresh?.ocrText, fresh?.imageText)
                .filter { it.isNotBlank() }
                .joinToString("\n")
                .trim()
            if (source.isBlank()) {
                _state.update {
                    it.copy(summary = null, message = "요약할 글이 없습니다. 본문이나 손글씨를 먼저 넣어 주세요.")
                }
                return@launch
            }
            val answer: AiAnswer = aiAnswer(plan, source)
            _state.update { current ->
                current.copy(
                    summary = current.summary?.copy(
                        loading = false,
                        text = answer.text,
                        error = answer.error,
                    )
                )
            }
        }
    }

    fun closeSummary() = _state.update { it.copy(summary = null) }

    // -- AI 본문 내용 정리 (요약과 별개) ---------------------------------------

    /** 목록에서 꾹 눌러 'AI 본문 내용 정리'. 요약보다 긴 글로 본문을 다시 씁니다. */
    fun cleanupNote(noteId: String) {
        val note = _state.value.notes.firstOrNull { it.id == noteId } ?: return
        if (_state.value.requiresPin(note)) {
            _state.update {
                it.copy(
                    pinPrompt = PinPrompt(noteId = noteId, mode = PinMode.OPEN, title = NoteText.displayTitle(note)),
                    message = "잠긴 메모입니다. 암호를 풀면 정리할 수 있습니다.",
                )
            }
            return
        }
        if (noteId == _state.value.selectedId) flush()
        val plan = AiRouting.plan(
            model = _state.value.aiModel,
            geminiKey = settings.activeGeminiKey,
            online = NetworkGate.isAllowed,
        )
        val label = if (plan.engine == AiRouting.Engine.BASIC) "기본 정리 (규칙)" else plan.label
        _state.update {
            it.copy(cleanup = CleanupDialog(noteId = noteId, loading = true, engine = label))
        }
        viewModelScope.launch {
            if (noteId == _state.value.selectedId) persistNow()
            val fresh = withContext(Dispatchers.IO) { store.find(noteId) }
            val source = listOfNotNull(fresh?.content, fresh?.ocrText, fresh?.imageText)
                .filter { it.isNotBlank() }
                .joinToString("\n")
                .trim()
            if (source.isBlank()) {
                _state.update {
                    it.copy(cleanup = null, message = "정리할 글이 없습니다. 본문을 먼저 써 주세요.")
                }
                return@launch
            }
            val answer = aiCleanup(plan, source)
            _state.update { current ->
                current.copy(
                    cleanup = current.cleanup?.copy(
                        loading = false,
                        text = answer.text,
                        error = answer.error,
                    )
                )
            }
        }
    }

    private suspend fun aiCleanup(plan: AiRouting.Plan, text: String): AiAnswer = when {
        !plan.ready -> AiAnswer(null, plan.problem)
        plan.engine == AiRouting.Engine.GEMINI -> {
            val result = GeminiClient.cleanup(settings.activeGeminiKey, text)
            AiAnswer(result.text, result.error)
        }
        // 기본 모드: AI 없이 맞춤법·띄어쓰기·중복 줄·빈 줄만 규칙으로 정리합니다.
        else -> AiAnswer(BasicCleanup.clean(text), null)
    }

    fun closeCleanup() = _state.update { it.copy(cleanup = null) }

    /** 정리한 본문을 메모에 적용합니다. */
    fun applyCleanup() {
        val dialog = _state.value.cleanup ?: return
        val text = dialog.text ?: return
        viewModelScope.launch {
            var shifted = false
            if (dialog.noteId == _state.value.selectedId) {
                shifted = _state.value.blocks.isNotEmpty()
                _state.update { it.copy(content = text) }
                persist()
            } else {
                val existing = withContext(Dispatchers.IO) { store.find(dialog.noteId) }
                shifted = existing?.blocks?.isNotBlank() == true
                updateNote(dialog.noteId) { it.copy(content = text) }
            }
            _state.update {
                it.copy(
                    cleanup = null,
                    message = if (shifted) {
                        "본문을 AI 로 정리했습니다. 첨부는 글자 위치를 따라 옮겨졌어요."
                    } else {
                        "본문을 AI 로 정리했습니다."
                    },
                )
            }
        }
    }

    /** 요약 결과를 본문으로 바꿔 저장합니다. */
    fun applySummary() {
        val dialog = _state.value.summary ?: return
        val text = dialog.text ?: return
        viewModelScope.launch {
            if (dialog.noteId == _state.value.selectedId) {
                _state.update { it.copy(content = text) }
                persist()
            } else {
                updateNote(dialog.noteId) { it.copy(content = text) }
            }
            _state.update { it.copy(summary = null, message = "본문을 AI 요약으로 바꿨습니다.") }
        }
    }

    fun closeOcrDialog() = _state.update { it.copy(ocrDialog = null) }

    // -- 읽어 주기 ---------------------------------------------------------

    /** 본문(+손글씨·사진에서 읽은 글자)을 읽어 줍니다. 다시 누르면 멈춥니다. */
    fun toggleSpeak() {
        if (_state.value.ttsSpeaking) {
            tts.stop()
            return
        }
        val current = _state.value
        val text = listOf(current.content, current.ocrText, current.imageText)
            .filter { it.isNotBlank() }
            .joinToString("\n")
            .trim()
        if (text.isBlank()) {
            _state.update { it.copy(message = "읽어 줄 내용이 없습니다.") }
            return
        }
        tts.init()
        tts.speak(text)
    }

    fun stopTts() {
        if (_state.value.ttsSpeaking) tts.stop()
    }

    // -- 설정 -------------------------------------------------------------

    fun setTheme(theme: ThemeMode) {
        settings = settings.copy(theme = theme)
        settingsStore.save(settings)
        _state.update { it.copy(theme = theme) }
        // 위젯도 앱 테마에 맞춰 배경·글자색을 바꿉니다.
        MemoWidgetProvider.refreshAll(getApplication())
    }

    fun setAiModel(model: AiModel) {
        settings = settings.copy(aiModel = model)
        settingsStore.save(settings)
        _state.update { it.copy(aiModel = model) }
    }

    /**
     * 설정 › 인터넷의 '외부 인터넷 연결 허용'을 켜고 끕니다.
     *
     * 끄면 지금 돌고 있는 드라이브 동기화·새 버전 확인을 멈추고, 켜면 로그인한 계정의 동기화와
     * 새 버전 확인을 다시 시작합니다. 메모는 폰 안에서 그대로 이어 쓸 수 있습니다.
     */
    fun setInternetAllowed(allow: Boolean) {
        if (settings.internetAllowed == allow) return
        settings = settings.copy(internetAllowed = allow)
        settingsStore.save(settings)
        NetworkGate.set(allow)
        _state.update { it.copy(internetAllowed = allow) }
        if (!allow) {
            sync.stop()
            UpdateService.cancel(getApplication())
            _state.update {
                it.copy(
                    syncState = SyncState.IDLE,
                    syncMessage = NetworkGate.blockedMessage("드라이브 동기화"),
                    update = it.update.copy(downloading = false, checking = false, percent = null),
                    message = "외부 인터넷 연결을 껐습니다. 폰 안에서 되는 일만 합니다.",
                )
            }
            return
        }
        _state.update {
            it.copy(
                syncMessage = null,
                message = "외부 인터넷 연결을 켰습니다. 제미나이·드라이브 동기화·업데이트 확인을 다시 씁니다.",
            )
        }
        if (googleAuth.currentUser != null) {
            viewModelScope.launch {
                try {
                    googleAuth.currentToken()
                    beginSync()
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
        autoCheckUpdate()
    }

    fun setGeminiKey(key: String) {
        settings = settings.copy(geminiKey = key.trim())
        settingsStore.save(settings)
        // 키를 지우면(빈 값) 다시 앱에 넣어 둔 기본 키로 돌아갑니다.
        _state.update {
            it.copy(
                geminiKeySet = settings.geminiKeySaved,
                geminiBuiltIn = settings.geminiBuiltIn,
            )
        }
    }

    // -- 근거리 전송(v1.2.0) ------------------------------------------------

    /**
     * 설정 › 근거리 전송의 '근거리 수신 대기'를 켜고 끕니다.
     * 켜면 앱을 닫아도 받을 수 있게 수신 대기 서비스를 띄웁니다.
     */
    fun setNearbyReceive(enabled: Boolean) {
        settings = settings.copy(nearbyReceiveEnabled = enabled)
        settingsStore.save(settings)
        if (!enabled) {
            NearbyReceiveService.stop(getApplication())
            _state.update { it.copy(nearbyReceiveEnabled = false, nearbyStatus = "") }
            return
        }
        val missing = NearbyPermissions.missing(getApplication())
        if (missing.isNotEmpty()) {
            _state.update {
                it.copy(
                    nearbyReceiveEnabled = false,
                    nearbyStatus = "블루투스·주변 기기 권한을 허용한 뒤 다시 켜 주세요.",
                )
            }
            settings = settings.copy(nearbyReceiveEnabled = false)
            settingsStore.save(settings)
            return
        }
        if (!NearbyPermissions.bluetoothOn(getApplication())) {
            _state.update {
                it.copy(
                    nearbyReceiveEnabled = true,
                    nearbyStatus = "블루투스가 꺼져 있습니다. 폰에서 블루투스를 켜 주세요.",
                )
            }
            return
        }
        val started = NearbyReceiveService.start(getApplication())
        _state.update {
            it.copy(
                nearbyReceiveEnabled = true,
                nearbyStatus = if (started) "앱을 닫아도 메모를 받습니다." else "수신 대기를 시작하지 못했습니다. 잠시 뒤 다시 켜 주세요.",
            )
        }
    }

    /** 근거리 수신 감도(신호 세기 기준). */
    fun setNearbySensitivity(sensitivity: NearbySensitivity) {
        settings = settings.copy(nearbySensitivity = sensitivity)
        settingsStore.save(settings)
        _state.update { it.copy(nearbySensitivity = sensitivity) }
    }

    /** 지금 보고 있는 메모를 근처의 지니메모로 보냅니다. */
    fun sendNearby() {
        viewModelScope.launch {
            persistNow()
            val id = _state.value.selectedId
            if (id == null) {
                _state.update { it.copy(message = "보낼 메모가 아직 저장되지 않았습니다.") }
                return@launch
            }
            val note = withContext(Dispatchers.IO) { store.find(id) }
            if (note == null || note.isEmpty) {
                _state.update { it.copy(message = "보낼 내용이 없는 빈 메모입니다.") }
                return@launch
            }
            if (note.isLocked) {
                _state.update { it.copy(message = "잠금을 풀고 내용을 보고 있을 때만 보낼 수 있습니다.") }
                return@launch
            }
            nearbySender.start(note, settings.nearbySensitivity)
        }
    }

    /** 근거리 전송(v1.2.0): 블루투스 저전력으로 찾고 보내고 받으며, 큰 메모는 Wi-Fi Direct 로 옮깁니다. */
    fun onNearbyPermissionDenied() {
        _state.update {
            it.copy(
                nearbyReceiveEnabled = false,
                nearbyStatus = "블루투스·주변 기기 권한을 허용한 뒤 다시 시도해 주세요.",
                message = "근거리 전송에는 블루투스와 주변 기기 권한이 필요합니다.",
            )
        }
    }

    /** 고른 모델로 요약을 맡길 엔진과, 쓸 수 없을 때의 안내. */
    private suspend fun aiAnswer(plan: AiRouting.Plan, source: String): AiAnswer {
        val problem = plan.problem
        if (problem != null) return AiAnswer(null, problem)
        return when (plan.engine) {
            AiRouting.Engine.GEMINI -> {
                val result = GeminiClient.summarize(settings.activeGeminiKey, source)
                AiAnswer(result.text, result.error)
            }
            AiRouting.Engine.BASIC -> AiAnswer(Summarizer.summarize(source), null)
        }
    }

    // -- 최신 버전 ---------------------------------------------------------

    /**
     * 앱을 열 때마다 조용히 새 버전을 확인하고 미리 받아 둡니다(사용자 조작 없음).
     * 이미 다 받아 둔 새 버전이 있으면 바로 "지금 업데이트할까요?" 를 띄웁니다.
     */
    private fun autoCheckUpdate() {
        val app = getApplication<Application>()
        val local = com.jinisoft.jinimemo.BuildConfig.VERSION_NAME
        // 이미 받아 둔 새 버전은 인터넷 없이도 알려 줍니다(설치 파일은 폰 안에 있으니까).
        val ready = UpdateManager.readyVersion(app)
        if (ready != null && Version.isNewer(ready, local) && !UpdateManager.isDeferred(app, ready)) {
            _state.update {
                it.copy(
                    update = it.update.copy(checked = true, readyVersion = ready, offerVersion = ready),
                )
            }
            return
        }
        // '외부 인터넷 연결 허용'이 꺼져 있으면 새 버전을 확인하지 않습니다.
        if (NetworkGate.isBlocked) {
            _state.update {
                it.copy(
                    update = it.update.copy(
                        checking = false,
                        error = "외부 인터넷 연결이 꺼져 있어 새 버전을 확인하지 않았습니다.",
                    ),
                )
            }
            return
        }
        UpdateService.checkAndDownload(app, force = false)
    }

    /** 포그라운드 서비스가 알려 주는 새 버전 진행 상황을 화면 상태로 옮깁니다. */
    private fun watchUpdates() {
        viewModelScope.launch {
            UpdateBus.state.collect { bus ->
                val app = getApplication<Application>()
                val local = com.jinisoft.jinimemo.BuildConfig.VERSION_NAME
                val offer = bus.readyVersion?.takeIf { version ->
                    Version.isNewer(version, local) &&
                        !UpdateManager.isDeferred(app, version) &&
                        _state.value.update.offerVersion == null &&
                        !_state.value.update.installing
                }
                _state.update { current ->
                    current.copy(
                        update = current.update.copy(
                            checking = bus.checking,
                            checked = bus.upToDate || bus.info != null || bus.error != null || bus.readyVersion != null,
                            info = bus.info ?: current.update.info,
                            error = bus.error,
                            latest = bus.upToDate,
                            downloading = bus.downloading,
                            percent = bus.percent,
                            label = bus.label,
                            readyVersion = bus.readyVersion ?: current.update.readyVersion,
                            offerVersion = offer ?: current.update.offerVersion,
                        )
                    )
                }
                val message = bus.message
                if (message != null) {
                    UpdateBus.consumeMessage()
                    _state.update { it.copy(message = message) }
                }
            }
        }
    }

    /** 설정의 '최신 버전 확인' — '나중에'를 눌러 둔 버전이라도 다시 받습니다. */
    fun checkForUpdate() {
        if (NetworkGate.isBlocked) {
            _state.update { it.copy(message = NetworkGate.blockedMessage("새 버전 확인")) }
            return
        }
        if (_state.value.update.checking || _state.value.update.downloading) return
        _state.update { it.copy(update = it.update.copy(checking = true, error = null, latest = false)) }
        UpdateService.checkAndDownload(getApplication(), force = true)
    }

    /** "업데이트" 를 누른 때: 기다림 없이 바로 설치 화면을 엽니다. */
    fun installUpdate() {
        val app = getApplication<Application>()
        val version = _state.value.update.offerVersion ?: _state.value.update.readyVersion ?: return
        val file = UpdateManager.downloadedFile(app, version)
        if (file == null) {
            UpdateManager.forgetReady(app)
            _state.update {
                it.copy(
                    update = it.update.copy(readyVersion = null, offerVersion = null),
                    message = "받아 둔 설치 파일이 없습니다. 설정에서 다시 받아 주세요.",
                )
            }
            return
        }
        if (!UpdateManager.canInstall(app)) {
            val opened = UpdateManager.openUnknownSources(app)
            _state.update {
                it.copy(
                    message = if (opened) {
                        "설정에서 지니메모의 '알 수 없는 앱 설치'를 허용한 뒤 다시 '업데이트'를 눌러 주세요."
                    } else {
                        "설정에서 지니메모의 '알 수 없는 앱 설치'를 허용해 주세요."
                    }
                )
            }
            return
        }
        AudioPlayer.stop()
        val started = UpdateManager.install(app, file)
        _state.update {
            it.copy(
                update = it.update.copy(
                    installing = started,
                    offerVersion = if (started) null else it.update.offerVersion,
                ),
                message = if (started) {
                    "v$version 설치 화면을 열었습니다. '업데이트'를 눌러 주세요."
                } else {
                    "설치 화면을 열지 못했습니다. GitHub 릴리스에서 직접 받아 주세요."
                },
            )
        }
    }

    /** "나중에" 를 누른 때: 이 버전은 다시 묻지 않습니다(더 새 버전이 나오면 다시 물어봅니다). */
    fun laterUpdate() {
        val version = _state.value.update.offerVersion
        if (version != null) UpdateManager.defer(getApplication(), version)
        _state.update {
            it.copy(
                update = it.update.copy(offerVersion = null, installing = false),
                message = if (version != null) "나중에 업데이트할 수 있습니다. 설정 › 최신 버전에서 다시 설치할 수 있어요." else null,
            )
        }
    }

    // -- 로그인 -----------------------------------------------------------

    fun signIn(activity: Activity) {
        if (_state.value.signingIn) return
        if (NetworkGate.isBlocked) {
            _state.update { it.copy(message = NetworkGate.blockedMessage("Google 로그인")) }
            return
        }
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
                    beginSync()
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
        if (NetworkGate.isBlocked) {
            _state.update { it.copy(message = NetworkGate.blockedMessage("드라이브 다시 연결")) }
            return
        }
        _state.update { it.copy(signingIn = true) }
        viewModelScope.launch {
            try {
                googleAuth.ensureDriveAccess(activity)
                beginSync()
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
        val purpose = _state.value.consentPurpose
        _state.update { it.copy(pendingConsent = null, consentPurpose = ConsentPurpose.DRIVE) }
        if (NetworkGate.isBlocked) {
            _state.update { it.copy(message = NetworkGate.blockedMessage("드라이브·캘린더 연결")) }
            return
        }
        if (purpose == ConsentPurpose.CALENDAR) {
            if (!granted) {
                _state.update {
                    it.copy(
                        schedule = it.schedule?.copy(
                            error = "구글 캘린더 접근을 허용하지 않아 등록하지 못했습니다.",
                            canFallback = true,
                        )
                    )
                }
                return
            }
            viewModelScope.launch {
                try {
                    googleAuth.calendarToken(forceRefresh = true)
                    registerSchedule()
                } catch (e: Exception) {
                    _state.update {
                        it.copy(
                            schedule = it.schedule?.copy(
                                error = "구글 캘린더 접근을 확인하지 못했습니다: ${e.message}",
                                canFallback = true,
                            )
                        )
                    }
                }
            }
            return
        }
        if (!granted) {
            _state.update { it.copy(message = "드라이브 접근을 허용하지 않아 동기화를 시작할 수 없습니다.") }
            return
        }
        viewModelScope.launch {
            try {
                googleAuth.currentToken(forceRefresh = true)
                beginSync()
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

    /**
     * 드라이브 동기화를 켜고, 처음 불러오는 동안 화면에 로딩을 보여 줍니다.
     * 다 불러오면(SYNCING 을 벗어나면) 로딩 표시를 감춥니다.
     */
    private fun beginSync() {
        if (NetworkGate.isBlocked) {
            initialSyncPending = false
            _state.update {
                it.copy(
                    loadingFromDrive = false,
                    syncState = SyncState.IDLE,
                    syncMessage = NetworkGate.blockedMessage("드라이브 동기화"),
                )
            }
            return
        }
        initialSyncPending = true
        _state.update { it.copy(loadingFromDrive = true) }
        sync.start()
    }

    /** 앱이 다시 앞으로 나올 때 다른 폰의 변경을 확인합니다. */
    fun refreshNow() {
        if (_state.value.accountEmail != null && NetworkGate.isAllowed) sync.pullNow()
    }

    override fun onCleared() {
        recorder?.cancel()
        recorder = null
        nearbySender.cancel()
        AudioPlayer.stop()
        tts.release()
        super.onCleared()
    }

    // -- 내부 -------------------------------------------------------------

    /** 고른 메모의 내용을 편집 화면 상태로 옮깁니다. */
    private fun applyNote(note: Note) {
        if (_state.value.selectedId != note.id) stopTts()
        val previousId = _state.value.selectedId
        val strokes = Ink.decode(note.ink)
        _state.update {
            it.copy(
                selectedId = note.id,
                // 잠긴 메모를 떠나면 풀어 둔 표시도 지워, 다시 열 때 암호를 묻게 합니다.
                unlockedIds = if (previousId != null && previousId != note.id) {
                    it.unlockedIds - previousId
                } else {
                    it.unlockedIds
                },
                title = note.title,
                content = note.content,
                ocrText = note.ocrText,
                attachments = Media.forNote(note.image, note.media),
                imageText = note.imageText,
                blocks = Blocks.decode(note.blocks),
                cursorAt = 0,
                locked = note.locked,
                pinHash = note.pinHash,
                strokes = strokes,
                selectedStrokes = emptySet(),
                editorMode = if (strokes.isNotEmpty() && note.content.isBlank()) EditorMode.INK else EditorMode.TEXT,
                savedAt = note.updatedAt.takeIf { time -> time > 0 },
                panelOpen = false,
            )
        }
    }

    private fun reload() {
        viewModelScope.launch {
            val list = withContext(Dispatchers.IO) { store.loadVisible() }
            val current = _state.value
            val stillThere = list.any { it.id == current.selectedId }
            val editingDraft = current.selectedId != null && !current.editingSaved
            val selection = if (stillThere || editingDraft) current.selectedId else null

            // 앱을 처음 열었을 때(v1.1.8): 지킬 메모가 없으면 **가장 최근에 고친 메모**를 바로 열어 줍니다.
            // 위젯에서 특정 메모를 눌러 들어왔거나(pendingOpenId), 이미 쓰던 메모·빈 메모가 있으면 그대로 둡니다.
            // 폰에 메모가 아직 없어 드라이브에서 받아 오는 중이면, 다 받아 온 뒤(first still false) 열어 줍니다.
            val emptyDraft = !current.editingSaved && current.title.isBlank() && current.content.isBlank() &&
                current.strokes.isEmpty() && current.blocks.isEmpty() && current.attachments.isEmpty()
            if (!startNotePicked && pendingOpenId == null && list.isNotEmpty() && (selection == null || emptyDraft)) {
                val recent = list.firstOrNull { !it.isLocked }
                if (recent != null) {
                    startNotePicked = true
                    applyNote(recent)
                    _state.update { it.copy(notes = list) }
                    tryOpenPending()
                    refreshWidgetSoon()
                    return@launch
                }
            }

            val selectedNote = list.firstOrNull { it.id == selection }
            if (selectedNote != null && !editingDraft && selectedNote.updatedAt > (current.savedAt ?: 0L)) {
                // 다른 폰에서 이 메모가 바뀌었으면 편집 화면도 새 내용으로.
                val strokes = Ink.decode(selectedNote.ink)
                _state.update {
                    it.copy(
                        notes = list,
                        title = selectedNote.title,
                        content = selectedNote.content,
                        ocrText = selectedNote.ocrText,
                        attachments = Media.forNote(selectedNote.image, selectedNote.media),
                        imageText = selectedNote.imageText,
                        blocks = Blocks.decode(selectedNote.blocks),
                        locked = selectedNote.locked,
                        pinHash = selectedNote.pinHash,
                        strokes = strokes,
                        savedAt = selectedNote.updatedAt,
                    )
                }
                tryOpenPending()
                return@launch
            }
            _state.update {
                if (selection == null) {
                    // 고른 메모가 없으면 바로 새 메모를 열어 둡니다(첫 진입·원격 삭제 뒤).
                    it.copy(
                        notes = list,
                        selectedId = UUID.randomUUID().toString(),
                        title = "",
                        content = "",
                        ocrText = "",
                        attachments = emptyList(),
                        imageText = "",
                        blocks = emptyList(),
                        cursorAt = 0,
                        strokes = emptyList(),
                        selectedStrokes = emptySet(),
                        locked = false,
                        pinHash = "",
                        savedAt = null,
                    )
                } else {
                    it.copy(notes = list, selectedId = selection)
                }
            }
            tryOpenPending()
            refreshWidgetSoon()
        }
    }

    private suspend fun updateNote(id: String, change: (Note) -> Note): Note? {
        val existing = withContext(Dispatchers.IO) { store.find(id) } ?: return null
        val updated = change(existing).copy(updatedAt = System.currentTimeMillis())
        withContext(Dispatchers.IO) { store.upsert(updated) }
        reload()
        sync.publish()
        return updated
    }

    private data class AiAnswer(val text: String?, val error: String?)

    private companion object {
        const val SAVE_DELAY_MS = 400L
        const val INK_OCR_DELAY_MS = 2200L
        const val WIDGET_REFRESH_DELAY_MS = 400L
    }
}
