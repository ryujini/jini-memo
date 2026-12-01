package com.jinisoft.jinimemo

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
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
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jinisoft.jinimemo.settings.ThemeMode
import com.jinisoft.jinimemo.ui.NotesScreen
import com.jinisoft.jinimemo.ui.NotesViewModel
import com.jinisoft.jinimemo.ui.OcrDialogView
import com.jinisoft.jinimemo.ui.PinPromptDialog
import com.jinisoft.jinimemo.ui.SettingsScreen
import com.jinisoft.jinimemo.ui.SummaryDialogView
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

    /** 메모에 붙일 사진. 안드로이드 기본 사진 선택기를 씁니다(권한 요청 없음). */
    private val imagePicker = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) viewModel.attachImage(uri)
    }

    /** 폰에 있는 온디바이스 모델 파일(.task) 고르기 — 이 앱에만 두는 Qwen 모델. */
    private val modelPicker = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.importOnDeviceModel(uri)
    }

    /** 폰에 있는 모델 파일(.task)을 지니 앱 공유 모델로 쓰기. */
    private val gemmaPicker = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.importGemmaModel(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val state by viewModel.state.collectAsStateWithLifecycle()
            JiniMemoTheme(mode = state.theme) {
                val view = LocalView.current
                val background = MaterialTheme.colorScheme.background
                SideEffect {
                    val window = (view.context as? Activity)?.window ?: return@SideEffect
                    window.statusBarColor = background.toArgb()
                    window.navigationBarColor = background.toArgb()
                    WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars =
                        state.theme != ThemeMode.DARK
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

                // 드라이브 접근 동의가 필요하면 그 화면을 띄웁니다.
                LaunchedEffect(state.pendingConsent) {
                    val consent = state.pendingConsent
                    if (consent != null) {
                        driveConsentLauncher.launch(IntentSenderRequest.Builder(consent).build())
                    }
                }

                BackHandler(enabled = showSettings || state.panelOpen) {
                    if (showSettings) showSettings = false else viewModel.closePanel()
                }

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
                            onRefreshModel = viewModel::refreshModelStatus,
                            onImportSharedModel = { viewModel.importSharedModel() },
                            onDownloadGemmaModel = { url -> viewModel.downloadGemmaModel(url) },
                            onDeleteGemmaModel = viewModel::deleteGemmaModel,
                            onImportGemmaModel = { gemmaPicker.launch(arrayOf("*/*")) },
                            onDownloadModel = viewModel::downloadOnDeviceModel,
                            onDeleteModel = viewModel::deleteOnDeviceModel,
                            onImportModel = { modelPicker.launch(arrayOf("*/*")) },
                            onCheckUpdate = viewModel::checkForUpdate,
                            onDownloadUpdate = viewModel::startUpdateDownload,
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
                            onContentChange = viewModel::setContent,
                            onOpenSettings = { showSettings = true },
                            onToggleSpeak = viewModel::toggleSpeak,
                            onPickImage = {
                                imagePicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            onRemoveImage = viewModel::removeImage,
                            onRequestLock = viewModel::requestLock,
                            onRequestUnlock = viewModel::requestUnlock,
                            onSummarize = viewModel::summarizeNote,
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
                            onReadAllInk = viewModel::readAllHandwriting,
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

                    state.ocrDialog?.let { dialog ->
                        OcrDialogView(
                            dialog = dialog,
                            onDismiss = viewModel::closeOcrDialog,
                        )
                    }

                    SnackbarHost(
                        hostState = snackbar,
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }
            }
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
}
