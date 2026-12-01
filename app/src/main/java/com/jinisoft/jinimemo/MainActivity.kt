package com.jinisoft.jinimemo

import android.app.Activity
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jinisoft.jinimemo.ui.NotesScreen
import com.jinisoft.jinimemo.ui.NotesViewModel
import com.jinisoft.jinimemo.ui.SettingsScreen
import com.jinisoft.jinimemo.ui.theme.JiniMemoTheme

class MainActivity : ComponentActivity() {

    private val viewModel: NotesViewModel by viewModels()

    /** 드라이브 접근 동의 화면에서 돌아왔을 때. */
    private val driveConsentLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        viewModel.onConsentResult(result.resultCode == Activity.RESULT_OK)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            JiniMemoTheme {
                val state by viewModel.state.collectAsStateWithLifecycle()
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
                    if (showSettings) {
                        SettingsScreen(
                            state = state,
                            onBack = { showSettings = false },
                            onSignIn = { viewModel.signIn(this@MainActivity) },
                            onSignOut = viewModel::signOut,
                            onReconnect = { viewModel.reconnect(this@MainActivity) },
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
                            onTitleChange = viewModel::setTitle,
                            onContentChange = viewModel::setContent,
                            onOpenSettings = { showSettings = true },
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
    }

    override fun onResume() {
        super.onResume()
        // 다시 앞으로 나오면 다른 폰에서 온 변경을 확인합니다.
        viewModel.refreshNow()
    }
}
