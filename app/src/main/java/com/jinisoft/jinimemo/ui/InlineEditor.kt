package com.jinisoft.jinimemo.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.jinisoft.jinimemo.data.BlockItem
import com.jinisoft.jinimemo.data.Blocks
import com.jinisoft.jinimemo.media.AudioPlayback
import com.jinisoft.jinimemo.media.BlockStore
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 메모 본문 편집기 (v1.1.6).
 *
 * 본문을 음성 메모·사진·동영상·첨부파일 자리에서 잘라, 글자 칸과 첨부 카드를 번갈아 그립니다.
 * 그래서 첨부가 넣은 자리에 그대로 보이고, 그 자리에서 바로 재생·열기·삭제할 수 있습니다.
 * 글자를 치면 [Blocks.replaceText] 가 본문과 첨부 위치를 함께 다시 계산합니다.
 *
 * 본문을 꾹 누르면 [onLongPress] 로 삽입 메뉴를 엽니다(글자 고르기와 함께 동작하도록
 * 손 떼기·스크롤 같은 '다른 동작'이 먼저 일어나면 열지 않습니다).
 */
@Composable
fun InlineBodyEditor(
    content: String,
    blocks: List<BlockItem>,
    modifier: Modifier = Modifier,
    audio: AudioPlayback? = null,
    /** 받아쓴 글자 뒤로 커서를 옮겨 달라는 요청(음성 블록을 넣은 직후). */
    focus: CursorFocus? = null,
    placeholder: String = "내용을 입력하세요",
    onBodyChange: (String, List<BlockItem>) -> Unit,
    onCursorChange: (Int) -> Unit,
    onLongPress: () -> Unit,
    onPlayAudio: (BlockItem) -> Unit,
    onOpenBlock: (BlockItem) -> Unit,
    onDeleteBlock: (BlockItem) -> Unit,
    onShareBlock: (BlockItem) -> Unit,
) {
    val segments = remember(content, blocks) { Blocks.segments(content, blocks) }
    val scroll = rememberScrollState()

    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(scroll)
            .padding(bottom = 12.dp)
    ) {
        var offset = 0
        segments.forEachIndexed { index, segment ->
            val block = segment.block
            if (block != null) {
                key("block-" + block.id) {
                    BlockCard(
                        item = block,
                        playing = audio?.id == block.id && audio.playing,
                        active = audio?.id == block.id,
                        onPlay = { onPlayAudio(block) },
                        onOpen = { onOpenBlock(block) },
                        onDelete = { onDeleteBlock(block) },
                        onShare = { onShareBlock(block) },
                    )
                }
            } else {
                val base = offset
                // 앞 첨부로 키를 잡아 두면, 글자를 쳐도 입력 칸이 새로 만들어지지 않습니다.
                val fieldKey = if (index == 0) "start" else "after-" + segments[index - 1].block?.id
                key(fieldKey) {
                    // 이 토막 안에 옮겨야 할 커서가 있으면 그 칸에 포커스를 줍니다.
                    val caret = focus?.takeIf { it.offset in base..(base + segment.text.length) }
                    BodyTextField(
                        text = segment.text,
                        baseOffset = base,
                        placeholder = if (segments.size == 1) placeholder else null,
                        focusToken = caret?.token,
                        focusCaret = caret?.let { (it.offset - base).coerceIn(0, segment.text.length) },
                        onChange = { newText ->
                            val (newContent, newBlocks) = Blocks.replaceText(segments, index, newText)
                            onBodyChange(newContent, newBlocks)
                        },
                        onCursor = onCursorChange,
                        onLongPress = onLongPress,
                    )
                }
                offset += segment.text.length
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

/** 본문 글자 토막 하나를 쓰는 칸. */
@Composable
private fun BodyTextField(
    text: String,
    baseOffset: Int,
    placeholder: String?,
    focusToken: Long? = null,
    focusCaret: Int? = null,
    onChange: (String) -> Unit,
    onCursor: (Int) -> Unit,
    onLongPress: () -> Unit,
) {
    var value by remember { mutableStateOf(TextFieldValue(text)) }
    val requester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    // 다른 폰에서 바뀌었거나 AI 요약으로 본문이 통째로 바뀌면 입력 칸도 따라갑니다.
    LaunchedEffect(text) {
        if (value.text != text) {
            value = TextFieldValue(text, TextRange(value.selection.end.coerceIn(0, text.length)))
        }
    }

    // 받아쓴 글자를 넣은 뒤: 커서를 그 아래 새 칸으로 옮기고 키보드를 올립니다.
    LaunchedEffect(focusToken) {
        val caret = focusCaret ?: return@LaunchedEffect
        if (focusToken == null) return@LaunchedEffect
        value = value.copy(selection = TextRange(caret.coerceIn(0, value.text.length)))
        requester.requestFocus()
        keyboard?.show()
    }

    BasicTextField(
        value = value,
        onValueChange = { changed ->
            value = changed
            onChange(changed.text)
            onCursor(baseOffset + changed.selection.end)
        },
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 30.dp)
            .focusRequester(requester)
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    // 손을 떼거나 스크롤처럼 다른 동작이 먼저 먹으면 취소, 가만히 누르고 있으면 열기.
                    val finishedEarly = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                        var done = false
                        while (!done) {
                            val event = awaitPointerEvent()
                            done = event.changes.none { it.pressed } ||
                                event.changes.any { it.isConsumed }
                        }
                        true
                    }
                    if (finishedEarly == null) onLongPress()
                }
            },
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        decorationBox = { innerTextField ->
            Box {
                if (value.text.isEmpty() && placeholder != null) {
                    Text(
                        placeholder,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                    )
                }
                innerTextField()
            }
        },
    )
}

/** 본문에 넣은 첨부 하나를 보여 주는 카드. 누르면 열기/재생, 오른쪽 단추로 재생·공유·삭제. */
@Composable
fun BlockCard(
    item: BlockItem,
    playing: Boolean,
    active: Boolean = false,
    onPlay: () -> Unit,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
    onShare: () -> Unit,
) {
    val badge = when {
        item.isAudio -> "🎤"
        item.isPhoto -> "🖼️"
        item.isVideo -> "🎬"
        else -> "📎"
    }
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp)
            .clickable(onClick = onOpen),
    ) {
        Row(
            Modifier.padding(start = 10.dp, top = 8.dp, end = 4.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(42.dp)
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.7f), RoundedCornerShape(11.dp)),
                contentAlignment = Alignment.Center,
            ) {
                val bitmap = if (item.isPhoto || item.isVideo) {
                    remember(item.id, item.base64) { BlockStore.bitmapOf(item) }
                } else {
                    null
                }
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Text(badge, fontSize = 19.sp)
                }
                if (item.isVideo) {
                    Box(
                        Modifier
                            .size(20.dp)
                            .background(Color.Black.copy(alpha = 0.42f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Filled.PlayArrow,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    Blocks.titleOf(item),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val subtitle = Blocks.subtitleOf(item)
                if (subtitle.isNotEmpty()) {
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (item.isAudio) {
                IconButton(onClick = onPlay) {
                    Icon(
                        imageVector = when {
                            playing -> JiniIcons.Pause
                            else -> Icons.Filled.PlayArrow
                        },
                        contentDescription = when {
                            playing -> "음성 메모 일시정지"
                            active -> "음성 메모 이어서 재생"
                            else -> "음성 메모 재생"
                        },
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            if (item.isFile) {
                IconButton(onClick = onShare) {
                    Icon(Icons.Filled.Share, contentDescription = "공유", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Filled.Delete, contentDescription = "본문에서 지우기", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}


/** 본문에 넣을 것을 고르는 메뉴(꾹 누르거나 `＋ 삽입` 을 누르면 열립니다). */
@Composable
fun InsertSheet(
    onDismiss: () -> Unit,
    onVoice: () -> Unit,
    onMedia: () -> Unit,
    onFile: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 3.dp,
        ) {
            Column(Modifier.padding(start = 18.dp, top = 18.dp, end = 18.dp, bottom = 10.dp)) {
                Text(
                    "본문에 넣기",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    "커서가 있던 자리에 들어갑니다. 본문을 꾹 눌러도 이 메뉴가 열립니다.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp, bottom = 10.dp),
                )
                InsertOption("🎤", "음성 메모 추가", "바로 녹음해서 그 자리에 넣기", onVoice)
                InsertOption("🖼️", "사진 / 비디오 추가", "여러 개를 한 번에 고를 수 있어요", onMedia)
                InsertOption("📎", "첨부파일 추가", "문서·파일을 넣고 눌러서 열기", onFile)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("취소") }
                }
            }
        }
    }
}

@Composable
private fun InsertOption(badge: String, title: String, description: String, onClick: () -> Unit) {
    Surface(
        color = Color.Transparent,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            Modifier.padding(vertical = 10.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(badge, fontSize = 20.sp)
            Spacer(Modifier.width(12.dp))
            Column {
                Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                Text(
                    description,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** 녹음 중임을 보여 주고, 넣기/취소를 고르는 줄. */
@Composable
fun RecordingBar(
    startedAt: Long,
    onStop: () -> Unit,
    onCancel: () -> Unit,
) {
    var seconds by remember(startedAt) { mutableStateOf(0L) }
    LaunchedEffect(startedAt) {
        while (true) {
            seconds = ((System.currentTimeMillis() - startedAt) / 1000L).coerceAtLeast(0L)
            delay(200L)
        }
    }
    val label = "%d:%02d".format(seconds / 60, seconds % 60)
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
    ) {
        Row(
            Modifier.padding(start = 14.dp, top = 6.dp, end = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(10.dp)
                    .background(MaterialTheme.colorScheme.error, CircleShape)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                "음성 메모 녹음 중 · $label",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onStop) { Text("넣기") }
            TextButton(onClick = onCancel) { Text("취소") }
        }
    }
}

/** 본문 아래에 두는 `＋ 삽입` 단추. */
@Composable
fun InsertButton(onClick: () -> Unit) {
    FilledTonalButton(
        onClick = onClick,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp, vertical = 6.dp),
    ) {
        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(4.dp))
        Text("삽입", style = MaterialTheme.typography.labelLarge)
    }
}
