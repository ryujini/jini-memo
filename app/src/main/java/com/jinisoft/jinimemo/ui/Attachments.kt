package com.jinisoft.jinimemo.ui

import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.jinisoft.jinimemo.data.Media
import com.jinisoft.jinimemo.data.MediaItem
import com.jinisoft.jinimemo.media.AttachmentStore
import java.io.File

/**
 * 메모에 붙인 사진·동영상 줄. 누르면 크게 보기(동영상은 재생), 꾹 누르면 오른쪽에 메뉴가 뜹니다.
 * 맨 끝의 `+` 로 사진·비디오를 더 붙일 수 있습니다.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AttachmentStrip(
    items: List<MediaItem>,
    modifier: Modifier = Modifier,
    onAdd: () -> Unit,
    onOpen: (Int) -> Unit,
    onDelete: (Int) -> Unit,
    onCopy: (Int) -> Unit,
    onShare: (Int) -> Unit,
) {
    var menuIndex by remember { mutableStateOf<Int?>(null) }
    val context = LocalContext.current

    LazyRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(vertical = 6.dp),
    ) {
        itemsIndexed(items) { index, item ->
            val missingVideo = item.isVideo && AttachmentStore.videoFile(context, item) == null
            Box {
                AttachmentThumb(
                    item = item,
                    missingVideo = missingVideo,
                    onClick = { onOpen(index) },
                    onLongClick = { menuIndex = index },
                )
                DropdownMenu(
                    expanded = menuIndex == index,
                    onDismissRequest = { menuIndex = null },
                    // 붙인 사진 오른쪽에 메뉴가 뜨게 합니다.
                    offset = DpOffset(x = 64.dp, y = 8.dp),
                ) {
                    DropdownMenuItem(
                        text = { Text(if (item.isVideo) "재생" else "크게 보기") },
                        leadingIcon = {
                            Icon(
                                if (item.isVideo) Icons.Filled.PlayArrow else Icons.Filled.Search,
                                contentDescription = null,
                            )
                        },
                        onClick = {
                            menuIndex = null
                            onOpen(index)
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(if (item.isVideo) "동영상 주소 복사" else "복사하기") },
                        leadingIcon = { Icon(Icons.Filled.Create, contentDescription = null) },
                        onClick = {
                            menuIndex = null
                            onCopy(index)
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("공유") },
                        leadingIcon = { Icon(Icons.Filled.Share, contentDescription = null) },
                        onClick = {
                            menuIndex = null
                            onShare(index)
                        },
                    )
                    DropdownMenuItem(
                        text = { Text("삭제") },
                        leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                        onClick = {
                            menuIndex = null
                            onDelete(index)
                        },
                    )
                }
            }
        }
        if (items.size < Media.MAX_ITEMS) {
            item {
                Box(
                    Modifier
                        .size(88.dp)
                        .border(
                            1.dp,
                            MaterialTheme.colorScheme.outlineVariant,
                            RoundedCornerShape(12.dp),
                        )
                        .combinedClickable(onClick = onAdd, onLongClick = onAdd),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Filled.Add,
                        contentDescription = "사진·비디오 더 붙이기",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AttachmentThumb(
    item: MediaItem,
    missingVideo: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val bitmap = remember(item.base64) { AttachmentStore.bitmapOf(item) }
    Box(
        Modifier
            .size(88.dp)
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = if (item.isVideo) "붙인 동영상" else "붙인 사진",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                if (item.isVideo) Icons.Filled.PlayArrow else Icons.Filled.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (item.isVideo) {
            // 재생 표시(가운데 동그라미) + 길이 배지
            Box(
                Modifier
                    .size(30.dp)
                    .background(Color.Black.copy(alpha = 0.42f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Filled.PlayArrow,
                    contentDescription = "동영상 재생",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp),
                )
            }
            val label = Media.durationLabel(item.durationMs)
            if (label.isNotEmpty()) {
                Text(
                    label,
                    color = Color.White,
                    fontSize = 10.sp,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(4.dp)
                        .background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 4.dp, vertical = 1.dp),
                )
            }
            if (missingVideo) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(3.dp)
                        .background(Color.Black.copy(alpha = 0.55f), CircleShape)
                        .padding(2.dp),
                ) {
                    Icon(
                        Icons.Filled.Warning,
                        contentDescription = "이 폰에 동영상 파일이 없습니다",
                        tint = Color(0xFFFFD180),
                        modifier = Modifier.size(13.dp),
                    )
                }
            }
        }
    }
}

/** 사진을 화면 가득 크게 봅니다. 누르면 닫힙니다. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PhotoViewerDialog(item: MediaItem, onDismiss: () -> Unit) {
    val bitmap = remember(item.base64) { AttachmentStore.bitmapOf(item) }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black)
                .combinedClickable(onClick = onDismiss, onLongClick = {}),
            contentAlignment = Alignment.Center,
        ) {
            if (bitmap != null) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = "사진 크게 보기",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().padding(8.dp),
                )
            } else {
                Text("사진을 열지 못했습니다", color = Color.White)
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
            ) {
                Icon(Icons.Filled.Close, contentDescription = "닫기", tint = Color.White)
            }
        }
    }
}

/** 붙인 동영상을 앱 안에서 재생합니다(재생 막대 포함). */
@Composable
fun VideoPlayerDialog(item: MediaItem, file: File, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = Color(0xFF161412),
            shape = RoundedCornerShape(18.dp),
        ) {
            Column {
                Row(
                    Modifier.fillMaxWidth().padding(start = 14.dp, top = 8.dp, end = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "동영상",
                        color = Color(0xFFEDE2D8),
                        fontWeight = FontWeight.SemiBold,
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.weight(1f),
                    )
                    val label = Media.durationLabel(item.durationMs)
                    if (label.isNotEmpty()) {
                        Text(label, color = Color(0xFFCDBFB2), fontSize = 11.sp)
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, contentDescription = "닫기", tint = Color(0xFFEDE2D8))
                    }
                }
                AndroidView(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(240.dp),
                    factory = { context ->
                        VideoView(context).apply {
                            val controller = MediaController(context)
                            controller.setAnchorView(this)
                            setMediaController(controller)
                            setVideoPath(file.absolutePath)
                            setOnPreparedListener { player ->
                                player.isLooping = false
                                start()
                            }
                        }
                    },
                )
                Spacer(Modifier.height(4.dp))
            }
        }
    }
}
