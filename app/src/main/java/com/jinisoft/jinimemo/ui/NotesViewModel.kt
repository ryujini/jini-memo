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
import com.jinisoft.jinimemo.ai.GeminiClient
import com.jinisoft.jinimemo.ai.ImageStore
import com.jinisoft.jinimemo.ai.InkImage
import com.jinisoft.jinimemo.ai.OfflineText
import com.jinisoft.jinimemo.ai.OnDeviceLlm
import com.jinisoft.jinimemo.ai.Summarizer
import com.jinisoft.jinimemo.auth.DriveConsentRequired
import com.jinisoft.jinimemo.auth.GoogleAuth
import com.jinisoft.jinimemo.data.Ink
import com.jinisoft.jinimemo.data.InkStroke
import com.jinisoft.jinimemo.data.Media
import com.jinisoft.jinimemo.data.MediaItem
import com.jinisoft.jinimemo.data.Note
import com.jinisoft.jinimemo.data.NoteText
import com.jinisoft.jinimemo.data.NotesLocalStore
import com.jinisoft.jinimemo.data.Pin
import com.jinisoft.jinimemo.drive.DriveClient
import com.jinisoft.jinimemo.media.AttachmentStore
import com.jinisoft.jinimemo.model.ModelShare
import com.jinisoft.jinimemo.model.ModelStatus
import com.jinisoft.jinimemo.model.ModelStore
import com.jinisoft.jinimemo.model.SharedModel
import com.jinisoft.jinimemo.settings.AiModel
import com.jinisoft.jinimemo.settings.AppSettings
import com.jinisoft.jinimemo.settings.SettingsStore
import com.jinisoft.jinimemo.settings.ThemeMode
import com.jinisoft.jinimemo.sync.DriveNotesSync
import com.jinisoft.jinimemo.sync.SyncState
import com.jinisoft.jinimemo.tts.NoteTts
import com.jinisoft.jinimemo.update.ModelDownloadBus
import com.jinisoft.jinimemo.update.ModelDownloadService
import com.jinisoft.jinimemo.update.ModelDownloader
import com.jinisoft.jinimemo.update.UpdateChecker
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

/** 손글씨에서 읽은 글자를 보여 주는 팝업. */
data class OcrDialog(
    val noteId: String,
    val loading: Boolean = true,
    val text: String? = null,
    val error: String? = null,
)

/** 최신 버전 확인 결과. */
data class UpdateUi(
    val checking: Boolean = false,
    val checked: Boolean = false,
    val info: UpdateChecker.Info? = null,
    val error: String? = null,
    val latest: Boolean = false,
    val starting: Boolean = false,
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

    // -- 잠금 ------------------------------------------------------------
    val locked: Boolean = false,
    val pinHash: String = "",
    val unlockedIds: Set<String> = emptySet(),
    val pinPrompt: PinPrompt? = null,

    // -- AI · 설정 · 업데이트 --------------------------------------------
    val aiModel: AiModel = AiModel.BASIC,
    val theme: ThemeMode = ThemeMode.LIGHT,
    val geminiKeySet: Boolean = false,
    val onDeviceModelPath: String = "",
    val onDeviceBytes: Long = 0L,
    val downloadingModel: Boolean = false,
    val modelProgress: String? = null,
    /** 진행률 막대에 쓸 값(0~1). 전체 크기를 모르면 null. */
    val modelPercent: Float? = null,
    /** 폰에 있는 공유 Gemma 4 모델 상태(다른 지니 앱과 나눠 쓰는 모델). */
    val modelStatus: ModelStatus = ModelStatus.NONE,
    /** 다른 지니 앱이 나눠 줄 모델(있으면). */
    val sharedModel: SharedModel? = null,
    val summary: SummaryDialog? = null,
    val ocrDialog: OcrDialog? = null,
    val update: UpdateUi = UpdateUi(),

    // -- 읽어 주기 -------------------------------------------------------
    val ttsSpeaking: Boolean = false,
    val ttsVoice: String? = null,

    val busyLabel: String? = null,

    /** 홈 화면 위젯에 고정해 보여 줄 메모 ID(비어 있으면 최근 메모). */
    val widgetNoteId: String = "",

    /** 위젯에서 메모를 열어 달라고 할 때마다 1씩 늘어납니다(설정 화면을 벗어나는 신호). */
    val openEditorSignal: Int = 0,
) {
    /** 지금 메모에 붙인 사진·동영상이 있는지. */
    val hasAttachments: Boolean get() = attachments.isNotEmpty()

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

    /** 공유 Gemma 4 모델을 지금 쓸 수 있는지. */
    val gemmaReady: Boolean get() = modelStatus.ready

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
            update.error != null -> "확인 실패"
            update.latest -> "최신 버전입니다"
            update.checked && update.info != null -> "새 버전 v${update.info.version}"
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
    /** 다른 지니 앱과 나눠 쓰는 Gemma 4 모델 파일. */
    private val modelStore = ModelStore(app)
    private val googleAuth = GoogleAuth(app)
    private val _state = MutableStateFlow(NotesUiState())
    val state: StateFlow<NotesUiState> = _state.asStateFlow()

    private var saveJob: Job? = null
    private var inkOcrJob: Job? = null
    private var widgetRefreshJob: Job? = null
    /** 위젯에서 눌러 열려고 기다리는 메모 ID(목록을 아직 못 읽었을 때). */
    private var pendingOpenId: String? = null
    private var settings: AppSettings = AppSettings()
    /** 드라이브에서 처음 불러오는 중인지. 다 불러오면 화면의 로딩 표시를 감춥니다. */
    private var initialSyncPending = false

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
        // v1.1.1 까지는 '온디바이스'가 이 앱에만 받는 Qwen 모델이었습니다.
        // 그 모델을 이미 받아 둔 폰은 그대로 Qwen 으로 이어 가고(다시 받지 않게),
        // 모델이 없는 폰만 공유 Gemma 4 로 안내합니다.
        if (settings.aiModel == AiModel.ON_DEVICE && legacyQwenReady()) {
            settings = settings.copy(aiModel = AiModel.ON_DEVICE_QWEN)
            settingsStore.save(settings)
        }
        _state.update {
            it.copy(
                theme = settings.theme,
                aiModel = settings.aiModel,
                geminiKeySet = settings.geminiReady,
                onDeviceModelPath = settings.onDeviceModelPath,
                onDeviceBytes = ModelDownloader.installedBytes(app),
                modelStatus = modelStore.status(),
                widgetNoteId = settings.widgetNoteId,
            )
        }
        when (settings.aiModel) {
            // 공유 Gemma 4 를 고른 채 앱을 다시 열었으면, 폰에 모델이 없을 때 다른 지니 앱에서 바로 가져옵니다.
            AiModel.ON_DEVICE -> prepareOnDevice()
            else -> refreshSharedModel()
        }
        watchModelDownloads()
        reload()
        googleAuth.currentUser?.let { user ->
            _state.update { it.copy(accountEmail = user.email) }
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

    /** 포그라운드 다운로드 서비스가 알려 주는 진행률을 설정 화면 상태로 옮깁니다. */
    private fun watchModelDownloads() {
        viewModelScope.launch {
            ModelDownloadBus.state.collect { download ->
                _state.update {
                    it.copy(
                        downloadingModel = download.running,
                        modelProgress = if (download.running) download.label else null,
                        modelPercent = if (download.running) download.percent else null,
                    )
                }
                if (!download.running) {
                    val message = download.message ?: return@collect
                    ModelDownloadBus.consumeMessage()
                    refreshModelArtifacts(message)
                }
            }
        }
    }

    /** 다운로드가 끝난 뒤 폰에 있는 모델 상태를 다시 읽어 설정 화면에 반영합니다. */
    private suspend fun refreshModelArtifacts(message: String) {
        settings = settingsStore.load()
        val status = withContext(Dispatchers.IO) { modelStore.status() }
        _state.update {
            it.copy(
                modelStatus = status,
                onDeviceModelPath = settings.onDeviceModelPath,
                onDeviceBytes = ModelDownloader.installedBytes(getApplication()),
                aiModel = settings.aiModel,
                message = message,
            )
        }
        if (!status.ready) refreshSharedModel()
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
        flush()
        _state.update { it.copy(panelOpen = false) }
        applyNote(note)
    }

    /** 새 메모. 첫 글자를 칠 때 목록에 나타납니다. */
    fun newNote() {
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
        val imageText = if (imageField.isBlank()) "" else current.imageText
        if (current.title.isBlank() && current.content.isBlank() && inkJson.isBlank() &&
            current.ocrText.isBlank() && imageField.isBlank() && mediaJson.isBlank() && !current.editingSaved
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
            val useGemini = current.aiModel == AiModel.GEMINI && settings.geminiReady
            var result = AiAnswer(null, null)
            if (useGemini) {
                val bitmap = withContext(Dispatchers.Default) { InkImage.render(strokes) }
                if (bitmap == null) {
                    result = AiAnswer(null, "손글씨 그림을 만들지 못했습니다.")
                } else {
                    val png = InkImage.toPng(bitmap)
                    val answer = GeminiClient.readInk(settings.geminiKey, png)
                    result = AiAnswer(answer.text, answer.error)
                }
            } else {
                val answer = OfflineText.readHandwriting(getApplication(), strokes) { status ->
                    if (!showDialog) {
                        _state.update { it.copy(busyLabel = status) }
                    }
                }
                result = AiAnswer(answer.text, answer.error)
            }
            _state.update { it.copy(busyLabel = null) }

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
            if (showDialog) _state.update { it.copy(busyLabel = null) }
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
     * 고른 사진·동영상 여러 개를 한 번에 붙입니다(사진·비디오 버튼).
     * 첫 사진 속 글자는 읽어 검색에 쓰이게 합니다.
     */
    fun attachMedia(uris: List<Uri>) {
        if (uris.isEmpty()) return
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
            _state.update { it.copy(busyLabel = "사진 속 글자를 읽는 중…") }
            val bitmap = withContext(Dispatchers.Default) { AttachmentStore.bitmapOf(item) }
            var answer = AiAnswer(null, null)
            if (bitmap != null) {
                answer = if (_state.value.aiModel == AiModel.GEMINI && settings.geminiReady) {
                    val result = GeminiClient.readImage(settings.geminiKey, ImageStore.toPng(bitmap))
                    AiAnswer(result.text, result.error)
                } else {
                    val result = OfflineText.readImage(bitmap)
                    AiAnswer(result.text, result.error)
                }
            }
            _state.update {
                it.copy(busyLabel = null, imageText = answer.text.orEmpty())
            }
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
        val plan = AiRouting.plan(
            model = model,
            geminiKey = settings.geminiKey,
            gemmaReady = modelStore.ready(),
            qwenReady = legacyQwenReady(),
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
        when (model) {
            // 공유 Gemma 4: 폰에 모델이 있으면 바로 쓰고, 없으면 다른 지니 앱에서 다시 받지 않고 가져옵니다.
            AiModel.ON_DEVICE -> prepareOnDevice()
            AiModel.ON_DEVICE_QWEN -> refreshSharedModel()
            else -> {
                OnDeviceLlm.release()
                refreshSharedModel()
            }
        }
    }

    /** 예전에 이 앱에만 받아 둔 Qwen 모델이 폰에 있는지. */
    private fun legacyQwenReady(): Boolean {
        val path = settings.onDeviceModelPath
        return path.isNotBlank() && java.io.File(path).isFile && java.io.File(path).length() > 0
    }

    fun setGeminiKey(key: String) {
        settings = settings.copy(geminiKey = key.trim())
        settingsStore.save(settings)
        _state.update { it.copy(geminiKeySet = settings.geminiReady) }
    }

    /**
     * 온디바이스 모델을 내려받습니다(기본 Qwen2.5-1.5B, 약 1.6GB).
     * 화면이 꺼지거나 다른 앱으로 넘어가도 멈추지 않도록 포그라운드 서비스가 받습니다.
     */
    fun downloadOnDeviceModel() {
        if (_state.value.downloadingModel || ModelDownloadBus.isRunning()) return
        ModelDownloadService.startQwenDownload(getApplication())
    }

    /** 폰에 있는 모델 파일을 골라 씁니다. */
    fun importOnDeviceModel(uri: Uri) {
        viewModelScope.launch {
            _state.update { it.copy(downloadingModel = true, modelProgress = "모델 파일을 복사하는 중…") }
            val result = ModelDownloader.importFromUri(getApplication(), uri) { copied ->
                _state.update { it.copy(modelProgress = "복사 ${ModelDownloader.formatSize(copied)}") }
            }
            if (result.file != null) {
                settings = settings.copy(onDeviceModelPath = result.file.absolutePath)
                settingsStore.save(settings)
                _state.update {
                    it.copy(
                        downloadingModel = false,
                        modelProgress = null,
                        onDeviceModelPath = result.file.absolutePath,
                        onDeviceBytes = ModelDownloader.installedBytes(getApplication()),
                        message = "고른 모델 파일을 준비했습니다.",
                    )
                }
            } else {
                _state.update {
                    it.copy(downloadingModel = false, modelProgress = null, message = result.error ?: "모델 파일을 읽지 못했습니다.")
                }
            }
        }
    }

    fun deleteOnDeviceModel() {
        OnDeviceLlm.release()
        ModelDownloader.delete(getApplication())
        settings = settings.copy(onDeviceModelPath = "")
        settingsStore.save(settings)
        _state.update {
            it.copy(onDeviceModelPath = "", onDeviceBytes = 0L, message = "온디바이스 모델을 지웠습니다.")
        }
    }

    // -- 공유 Gemma 4 모델(다른 지니 앱과 나눠 씀) ---------------------------

    /** 폰에 있는 공유 모델 상태를 다시 읽습니다. */
    fun refreshModelStatus() {
        viewModelScope.launch {
            val status = withContext(Dispatchers.IO) { modelStore.status() }
            _state.update { it.copy(modelStatus = status) }
        }
    }

    /** 다른 지니 앱(브라우저·장기·자막·포토)이 나눠 줄 모델이 있는지 찾습니다. */
    fun refreshSharedModel() {
        viewModelScope.launch {
            val shared = withContext(Dispatchers.IO) { ModelShare.findShared(getApplication()) }
            _state.update { it.copy(sharedModel = shared) }
        }
    }

    /**
     * 공유 Gemma 4 를 고른 직후: 폰에 모델이 있으면 그대로 쓰고,
     * 없으면 다른 지니 앱이 받아 둔 모델을 다시 내려받지 않고 바로 가져옵니다.
     */
    private fun prepareOnDevice() {
        viewModelScope.launch {
            if (withContext(Dispatchers.IO) { modelStore.ready() }) {
                _state.update { it.copy(modelStatus = modelStore.status()) }
                return@launch
            }
            val shared = withContext(Dispatchers.IO) { ModelShare.findShared(getApplication()) }
            _state.update { it.copy(sharedModel = shared) }
            if (shared != null) importSharedModel(shared)
        }
    }

    /**
     * 다른 지니 앱의 모델을 이 앱으로 복사해 옵니다.
     * 수백 MB 를 복사하므로 이때도 포그라운드 서비스가 맡아 화면이 꺼져도 이어 갑니다.
     */
    fun importSharedModel(target: SharedModel? = null) {
        if (_state.value.downloadingModel || ModelDownloadBus.isRunning()) return
        viewModelScope.launch {
            val shared = target
                ?: _state.value.sharedModel
                ?: withContext(Dispatchers.IO) { ModelShare.findShared(getApplication()) }
            if (shared == null) {
                _state.update {
                    it.copy(sharedModel = null, message = "다른 지니 앱에 받아 둔 모델이 없습니다. 한 번만 내려받아 주세요.")
                }
                return@launch
            }
            _state.update { it.copy(sharedModel = shared) }
            ModelDownloadService.startSharedImport(getApplication(), shared)
        }
    }

    /**
     * 공유 Gemma 4 모델을 내려받습니다(약 555MB). 한 번 받으면 다른 지니 앱과 함께 씁니다.
     * 화면이 꺼져도 이어 받도록 포그라운드 서비스가 받습니다.
     */
    fun downloadGemmaModel(url: String = ModelStore.DEFAULT_URL) {
        if (_state.value.downloadingModel || ModelDownloadBus.isRunning()) return
        ModelDownloadService.startGemmaDownload(
            getApplication(),
            url.trim().ifEmpty { ModelStore.DEFAULT_URL },
        )
    }

    /** 폰에 있는 모델 파일을 골라 공유 모델로 씁니다. */
    fun importGemmaModel(uri: Uri) {
        if (_state.value.downloadingModel) return
        viewModelScope.launch {
            _state.update { it.copy(downloadingModel = true, modelProgress = "모델 파일을 복사하는 중…", modelPercent = null) }
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    val input = getApplication<Application>().contentResolver.openInputStream(uri)
                        ?: throw java.io.IOException("고른 파일을 열 수 없습니다")
                    modelStore.importFrom(input) { done, total ->
                        reportProgress("복사", done, total)
                    }
                }
            }
            finishGemmaWork(result, "고른 모델 파일을 준비했습니다. 이제 폰 안에서 요약합니다.")
        }
    }

    fun deleteGemmaModel() {
        OnDeviceLlm.release()
        modelStore.delete()
        _state.update {
            it.copy(
                modelStatus = modelStore.status(),
                sharedModel = null,
                modelProgress = null,
                modelPercent = null,
                message = "온디바이스 모델을 지웠습니다.",
            )
        }
        refreshSharedModel()
    }

    /** 진행 상황을 "내려받는 중 42% (240MB / 555MB)" 처럼 보여 줍니다. */
    private fun reportProgress(verb: String, done: Long, total: Long) {
        val label = if (total > 0) {
            "$verb ${done * 100 / total}% (${ModelStatus.sizeText(done)} / ${ModelStatus.sizeText(total)})"
        } else {
            "$verb ${ModelStatus.sizeText(done)}"
        }
        val percent = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else null
        _state.update { it.copy(modelProgress = label, modelPercent = percent) }
    }

    private fun finishGemmaWork(result: Result<java.io.File>, success: String) {
        val status = modelStore.status()
        _state.update {
            it.copy(
                downloadingModel = false,
                modelProgress = null,
                modelPercent = null,
                modelStatus = status,
                sharedModel = if (status.ready) null else it.sharedModel,
                message = if (result.isSuccess) success else result.exceptionOrNull()?.message ?: "모델을 준비하지 못했습니다.",
            )
        }
        if (!status.ready) refreshSharedModel()
    }

    /** 고른 모델로 요약을 맡길 엔진과, 쓸 수 없을 때의 안내. */
    private suspend fun aiAnswer(plan: AiRouting.Plan, source: String): AiAnswer {
        val problem = plan.problem
        if (problem != null) return AiAnswer(null, problem)
        return when (plan.engine) {
            AiRouting.Engine.GEMINI -> {
                val result = GeminiClient.summarize(settings.geminiKey, source)
                AiAnswer(result.text, result.error)
            }
            AiRouting.Engine.GEMMA -> {
                val result = OnDeviceLlm.summarize(
                    getApplication(),
                    modelStore.file.absolutePath,
                    source,
                    OnDeviceLlm.Template.GEMMA,
                )
                AiAnswer(result.text, result.error)
            }
            AiRouting.Engine.QWEN -> {
                val result = OnDeviceLlm.summarize(
                    getApplication(),
                    settings.onDeviceModelPath,
                    source,
                    OnDeviceLlm.Template.QWEN,
                )
                AiAnswer(result.text, result.error)
            }
            AiRouting.Engine.BASIC -> AiAnswer(Summarizer.summarize(source), null)
        }
    }

    // -- 최신 버전 ---------------------------------------------------------

    fun checkForUpdate() {
        if (_state.value.update.checking) return
        _state.update { it.copy(update = it.update.copy(checking = true, error = null)) }
        viewModelScope.launch {
            val result = UpdateChecker.fetch()
            val local = com.jinisoft.jinimemo.BuildConfig.VERSION_NAME
            val info = result.info
            _state.update {
                it.copy(
                    update = UpdateUi(
                        checking = false,
                        checked = true,
                        info = info,
                        error = result.error,
                        latest = info != null && !UpdateChecker.hasUpdate(local, info),
                    )
                )
            }
        }
    }

    /** 새 버전 내려받기를 시작합니다(다운로드 알림 → 폰 기본 설치 화면). */
    fun startUpdateDownload() {
        val info = _state.value.update.info ?: return
        val started = UpdateChecker.download(getApplication(), info)
        _state.update {
            it.copy(
                update = it.update.copy(starting = false),
                message = if (started) {
                    "v${info.version} 내려받기를 시작했습니다. 끝나면 알림을 눌러 설치해 주세요."
                } else {
                    "내려받기를 시작하지 못했습니다. GitHub 릴리스 페이지에서 직접 받아 주세요."
                },
            )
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
        _state.update { it.copy(pendingConsent = null) }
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
        initialSyncPending = true
        _state.update { it.copy(loadingFromDrive = true) }
        sync.start()
    }

    /** 앱이 다시 앞으로 나올 때 다른 폰의 변경을 확인합니다. */
    fun refreshNow() {
        if (_state.value.accountEmail != null) sync.pullNow()
    }

    override fun onCleared() {
        tts.release()
        OnDeviceLlm.release()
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
