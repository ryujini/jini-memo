package com.jinisoft.jinimemo.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Create
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp

/** 클립보드에 글자를 복사하고 안내 문구를 돌려줍니다. */
fun copyToClipboard(context: Context, label: String, text: String): Boolean = try {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
    true
} catch (e: Exception) {
    false
}

/** 암호를 넣는 창. 잠그기(두 번 입력) / 잠금 해제 / 잠긴 메모 열기. */
@Composable
fun PinPromptDialog(
    prompt: PinPrompt,
    onDismiss: () -> Unit,
    onLock: (pin: String, confirm: String) -> Unit,
    onRemoveLock: (pin: String) -> Unit,
    onOpen: (pin: String) -> Unit,
) {
    var pin by remember(prompt.noteId, prompt.mode) { mutableStateOf("") }
    var confirm by remember(prompt.noteId, prompt.mode) { mutableStateOf("") }

    val title = when (prompt.mode) {
        PinMode.LOCK -> "암호 걸기"
        PinMode.UNLOCK -> "암호 풀기"
        PinMode.OPEN -> "잠긴 메모"
    }
    val description = when (prompt.mode) {
        PinMode.LOCK -> "이 메모를 열 때 물어볼 암호(4~8자리 숫자)를 정해 주세요. 목록에는 자물쇠가 표시됩니다."
        PinMode.UNLOCK -> "이 메모의 암호를 풀려면 지금 암호를 넣어 주세요."
        PinMode.OPEN -> "이 메모는 암호로 잠겨 있습니다. 암호를 넣어 주세요."
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (prompt.title.isNotBlank()) {
                    Text(prompt.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                }
                Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(
                    value = pin,
                    onValueChange = { value -> if (value.length <= 8 && value.all { it.isDigit() }) pin = value },
                    label = { Text("암호") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (prompt.mode == PinMode.LOCK) {
                    OutlinedTextField(
                        value = confirm,
                        onValueChange = { value -> if (value.length <= 8 && value.all { it.isDigit() }) confirm = value },
                        label = { Text("암호 한 번 더") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (prompt.error != null) {
                    Text(prompt.error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    when (prompt.mode) {
                        PinMode.LOCK -> onLock(pin, confirm)
                        PinMode.UNLOCK -> onRemoveLock(pin)
                        PinMode.OPEN -> onOpen(pin)
                    }
                }
            ) {
                Text(
                    when (prompt.mode) {
                        PinMode.LOCK -> "잠그기"
                        PinMode.UNLOCK -> "잠금 풀기"
                        PinMode.OPEN -> "열기"
                    }
                )
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("취소") } },
    )
}

/** AI 요약 결과 팝업. '본문에 적용'을 누르면 메모 본문이 요약으로 바뀝니다. */
@Composable
fun SummaryDialogView(
    dialog: SummaryDialog,
    onDismiss: () -> Unit,
    onApply: () -> Unit,
) {
    val context = LocalContext.current
    var copied by remember(dialog.text) { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("AI 본문 요약", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    dialog.engine,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                when {
                    dialog.loading -> Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text(
                            "  요약하는 중…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    dialog.error != null -> Text(
                        dialog.error,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                    else -> Text(
                        dialog.text.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier
                            .heightIn(max = 320.dp)
                            .verticalScroll(rememberScrollState()),
                    )
                }
                if (!dialog.loading && dialog.text != null) {
                    TextButton(onClick = {
                        copied = copyToClipboard(context, "지니메모 요약", dialog.text!!)
                    }) { Text(if (copied) "복사했습니다" else "복사") }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onApply, enabled = !dialog.loading && dialog.text != null) {
                Text("본문에 적용")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("닫기") } },
    )
}

/** 손글씨에서 읽은 글자를 보여 주는 팝업. 인식된 글씨만 보여 주고 클립보드로 복사합니다. */
@Composable
fun OcrDialogView(
    dialog: OcrDialog,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var copied by remember(dialog.text) { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        // 제목 없이 읽은 글자만 깔끔하게 보여 줍니다.
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(top = 6.dp),
            ) {
                when {
                    dialog.loading -> Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text(
                            "  글자를 읽는 중…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    dialog.error != null -> Text(
                        dialog.error,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                    else -> Text(
                        dialog.text.orEmpty(),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier
                            .heightIn(max = 320.dp)
                            .verticalScroll(rememberScrollState()),
                    )
                }
            }
        },
        // '클립보드 복사'와 '닫기'를 한 줄에 나란히, 아이콘을 붙인 버튼으로.
        confirmButton = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            ) {
                if (!dialog.loading && !dialog.text.isNullOrBlank()) {
                    FilledTonalButton(
                        onClick = {
                            copied = copyToClipboard(context, "지니메모 손글씨", dialog.text!!)
                        },
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    ) {
                        Icon(
                            Icons.Filled.Create,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp),
                        )
                        Spacer(Modifier.size(6.dp))
                        Text(if (copied) "복사했습니다" else "클립보드 복사")
                    }
                }
                TextButton(
                    onClick = onDismiss,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = null,
                        modifier = Modifier.size(17.dp),
                    )
                    Spacer(Modifier.size(6.dp))
                    Text("닫기")
                }
            }
        },
    )
}
