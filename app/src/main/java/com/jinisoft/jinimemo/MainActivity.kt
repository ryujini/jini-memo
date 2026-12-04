package com.jinisoft.jinimemo

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jinisoft.jinimemo.data.Media
import com.jinisoft.jinimemo.nearby.NearbyEngine
import com.jinisoft.jinimemo.nearby.NearbyIds
import com.jinisoft.jinimemo.nearby.NearbyPermissions
import com.jinisoft.jinimemo.nearby.NearbyPhase
import com.jinisoft.jinimemo.nearby.NearbyReceiveService
import com.jinisoft.jinimemo.nearby.NearbySensitivity
import com.jinisoft.jinimemo.settings.ThemeMode
import com.jinisoft.jinimemo.ui.CleanupDialogView
import com.jinisoft.jinimemo.ui.EdgeLightOverlay
import com.jinisoft.jinimemo.ui.NotesScreen
import com.jinisoft.jinimemo.ui.NotesViewModel
import com.jinisoft.jinimemo.ui.OcrDialogView
import com.jinisoft.jinimemo.ui.PinPromptDialog
import com.jinisoft.jinimemo.ui.ScheduleDialogView
import com.jinisoft.jinimemo.ui.SettingsScreen
import com.jinisoft.jinimemo.ui.SummaryDialogView
import com.jinisoft.jinimemo.ui.UpdateReadyDialog
import com.jinisoft.jinimemo.ui.theme.JiniMemoTheme
import com.jinisoft.jinimemo.ui.theme.PaperTexture
import com.jinisoft.jinimemo.update.UpdateChecker

class MainActivity : ComponentActivity() {

    private val viewModel: NotesViewModel by viewModels()

    /** 드라이브 접근 동의 화면에서 돌아왔을 때. */
    private val driveConsentLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        viewModel.onConsentResult(result.resultCode == Activity.RESULT_OK)
    }

    /**
     * 메모에 붙일 사진·동영상. 안드로이드 기본 사진 선택기로 한 번에 여러 개를 고릅니다
     * (권한 요청 없음). 사진과 동영상을 함께 고를 수 있습니다.
     * 삽입 메뉴에서 열었으면 고른 자리에, 사진 줄에서 열었으면 예전처럼 사진 줄에 붙습니다.
     */
    private val mediaPicker = registerForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(Media.MAX_ITEMS)
    ) { uris ->
        if (uris.isEmpty()) viewModel.cancelInlineInsert() else viewModel.attachMedia(uris)
    }

    /** 본문에 넣을 문서·파일(삽입 메뉴의 📎). 여러 개를 한 번에 고를 수 있습니다. */
    private val documentPicker = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isEmpty()) viewModel.cancelInlineInsert() else viewModel.attachDocuments(uris)
    }

    /** 폰 캘린더에 일정을 넣기 위한 권한(읽기·쓰기). */
    private val calendarPermission = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val granted = result[Manifest.permission.READ_CALENDAR] == true &&
            result[Manifest.permission.WRITE_CALENDAR] == true
        viewModel.onCalendarPermissionResult(granted)
    }

    /** 음성 메모 녹음 권한. 허용하면 바로 녹음을 시작합니다. */
    private val recordPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) viewModel.startVoiceRecording() else viewModel.voicePermissionDenied()
    }

    /**
     * 안드로이드 13+ 에서 다운로드 진행률 알림을 보여 주려면 알림 권한이 필요합니다.
     * 허용하지 않아도 다운로드는 포그라운드 서비스로 그대로 진행됩니다.
     */
    private val notificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* 허용 여부와 상관없이 다운로드는 이어집니다. */ }

    private var pendingNearby: (() -> Unit)? = null

    /** 근거리 전송 권한(블루투스·주변 기기). 허용하면 미뀨 둔 일을 이어서 합니다. */
    private val nearbyPermission = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { granted ->
        val action = pendingNearby
        pendingNearby = null
        if (granted.values.all { it }) {
            action?.invoke()
        } else {
            viewModel.onNearbyPermissionDenied()
        }
    }

    /** 권한이 있으면 바로, 없으면 허용을 받은 뒤 실행합니다. */
    private fun withNearbyPermissions(action: () -> Unit) {
        if (NearbyPermissions.granted(this)) {
            action()
            return
        }
        pendingNearby = action
        nearbyPermission.launch(NearbyPermissions.all())
    }

    private fun askNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val state by viewModel.state.collectAsStateWithLifecycle()
            val nearby by NearbyEngine.state.collectAsStateWithLifecycle()
            JiniMemoTheme(mode = state.theme) {
                val view = LocalView.current
                val background = MaterialTheme.colorScheme.background
                SideEffect {
                    val window = (view.context as? Activity)?.window ?: return@SideEffect
                    window.statusBarColor = background.toArgb()
                    window.navigationBarColor = background.toArgb()
                    // 화면 전체를 테마 색으로 칠해, 다크 모드에서 안드로이드 기본 흰 창이 비치지 않게 합니다.
                    window.setBackgroundDrawable(ColorDrawable(background.toArgb()))
                    WindowCompat.getInsetsController(window, view).apply {
                        isAppearanceLightStatusBars = state.theme != ThemeMode.DARK
                        isAppearanceLightNavigationBars = state.theme != ThemeMode.DARK
                    }
                }

                var showSettings by rememberSaveable { mutableStateOf(false) }
                val snackbar = remember { SnackbarHostState() }

                LaunchedEffect(state.message) {
                    val message = state.message
                    if (message != null) {
                        snackbar.showSnackbar(message)
                        viewModel.consumeMessage()
                    }
                }

                // 위젯에서 메모를 열거나 새 메모를 누르면 설정 화면에 있더라도 편집 화면으로 돌아옵니다.
                LaunchedEffect(state.openEditorSignal) {
                    if (state.openEditorSignal > 0) showSettings = false
                }

                // 근거리로 받은 메모가 도착하면 바로 화면에 보여 줍니다.
                LaunchedEffect(nearby.phase, nearby.noteId) {
                    val noteId = nearby.noteId
                    if (nearby.phase == NearbyPhase.DONE && !noteId.isNullOrBlank()) {
                        showSettings = false
                        viewModel.reloadNotes()
                        viewModel.requestOpenNote(noteId)
                    }
                }

                // 드라이브 접근 동의가 필요하면 그 화면을 띄웁니다.
                LaunchedEffect(state.pendingConsent) {
                    val consent = state.pendingConsent
                    if (consent != null) {
                        driveConsentLauncher.launch(IntentSenderRequest.Builder(consent).build())
                    }
                }

                // 폰 캘린더 권한이 필요하면 권한 창을 띄웁니다(일정 등록).
                LaunchedEffect(state.calendarPermissionPending) {
                    if (state.calendarPermissionPending) {
                        viewModel.calendarPermissionShown()
                        calendarPermission.launch(
                            arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)
                        )
                    }
                }

                BackHandler(enabled = showSettings || state.panelOpen) {
                    if (showSettings) showSettings = false else viewModel.closePanel()
                }

                // Scaffold 가 투명해도 뒤에 테마 배경이 깔리도록 화면 전체를 Surface 로 감쌉니다.
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = background,
                ) {
                    Box(Modifier.fillMaxSize()) {
                        if (state.theme == ThemeMode.PAPER) {
                            PaperTexture(Modifier.fillMaxSize())
                        }

                        if (showSettings) {
                            SettingsScreen(
                                state = state,
                                onBack = { showSettings = false },
                                onSignIn = { viewModel.signIn(this@MainActivity) },
                                onSignOut = viewModel::signOut,
                                onReconnect = { viewModel.reconnect(this@MainActivity) },
                                onAiModel = viewModel::setAiModel,
                                onGeminiKey = viewModel::setGeminiKey,
                                onTheme = viewModel::setTheme,
                                onInternet = viewModel::setInternetAllowed,
                                onNearbyReceive = { enabled ->
                                    if (enabled) {
                                        withNearbyPermissions {
                                            askNotificationPermissionIfNeeded()
                                            viewModel.setNearbyReceive(true)
                                        }
                                    } else {
                                        viewModel.setNearbyReceive(false)
                                    }
                                },
                                onNearbySensitivity = viewModel::setNearbySensitivity,
                                onOpenOverlayPermission = {
                                    val intent = Intent(
                                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                        Uri.parse("package:${packageName}"),
                                    )
                                    try {
                                        startActivity(intent)
                                    } catch (e: Exception) {
                                        startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))
                                    }
                                },
                                onCheckUpdate = viewModel::checkForUpdate,
                                onInstallUpdate = viewModel::installUpdate,
                                onOpenReleasePage = {
                                    val url = UpdateChecker.pageUrl(state.update.info)
                                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                },
                            )
                        } else {
                            NotesScreen(
                                state = state,
                                onTogglePanel = viewModel::togglePanel,
                                onClosePanel = viewModel::closePanel,
                                onQueryChange = viewModel::setQuery,
                                onSelectNote = viewModel::selectNote,
                                onNewNote = viewModel::newNote,
                                onDeleteNote = viewModel::deleteSelected,
                                onDeleteNoteById = viewModel::deleteNote,
                                onTitleChange = viewModel::setTitle,
                                onBodyChange = viewModel::setBody,
                                onBodyCursor = viewModel::setBodyCursor,
                                onInsertVoice = {
                                    viewModel.beginInlineInsert()
                                    val granted = ContextCompat.checkSelfPermission(
                                        this@MainActivity,
                                        Manifest.permission.RECORD_AUDIO,
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (granted) viewModel.startVoiceRecording()
                                    else recordPermission.launch(Manifest.permission.RECORD_AUDIO)
                                },
                                onInsertMedia = {
                                    viewModel.beginInlineInsert()
                                    mediaPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                                    )
                                },
                                onInsertFile = {
                                    viewModel.beginInlineInsert()
                                    documentPicker.launch(arrayOf("*/*"))
                                },
                                onStopVoice = viewModel::stopVoiceRecording,
                                onCancelVoice = viewModel::cancelVoiceRecording,
                                onRemoveBlock = viewModel::removeBlock,
                                onPlayAudio = viewModel::toggleBlockAudio,
                                onOpenSettings = { showSettings = true },
                                onSendNearby = {
                                    withNearbyPermissions { viewModel.sendNearby() }
                                },
                                onToggleSpeak = viewModel::toggleSpeak,
                                onPickMedia = {
                                    mediaPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                                    )
                                },
                                onRemoveAttachment = viewModel::removeAttachment,
                                onSetWidgetNote = viewModel::setWidgetNote,
                                onRequestLock = viewModel::requestLock,
                                onRequestUnlock = viewModel::requestUnlock,
                                onSummarize = viewModel::summarizeNote,
                                onSchedule = viewModel::requestSchedule,
                                onCleanup = viewModel::cleanupNote,
                                onEditorMode = viewModel::setEditorMode,
                                onInkTool = viewModel::setInkTool,
                                onInkColor = viewModel::setInkColor,
                                onInkWidth = viewModel::setInkWidth,
                                onAddStroke = viewModel::addStroke,
                                onErase = viewModel::eraseStrokes,
                                onLasso = viewModel::selectWithLasso,
                                onUndoInk = viewModel::undoStroke,
                                onClearInk = viewModel::clearInk,
                                onConvertSelection = viewModel::convertSelection,
                                onClearSelection = viewModel::clearSelection,
                            )
                        }

                        state.pinPrompt?.let { prompt ->
                            PinPromptDialog(
                                prompt = prompt,
                                onDismiss = viewModel::closePinPrompt,
                                onLock = viewModel::confirmLock,
                                onRemoveLock = viewModel::confirmRemoveLock,
                                onOpen = viewModel::confirmOpen,
                            )
                        }

                        state.summary?.let { dialog ->
                            SummaryDialogView(
                                dialog = dialog,
                                onDismiss = viewModel::closeSummary,
                                onApply = viewModel::applySummary,
                            )
                        }

                        state.cleanup?.let { dialog ->
                            CleanupDialogView(
                                dialog = dialog,
                                onDismiss = viewModel::closeCleanup,
                                onApply = viewModel::applyCleanup,
                            )
                        }

                        state.schedule?.let { dialog ->
                            ScheduleDialogView(
                                dialog = dialog,
                                onDismiss = viewModel::closeSchedule,
                                onTitleChange = viewModel::updateScheduleTitle,
                                onStartChange = viewModel::updateScheduleStart,
                                onEndChange = viewModel::updateScheduleEnd,
                                onDescriptionChange = viewModel::updateScheduleDescription,
                                onRegister = viewModel::registerSchedule,
                                onFallback = viewModel::usePhoneCalendarFallback,
                            )
                        }

                        state.ocrDialog?.let { dialog ->
                            OcrDialogView(
                                dialog = dialog,
                                onDismiss = viewModel::closeOcrDialog,
                            )
                        }

                        // 새 버전을 미리 받아 두었으면 "지금 바로 업데이트할까요?" 를 띄웁니다.
                        state.update.offerVersion?.let { version ->
                            UpdateReadyDialog(
                                version = version,
                                onUpdate = viewModel::installUpdate,
                                onLater = viewModel::laterUpdate,
                            )
                        }

                        SnackbarHost(
                            hostState = snackbar,
                            modifier = Modifier.align(Alignment.BottomCenter),
                        )

                        // 근거리 전송 불빛(보내는 쪽 RGB·받는 쪽 순백색).
                        if (nearby.phase != NearbyPhase.IDLE) {
                            EdgeLightOverlay(state = nearby, modifier = Modifier.fillMaxSize())
                        }
                    }
                }
            }
        }
        // 홈 화면 위젯에서 눌러 들어온 경우 그 메모를 열거나 새 메모로 시작합니다.
        handleIntent(intent)
        // 새 버전을 미리 받아 두었다는 알림을 보여 주려면 알림 권한이 필요합니다(인터넷을 쓰는 경우에만).
        if (viewModel.state.value.internetAllowed) askNotificationPermissionIfNeeded()
        // 설정에서 근거리 수신 대기를 켜 두었으면 서비스가 살아 있게 합니다.
        NearbyReceiveService.ensureRunning(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        intent ?: return
        if (intent.action == NearbyIds.ACTION_OPEN_NEARBY_NOTE) {
            val arrivedId = intent.getStringExtra(NearbyIds.EXTRA_NOTE_ID)
            if (!arrivedId.isNullOrBlank()) {
                viewModel.reloadNotes()
                viewModel.requestOpenNote(arrivedId)
            }
            return
        }
        if (intent.getBooleanExtra(EXTRA_NEW_NOTE, false)) {
            intent.removeExtra(EXTRA_NEW_NOTE)
            viewModel.requestNewNote()
            return
        }
        val noteId = intent.getStringExtra(EXTRA_NOTE_ID)
        if (!noteId.isNullOrBlank()) {
            intent.removeExtra(EXTRA_NOTE_ID)
            viewModel.requestOpenNote(noteId)
        }
    }

    override fun onPause() {
        super.onPause()
        // 화면을 나가기 전에 쓰던 글자를 바로 저장합니다.
        viewModel.flush()
        viewModel.stopTts()
    }

    override fun onResume() {
        super.onResume()
        // 다시 앞으로 나오면 다른 폰에서 온 변경을 확인합니다.
        viewModel.refreshNow()
    }

    companion object {
        /** 위젯에서 연 메모 ID. */
        const val EXTRA_NOTE_ID = "com.jinisoft.jinimemo.extra.NOTE_ID"

        /** 위젯의 `+ 새 메모` 로 들어왔는지. */
        const val EXTRA_NEW_NOTE = "com.jinisoft.jinimemo.extra.NEW_NOTE"

        const val ACTION_OPEN_NOTE = "com.jinisoft.jinimemo.action.OPEN_NOTE"
        const val ACTION_NEW_NOTE = "com.jinisoft.jinimemo.action.NEW_NOTE"
    }
}
