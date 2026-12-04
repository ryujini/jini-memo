package com.jinisoft.jinimemo.ui

import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jinisoft.jinimemo.data.BlockItem
import com.jinisoft.jinimemo.data.InkPoint
import com.jinisoft.jinimemo.data.InkStroke
import com.jinisoft.jinimemo.data.MediaItem
import com.jinisoft.jinimemo.data.MediaType
import com.jinisoft.jinimemo.data.Note
import com.jinisoft.jinimemo.data.NoteText
import com.jinisoft.jinimemo.media.AttachmentStore
import com.jinisoft.jinimemo.media.AudioPlayer
import com.jinisoft.jinimemo.media.BlockStore

/**
 * 메모 화면.
 *
 * 오른쪽이 편집 화면이고, 왼쪽 목록은 플로팅 카드로 떠 있습니다.
 * 목록이 떠 있을 때 오른쪽 편집 화면을 누르면 목록이 닫히고,
 * 왼쪽 위 목록 아이콘을 누르면 다시 열립니다.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotesScreen(
    state: NotesUiState,
    onTogglePanel: () -> Unit,
    onClosePanel: () -> Unit,
    onQueryChange: (String) -> Unit,
    onSelectNote: (String) -> Unit,
    onNewNote: () -> Unit,
    onDeleteNote: () -> Unit,
    onDeleteNoteById: (String) -> Unit,
    onTitleChange: (String) -> Unit,
    onBodyChange: (String, List<BlockItem>) -> Unit,
    onBodyCursor: (Int) -> Unit,
    onInsertVoice: () -> Unit,
    onInsertMedia: () -> Unit,
    onInsertFile: () -> Unit,
    onStopVoice: () -> Unit,
    onCancelVoice: () -> Unit,
    onRemoveBlock: (BlockItem) -> Unit,
    onPlayAudio: (BlockItem) -> Unit,
    onOpenSettings: () -> Unit,
    onSendNearby: () -> Unit,
    onToggleSpeak: () -> Unit,
    onPickMedia: () -> Unit,
    onRemoveAttachment: (Int) -> Unit,
    onSetWidgetNote: (String?) -> Unit,
    onRequestLock: (String) -> Unit,
    onRequestUnlock: (String) -> Unit,
    onSummarize: (String) -> Unit,
    onSchedule: (String) -> Unit,
    onCleanup: (String) -> Unit,
    onEditorMode: (EditorMode) -> Unit,
    onInkTool: (InkTool) -> Unit,
    onInkColor: (Int) -> Unit,
    onInkWidth: (Float) -> Unit,
    onAddStroke: (InkStroke) -> Unit,
    onErase: (Set<Int>) -> Unit,
    onLasso: (List<InkPoint>) -> Unit,
    onUndoInk: () -> Unit,
    onClearInk: () -> Unit,
    onConvertSelection: () -> Unit,
    onClearSelection: () -> Unit,
) {
    var moreOpen by remember { mutableStateOf(false) }
    var insertOpen by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current

    // 목록이 열리면 본문에서 포커스를 빼고 키보드를 내립니다.
    // clearFocus(force = true) 로 선택 핸들(물방울)까지 함께 사라지게 합니다.
    LaunchedEffect(state.panelOpen) {
        if (state.panelOpen) {
            focusManager.clearFocus(force = true)
            keyboard?.hide()
        }
    }

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                navigationIcon = {
                    IconButton(onClick = {
                        // 키보드가 올라온 채로 목록을 열면 목록이 작게 보여, 먼저 키보드와 커서를 없앱니다.
                        focusManager.clearFocus(force = true)
                        keyboard?.hide()
                        onTogglePanel()
                    }) {
                        Icon(Icons.Filled.Menu, contentDescription = "메모 목록 열기/닫기")
                    }
                },
                title = {
                    Column {
                        Text("지니메모", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            state.syncLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    // 본문을 읽어 줍니다(다시 누르면 멈춤). 앱바의 다른 아이콘과 같은 벡터 아이콘을 씁니다.
                    IconButton(onClick = onToggleSpeak, enabled = state.selectedId != null) {
                        Icon(
                            imageVector = if (state.ttsSpeaking) JiniIcons.Stop else JiniIcons.VolumeUp,
                            contentDescription = if (state.ttsSpeaking) "읽어 주기 멈춤" else "본문 읽어 주기",
                        )
                    }
                    IconButton(onClick = onNewNote) {
                        Icon(Icons.Filled.Add, contentDescription = "새 메모")
                    }
                    // 근거리로 보내기(v1.2.0): 지금 보고 있는 메모를 바로 앞 폰에 보냅니다.
                    IconButton(onClick = onSendNearby, enabled = state.selectedId != null) {
                        Icon(Icons.Filled.Send, contentDescription = "근거리로 보내기")
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Filled.Settings, contentDescription = "설정")
                    }
                    Box {
                        IconButton(onClick = { moreOpen = true }) {
                            Icon(Icons.Filled.MoreVert, contentDescription = "더 보기")
                        }
                        DropdownMenu(expanded = moreOpen, onDismissRequest = { moreOpen = false }) {
                            val current = state.notes.firstOrNull { it.id == state.selectedId }
                            // 메뉴는 글자 크기·길이·아이콘 자리를 모두 같게 맞춥니다(MemoMenuItem).
                            MemoMenuItem(
                                label = "본문에 넣기",
                                icon = Icons.Filled.Add,
                                onClick = {
                                    moreOpen = false
                                    insertOpen = true
                                },
                            )
                            MemoMenuItem(
                                label = "사진 줄에 붙이기",
                                icon = Icons.Filled.Add,
                                onClick = {
                                    moreOpen = false
                                    onPickMedia()
                                },
                            )
                            if (current != null) {
                                MemoMenuItem(
                                    label = "AI 본문 정리",
                                    icon = Icons.Filled.Edit,
                                    onClick = {
                                        moreOpen = false
                                        onCleanup(current.id)
                                    },
                                )
                                val pinned = state.widgetNoteId == current.id
                                MemoMenuItem(
                                    label = if (pinned) "위젯 고정 해제" else "위젯에 고정",
                                    icon = Icons.Filled.Star,
                                    onClick = {
                                        moreOpen = false
                                        onSetWidgetNote(if (pinned) null else current.id)
                                    },
                                )
                                MemoMenuItem(
                                    label = if (current.isLocked) "암호 잠금 해제" else "암호 잠금",
                                    icon = Icons.Filled.Lock,
                                    onClick = {
                                        moreOpen = false
                                        if (current.isLocked) onRequestUnlock(current.id) else onRequestLock(current.id)
                                    },
                                )
                            }
                            MemoMenuItem(
                                label = "이 메모 삭제",
                                icon = Icons.Filled.Delete,
                                danger = true,
                                onClick = {
                                    moreOpen = false
                                    onDeleteNote()
                                },
                            )
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        Box(Modifier.fillMaxSize().padding(innerPadding)) {
            NoteEditor(
                state = state,
                onTitleChange = onTitleChange,
                onBodyChange = onBodyChange,
                onBodyCursor = onBodyCursor,
                onOpenInsert = { insertOpen = true },
                onStopVoice = onStopVoice,
                onCancelVoice = onCancelVoice,
                onRemoveBlock = onRemoveBlock,
                onPlayAudio = onPlayAudio,
                onEditorMode = onEditorMode,
                onInkTool = onInkTool,
                onInkColor = onInkColor,
                onInkWidth = onInkWidth,
                onAddStroke = onAddStroke,
                onErase = onErase,
                onLasso = onLasso,
                onUndoInk = onUndoInk,
                onClearInk = onClearInk,
                onConvertSelection = onConvertSelection,
                onClearSelection = onClearSelection,
                onPickMedia = onPickMedia,
                onRemoveAttachment = onRemoveAttachment,
            )

            if (state.panelOpen) {
                // 목록 바깥(오른쪽 메모 영역)을 누르면 목록이 닫힙니다.
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.14f))
                        .pointerInput(Unit) { detectTapGestures { onClosePanel() } }
                )
                NoteListPanel(
                    state = state,
                    onClose = onClosePanel,
                    onQueryChange = onQueryChange,
                    onSelectNote = onSelectNote,
                    onNewNote = onNewNote,
                    onDeleteNoteById = onDeleteNoteById,
                    onRequestLock = onRequestLock,
                    onRequestUnlock = onRequestUnlock,
                    onSummarize = onSummarize,
                    onSchedule = onSchedule,
                    onCleanup = onCleanup,
                )
            }

            // 드라이브에서 메모를 처음 불러오는 동안 로딩을 보여 줍니다.
            if (state.loadingFromDrive) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(22.dp),
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 8.dp),
                ) {
                    Row(
                        Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                        Spacer(Modifier.size(10.dp))
                        Text(
                            "메모 불러오는 중...",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
            }
            // 본문에 넣을 것 고르는 메뉴(본문을 꾹 누르거나 ＋ 삽입/더 보기에서).
            if (insertOpen) {
                InsertSheet(
                    onDismiss = { insertOpen = false },
                    onVoice = {
                        insertOpen = false
                        onInsertVoice()
                    },
                    onMedia = {
                        insertOpen = false
                        onInsertMedia()
                    },
                    onFile = {
                        insertOpen = false
                        onInsertFile()
                    },
                )
            }
        }
    }
}

@Composable
private fun memoFieldColors() = TextFieldDefaults.colors(
    focusedContainerColor = Color.Transparent,
    unfocusedContainerColor = Color.Transparent,
    disabledContainerColor = Color.Transparent,
    focusedIndicatorColor = Color.Transparent,
    unfocusedIndicatorColor = Color.Transparent,
    disabledIndicatorColor = Color.Transparent,
)

@Composable
private fun NoteEditor(
    state: NotesUiState,
    onTitleChange: (String) -> Unit,
    onBodyChange: (String, List<BlockItem>) -> Unit,
    onBodyCursor: (Int) -> Unit,
    onOpenInsert: () -> Unit,
    onStopVoice: () -> Unit,
    onCancelVoice: () -> Unit,
    onRemoveBlock: (BlockItem) -> Unit,
    onPlayAudio: (BlockItem) -> Unit,
    onEditorMode: (EditorMode) -> Unit,
    onInkTool: (InkTool) -> Unit,
    onInkColor: (Int) -> Unit,
    onInkWidth: (Float) -> Unit,
    onAddStroke: (InkStroke) -> Unit,
    onErase: (Set<Int>) -> Unit,
    onLasso: (List<InkPoint>) -> Unit,
    onUndoInk: () -> Unit,
    onClearInk: () -> Unit,
    onConvertSelection: () -> Unit,
    onClearSelection: () -> Unit,
    onPickMedia: () -> Unit,
    onRemoveAttachment: (Int) -> Unit,
) {
    val context = LocalContext.current
    var viewerIndex by remember { mutableStateOf<Int?>(null) }
    var playerIndex by remember { mutableStateOf<Int?>(null) }
    var blockPhoto by remember { mutableStateOf<BlockItem?>(null) }
    var blockVideo by remember { mutableStateOf<Pair<BlockItem, java.io.File>?>(null) }
    val audio by AudioPlayer.state.collectAsStateWithLifecycle()

    // 잠긴 메모는 내용을 가리고, 목록에서 암호를 넣어야 볼 수 있게 합니다.
    if (!state.currentReadable) {
        LockedNoteNotice()
        return
    }

    fun openAttachment(index: Int) {
        val item = state.attachments.getOrNull(index) ?: return
        if (item.isVideo) {
            if (AttachmentStore.videoFile(context, item) == null) {
                Toast.makeText(context, "이 폰에 동영상 파일이 없습니다.", Toast.LENGTH_SHORT).show()
            } else {
                playerIndex = index
            }
        } else {
            viewerIndex = index
        }
    }

    fun openBlock(item: BlockItem) {
        when {
            item.isAudio -> onPlayAudio(item)
            item.isPhoto -> blockPhoto = item
            item.isVideo -> {
                val file = BlockStore.fileOf(context, item)
                if (file == null) {
                    Toast.makeText(context, "이 폰에 동영상 파일이 없습니다.", Toast.LENGTH_SHORT).show()
                } else {
                    blockVideo = item to file
                }
            }
            else -> if (!BlockStore.open(context, item)) {
                Toast.makeText(context, "이 파일을 열 수 있는 앱이 없습니다.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp)
    ) {
        TextField(
            value = state.title,
            onValueChange = onTitleChange,
            modifier = Modifier.fillMaxWidth(),
            textStyle = MaterialTheme.typography.headlineSmall,
            placeholder = {
                Text(
                    "제목",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                )
            },
            colors = memoFieldColors(),
            maxLines = 3,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
        ) {
            Text(
                text = state.savedAt?.let { "자동 저장됨 · ${formatSavedTime(it)}" } ?: "새 메모",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (state.currentLocked) {
                Spacer(Modifier.size(6.dp))
                Text("🔒", fontSize = 11.sp)
            }
            Spacer(Modifier.weight(1f))
            // 글 / 손글씨 전환
            ModeButton("글", state.editorMode == EditorMode.TEXT) { onEditorMode(EditorMode.TEXT) }
            Spacer(Modifier.size(4.dp))
            ModeButton("손글씨", state.editorMode == EditorMode.INK) { onEditorMode(EditorMode.INK) }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        // 붙인 사진·동영상: 누르면 크게 보기(동영상은 재생), 꾹 누르면 메뉴.
        if (state.attachments.isNotEmpty()) {
            AttachmentStrip(
                items = state.attachments,
                onAdd = onPickMedia,
                onOpen = { index -> openAttachment(index) },
                onDelete = onRemoveAttachment,
                onCopy = { index ->
                    val item = state.attachments.getOrNull(index)
                    if (item != null) {
                        val copied = if (item.isVideo) {
                            AttachmentStore.copyVideoToClipboard(context, item)
                        } else {
                            AttachmentStore.copyPhotoToClipboard(context, item)
                        }
                        Toast.makeText(
                            context,
                            if (copied) "복사했습니다. 다른 앱에 붙여넣으세요." else "복사하지 못했습니다.",
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                },
                onShare = { index ->
                    val item = state.attachments.getOrNull(index)
                    if (item != null && !AttachmentStore.share(context, item)) {
                        Toast.makeText(context, "공유할 수 있는 앱을 찾지 못했습니다.", Toast.LENGTH_SHORT).show()
                    }
                },
            )
        }

        if (state.editorMode == EditorMode.TEXT) {
            // 본문: 글자 칸과 음성·사진·동영상·첨부 카드를 넣은 자리에 그립니다.
            if (state.transcribingId != null) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
                ) {
                    Row(
                        Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(13.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                        Spacer(Modifier.size(8.dp))
                        Text(
                            "음성 메모를 받아쓰는 중…",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
            }
            InlineBodyEditor(
                content = state.content,
                blocks = state.blocks,
                modifier = Modifier.fillMaxWidth().weight(1f),
                audio = audio,
                focus = state.cursorFocus,
                onBodyChange = onBodyChange,
                onCursorChange = onBodyCursor,
                onLongPress = onOpenInsert,
                onPlayAudio = onPlayAudio,
                onOpenBlock = { item -> openBlock(item) },
                onDeleteBlock = onRemoveBlock,
                onShareBlock = { item ->
                    if (!BlockStore.share(context, item)) {
                        Toast.makeText(context, "공유할 수 있는 앱을 찾지 못했습니다.", Toast.LENGTH_SHORT).show()
                    }
                },
            )
            if (state.recording) {
                RecordingBar(
                    startedAt = state.recordingStartedAt,
                    onStop = onStopVoice,
                    onCancel = onCancelVoice,
                )
            }
            Row(
                Modifier.fillMaxWidth().padding(bottom = 6.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                InsertButton(onClick = onOpenInsert)
            }
        } else {
            Box(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(top = 8.dp),
            ) {
                HandwritingCanvas(
                    strokes = state.strokes,
                    selected = state.selectedStrokes,
                    tool = state.inkTool,
                    color = state.inkColor,
                    width = state.inkWidth,
                    onStroke = onAddStroke,
                    onErase = onErase,
                    onLasso = onLasso,
                    modifier = Modifier.fillMaxSize(),
                )
                state.busyLabel?.let { label ->
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 10.dp),
                    ) {
                        Row(
                            Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(13.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                            Spacer(Modifier.size(8.dp))
                            Text(
                                label,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        }
                    }
                }
            }
            InkToolbar(
                tool = state.inkTool,
                color = state.inkColor,
                width = state.inkWidth,
                hasStrokes = state.strokes.isNotEmpty(),
                hasSelection = state.selectedStrokes.isNotEmpty(),
                selectedCount = state.selectedStrokes.size,
                busy = state.busyLabel != null,
                onTool = onInkTool,
                onColor = onInkColor,
                onWidth = onInkWidth,
                onUndo = onUndoInk,
                onClear = onClearInk,
                onConvertSelection = onConvertSelection,
                onClearSelection = onClearSelection,
            )
        }

        // 크게 보기(사진) / 재생(동영상)
        viewerIndex?.let { index ->
            state.attachments.getOrNull(index)?.let { item ->
                PhotoViewerDialog(item = item, onDismiss = { viewerIndex = null })
            }
        }
        playerIndex?.let { index ->
            state.attachments.getOrNull(index)?.let { item ->
                AttachmentStore.videoFile(context, item)?.let { file ->
                    VideoPlayerDialog(item = item, file = file, onDismiss = { playerIndex = null })
                }
            }
        }
        // 본문에 넣은 사진·동영상 크게 보기(재생)
        blockPhoto?.let { item ->
            PhotoViewerDialog(
                item = MediaItem(MediaType.PHOTO, base64 = item.base64),
                onDismiss = { blockPhoto = null },
            )
        }
        blockVideo?.let { (item, file) ->
            VideoPlayerDialog(
                item = MediaItem(
                    type = MediaType.VIDEO,
                    base64 = item.base64,
                    file = item.file,
                    durationMs = item.durationMs,
                ),
                file = file,
                onDismiss = { blockVideo = null },
            )
        }
    }
}

/** 잠겨 있어 아직 내용을 보여 줄 수 없는 메모 자리에 보여 주는 안내. */
@Composable
private fun LockedNoteNotice() {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("🔒", fontSize = 40.sp)
        Spacer(Modifier.height(10.dp))
        Text(
            "잠긴 메모입니다",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            "목록에서 이 메모를 눌러 암호를 넣으면 볼 수 있습니다.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun ModeButton(label: String, active: Boolean, onClick: () -> Unit) {
    Surface(
        color = if (active) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
        shape = RoundedCornerShape(9.dp),
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
        )
    }
}

/** 왼쪽에 떠 있는 메모 목록 카드(검색 포함). */
@Composable
private fun NoteListPanel(
    state: NotesUiState,
    onClose: () -> Unit,
    onQueryChange: (String) -> Unit,
    onSelectNote: (String) -> Unit,
    onNewNote: () -> Unit,
    onDeleteNoteById: (String) -> Unit,
    onRequestLock: (String) -> Unit,
    onRequestUnlock: (String) -> Unit,
    onSummarize: (String) -> Unit,
    onSchedule: (String) -> Unit,
    onCleanup: (String) -> Unit,
) {
    val notes = state.visibleNotes

    Box(Modifier.fillMaxSize()) {
        Card(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 8.dp, top = 10.dp, bottom = 10.dp)
                .fillMaxHeight()
                .widthIn(max = 340.dp)
                .fillMaxWidth(0.9f),
            shape = RoundedCornerShape(topEnd = 26.dp, bottomEnd = 26.dp, topStart = 10.dp, bottomStart = 10.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 14.dp),
        ) {
            Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                ) {
                    Text(
                        "메모",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.size(6.dp))
                    Text(
                        text = if (state.searchActive) "${notes.size}개 찾음" else "${notes.size}개",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = onClose) {
                        Icon(Icons.Filled.Menu, contentDescription = "목록 닫기")
                    }
                }

                // 검색: 제목·본문·손글씨/사진에서 읽은 글자로 목록을 바로 거릅니다.
                OutlinedTextField(
                    value = state.query,
                    onValueChange = onQueryChange,
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = {
                        if (state.query.isNotEmpty()) {
                            TextButton(onClick = { onQueryChange("") }) { Text("지우기") }
                        }
                    },
                    placeholder = { Text("제목·내용·손글씨 검색") },
                    textStyle = MaterialTheme.typography.bodyMedium,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                )

                FilledTonalButton(
                    onClick = onNewNote,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text("새 메모")
                }

                HorizontalDivider(
                    modifier = Modifier.padding(top = 8.dp),
                    color = MaterialTheme.colorScheme.outlineVariant,
                )

                if (notes.isEmpty()) {
                    Column(
                        Modifier.weight(1f).fillMaxWidth().padding(24.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = if (state.searchActive) "‘${state.query.trim()}’ 검색 결과가 없습니다" else "메모가 없습니다",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (!state.searchActive) {
                            Text(
                                "새 메모를 만들어 보세요.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        Modifier.weight(1f).fillMaxWidth().padding(vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        items(notes, key = { it.id }) { note ->
                            NoteRow(
                                note = note,
                                selected = note.id == state.selectedId,
                                onClick = { onSelectNote(note.id) },
                                onSummarize = { onSummarize(note.id) },
                                onSchedule = { onSchedule(note.id) },
                                onCleanup = { onCleanup(note.id) },
                                onLockToggle = {
                                    if (note.isLocked) onRequestUnlock(note.id) else onRequestLock(note.id)
                                },
                                onDelete = { onDeleteNoteById(note.id) },
                            )
                        }
                        item { Spacer(Modifier.height(12.dp)) }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NoteRow(
    note: Note,
    selected: Boolean,
    onClick: () -> Unit,
    onSchedule: () -> Unit,
    onSummarize: () -> Unit,
    onCleanup: () -> Unit,
    onLockToggle: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val background = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
    Box {
        Surface(
            color = background,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(onClick = onClick, onLongClick = { menuOpen = true }),
        ) {
            Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = NoteText.displayTitle(note),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (note.isLocked) {
                        Icon(
                            Icons.Filled.Lock,
                            contentDescription = "잠긴 메모",
                            modifier = Modifier.padding(start = 4.dp).size(14.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                    if (note.hasInk) {
                        Text(" ✍", fontSize = 12.sp)
                    }
                    if (note.image.isNotBlank()) {
                        Text(" 🖼", fontSize = 12.sp)
                    }
                    if (note.hasVideo) {
                        Text(" 🎬", fontSize = 12.sp)
                    }
                }
                val preview = NoteText.preview(note)
                if (preview != NoteText.EMPTY_PREVIEW) {
                    Text(
                        text = preview,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                Text(
                    text = formatListTime(note.updatedAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            MemoMenuItem(
                label = "일정 등록",
                icon = Icons.Filled.DateRange,
                onClick = {
                    menuOpen = false
                    onSchedule()
                },
            )
            MemoMenuItem(
                label = "AI 본문 정리",
                icon = Icons.Filled.Edit,
                onClick = {
                    menuOpen = false
                    onCleanup()
                },
            )
            MemoMenuItem(
                label = "AI 본문 요약",
                icon = Icons.Filled.Edit,
                onClick = {
                    menuOpen = false
                    onSummarize()
                },
            )
            MemoMenuItem(
                label = if (note.isLocked) "암호 잠금 해제" else "암호 잠금",
                icon = Icons.Filled.Lock,
                onClick = {
                    menuOpen = false
                    onLockToggle()
                },
            )
            MemoMenuItem(
                label = "삭제",
                icon = Icons.Filled.Delete,
                danger = true,
                onClick = {
                    menuOpen = false
                    onDelete()
                },
            )
        }
    }
}

/**
 * ⋮ 메뉴·꾹 누르기 메뉴의 한 줄 (v1.1.8).
 *
 * 메뉴마다 글자 길이와 크기가 달라 들쭉날쭉해 보이던 것을 맞춥니다.
 * - 글자는 모두 같은 크기(bodyMedium), 한 줄, 폭이 비슷하게 짧은 이름만 씁니다.
 * - 아이콘을 모두 같은 자리·같은 크기(18dp)로 넣어, 글자가 시작하는 위치를 맞춥니다.
 * - '삭제'처럼 되돌리기 어려운 항목은 빨간 글자로.
 */
@Composable
private fun MemoMenuItem(
    label: String,
    icon: ImageVector?,
    danger: Boolean = false,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        text = {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (danger) FontWeight.Medium else FontWeight.Normal,
                color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        leadingIcon = icon?.let { vector ->
            {
                Icon(
                    imageVector = vector,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        onClick = onClick,
    )
}
