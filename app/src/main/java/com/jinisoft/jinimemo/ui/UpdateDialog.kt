package com.jinisoft.jinimemo.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * 새 버전을 미리 받아 둔 뒤 앱 안에 띄우는 창(v1.1.6).
 *
 * "업데이트"를 누르면 기다림 없이 바로 안드로이드 설치 화면이 열립니다.
 * "나중에"를 누르면 그 버전은 다시 묻지 않습니다(더 새 버전이 나오면 다시 물어봅니다).
 */
@Composable
fun UpdateReadyDialog(
    version: String,
    onUpdate: () -> Unit,
    onLater: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onLater,
        title = {
            Text("새 버전(v$version)이 준비됐어요", fontWeight = FontWeight.SemiBold)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("지금 바로 업데이트할까요? 미리 받아 두어서 기다리지 않아도 됩니다.")
                Text(
                    "'나중에'를 누르면 이 버전은 다시 묻지 않습니다. 설정 › 최신 버전에서 언제든 설치할 수 있어요.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onUpdate) { Text("업데이트") }
        },
        dismissButton = {
            TextButton(onClick = onLater) { Text("나중에") }
        },
    )
}
