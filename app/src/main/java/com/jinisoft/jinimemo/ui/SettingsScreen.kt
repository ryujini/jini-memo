package com.jinisoft.jinimemo.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.jinisoft.jinimemo.BuildConfig
import com.jinisoft.jinimemo.sync.SyncState

/** 설정 화면: 구글 계정 로그인/로그아웃과 드라이브 동기화 상태. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    state: NotesUiState,
    onBack: () -> Unit,
    onSignIn: () -> Unit,
    onSignOut: () -> Unit,
    onReconnect: () -> Unit,
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "뒤로")
                    }
                },
                title = { Text("설정", fontWeight = FontWeight.SemiBold) },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SettingsCard(title = "Google 계정") {
                if (state.accountEmail != null) {
                    Text(
                        text = state.accountEmail,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        text = "로그인되어 있습니다. 메모는 이 계정의 Google 드라이브(앱 전용 폴더)에 저장되어, 같은 계정으로 로그인한 다른 폰에서도 그대로 보입니다.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(top = 4.dp),
                    ) {
                        OutlinedButton(onClick = onReconnect, enabled = !state.signingIn) {
                            Text("드라이브 다시 연결")
                        }
                        TextButton(onClick = onSignOut) {
                            Text("로그아웃")
                        }
                    }
                } else {
                    Text(
                        text = "로그인하지 않으면 메모는 이 폰에만 저장됩니다. Google 계정으로 로그인하면 메모가 내 드라이브에 저장되어 다른 폰과 자동으로 맞춰집니다.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(
                        onClick = onSignIn,
                        enabled = !state.signingIn,
                        modifier = Modifier.padding(top = 4.dp),
                    ) {
                        if (state.signingIn) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                            Spacer(Modifier.size(8.dp))
                            Text("로그인 중…")
                        } else {
                            Text("Google로 로그인")
                        }
                    }
                }
            }

            SettingsCard(title = "동기화") {
                SettingRow("상태", state.syncLabel)
                if (state.accountEmail != null) {
                    SettingRow(
                        "마지막 저장",
                        state.savedAt?.let { formatSavedTime(it) } ?: "아직 없음",
                    )
                    if (state.syncState == SyncState.ERROR) {
                        Text(
                            text = state.syncMessage ?: "동기화 중 문제가 생겼습니다. 잠시 뒤 다시 시도됩니다.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    Text(
                        text = "내 드라이브의 앱 전용 폴더(appDataFolder)에 jinimemo_notes.json 파일 하나로 저장합니다. 이 폴더는 지니메모만 볼 수 있고, 개발자 서버에는 메모가 저장되지 않습니다.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(
                        text = "로그인하면 이 폰에 있던 메모가 내 드라이브로 올라가고, 드라이브에 있던 메모는 폰으로 내려옵니다. 같은 메모는 더 최근에 고친 쪽이 남습니다.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            SettingsCard(title = "앱 정보") {
                SettingRow("버전", BuildConfig.VERSION_NAME)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SettingRow("패키지", "com.jinisoft.jinimemo")
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SettingRow("저장 위치", "내 Google 드라이브")
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SettingRow("개발자 서버", "사용 안 함")
            }
        }
    }
}

@Composable
private fun SettingsCard(title: String, content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
            )
            content()
        }
    }
}

@Composable
private fun SettingRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.weight(1f))
        Text(text = value, style = MaterialTheme.typography.bodyMedium)
    }
}
