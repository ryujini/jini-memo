package com.jinisoft.jinimemo.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.jinisoft.jinimemo.BuildConfig
import com.jinisoft.jinimemo.nearby.NearbySensitivity
import com.jinisoft.jinimemo.settings.AiModel
import com.jinisoft.jinimemo.settings.ThemeMode
import com.jinisoft.jinimemo.sync.SyncState
import com.jinisoft.jinimemo.update.UpdateChecker

/** 설정 화면: 계정·동기화, 인터넷, AI 모델, 테마, 최신 버전, 앱 정보. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    state: NotesUiState,
    onBack: () -> Unit,
    onSignIn: () -> Unit,
    onSignOut: () -> Unit,
    onReconnect: () -> Unit,
    onAiModel: (AiModel) -> Unit,
    onGeminiKey: (String) -> Unit,
    onTheme: (ThemeMode) -> Unit,
    onInternet: (Boolean) -> Unit,
    onNearbyReceive: (Boolean) -> Unit,
    onNearbySensitivity: (NearbySensitivity) -> Unit,
    onOpenOverlayPermission: () -> Unit,
    onCheckUpdate: () -> Unit,
    onInstallUpdate: () -> Unit,
    onOpenReleasePage: () -> Unit,
) {
    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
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
                        text = "내 드라이브의 앱 전용 폴더(appDataFolder)에 jinimemo_notes.json 파일 하나로 저장합니다. 손글씨 획과 사진도 이 파일에 함께 들어갑니다.",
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

            SettingsCard(title = "인터넷") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "외부 인터넷 연결 허용",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            if (state.internetAllowed) "켜짐 · 제미나이·드라이브 동기화·업데이트 확인·온라인 받아쓰기를 씁니다."
                            else "꺼짐 · 폰 안에서 되는 일만 합니다.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = state.internetAllowed, onCheckedChange = onInternet)
                }
                Text(
                    if (state.internetAllowed) {
                        "끄면 제미나이 API, Google 드라이브 동기화·로그인, 자동 업데이트 확인, 온라인 음성 받아쓰기, 온라인 읽어 주기, 손글씨 모델 내려받기가 모두 멈춥니다. 메모 쓰기·열기·편집·저장과 기본 요약은 그대로 됩니다."
                    } else {
                        "지금은 외부 인터넷 연결이 모두 막혀 있습니다. 메모 쓰기·열기·편집·저장, 기본 요약, 기기 읽어 주기는 그대로 되고, 제미나이·드라이브 동기화·업데이트 확인을 누르면 이 설정을 켜 달라는 안내가 나옵니다."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            SettingsCard(title = "근거리 전송") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "근거리 수신 대기",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            if (state.nearbyReceiveEnabled) "켜짐 · 앱을 닫아도 근처 폰의 메모를 받습니다."
                            else "꺼짐 · 켜면 블루투스로 들어오는 메모를 받습니다.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = state.nearbyReceiveEnabled, onCheckedChange = onNearbyReceive)
                }
                Text(
                    "같은 지니메모끼리 두 폰을 맞대고 보내면, 사진·손글씨·첨부까지 그대로 새 메모로 도착합니다. " +
                        "작은 메모는 블루투스로 바로, 사진·파일이 붙은 큰 메모는 Wi-Fi Direct 로 받습니다.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "찾는 거리(감도)",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                NearbySensitivity.entries.forEach { sensitivity ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .selectable(
                                selected = sensitivity == state.nearbySensitivity,
                                onClick = { onNearbySensitivity(sensitivity) },
                            )
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = sensitivity == state.nearbySensitivity,
                            onClick = { onNearbySensitivity(sensitivity) },
                        )
                        Column {
                            Text(
                                sensitivity.label,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                sensitivity.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 2.dp),
                ) {
                    OutlinedButton(onClick = onOpenOverlayPermission) {
                        Text("'다른 앱 위에 표시' 설정")
                    }
                }
                Text(
                    "이 권한을 허용하면 메모가 도착하는 순간 지니메모 화면이 바로 열립니다. 없어도 도착 알림을 한 번 누르면 열립니다.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (state.nearbyStatus.isNotBlank()) {
                    Text(
                        state.nearbyStatus,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }

            SettingsCard(title = "AI 모델") {
                Text(
                    "요약·본문 정리·손글씨 읽기에 쓸 방식을 고릅니다.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                ModelOption(
                    model = AiModel.BASIC,
                    current = state.aiModel,
                    title = "기본",
                    description = "API 키도 인터넷도 필요 없습니다. 요약은 폰 안에서 핵심 문장을 골라 만들고, 손글씨는 ML Kit, 읽어 주기는 기기 음성을 씁니다.",
                    onSelect = onAiModel,
                )
                ModelOption(
                    model = AiModel.GEMINI,
                    current = state.aiModel,
                    title = "제미나이 API",
                    description = "Gemini API 키를 넣으면 더 자연스러운 요약·본문 정리와 손글씨·사진 글자 인식을 합니다. 키 칸을 비워 두면 앱에 들어 있는 기본 키로 동작합니다. 키는 이 폰에만 저장됩니다.",
                    onSelect = onAiModel,
                )
                if (state.aiModel == AiModel.GEMINI) {
                    GeminiKeySection(state = state, onSave = onGeminiKey)
                }
            }

            SettingsCard(title = "테마") {
                ThemeOption(ThemeMode.LIGHT, state.theme, "기본", "밝은 미색 바탕", onTheme)
                ThemeOption(ThemeMode.DARK, state.theme, "다크", "어두운 화면", onTheme)
                ThemeOption(ThemeMode.PAPER, state.theme, "종이", "따뜻한 크림색 종이와 옅은 줄", onTheme)
            }

            SettingsCard(title = "최신 버전") {
                SettingRow("지금 버전", BuildConfig.VERSION_NAME)
                SettingRow("확인 결과", state.updateLabel)
                when {
                    state.update.checking -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.size(8.dp))
                        Text("GitHub 에서 최신 릴리스를 확인하는 중…", style = MaterialTheme.typography.bodySmall)
                    }
                    state.update.downloading -> Column {
                        Text(
                            state.update.label.ifBlank { "새 버전을 미리 받는 중…" },
                            style = MaterialTheme.typography.bodySmall,
                        )
                        val percent = state.update.percent
                        if (percent != null) {
                            LinearProgressIndicator(
                                progress = { percent },
                                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                            )
                        }
                    }
                    state.update.error != null -> Text(
                        state.update.error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                    state.update.latest -> Text(
                        "지금이 최신 버전입니다.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    state.update.readyVersion != null -> Text(
                        "새 버전 v${state.update.readyVersion} 을(를) 미리 받아 두었습니다.",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                    )
                    state.update.info != null -> Text(
                        "새 버전 v${state.update.info.version} 이 있습니다.",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 4.dp),
                ) {
                    OutlinedButton(
                        onClick = onCheckUpdate,
                        enabled = !state.update.checking && !state.update.downloading,
                    ) {
                        Text("최신 버전 확인")
                    }
                    if (state.update.readyVersion != null) {
                        Button(onClick = onInstallUpdate) { Text("업데이트 설치") }
                    }
                    if (state.update.info != null || state.update.readyVersion != null) {
                        TextButton(onClick = onOpenReleasePage) { Text("릴리스 페이지") }
                    }
                }
                Text(
                    "앱을 열 때마다 GitHub 릴리스(${UpdateChecker.REPO})를 조용히 확인해 새 버전을 미리 받아 둡니다. " +
                        "다 받으면 앱 안에 업데이트 창이 뜨고, 누르면 바로 설치 화면이 열립니다.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            SettingsCard(title = "앱 정보") {
                SettingRow("버전", BuildConfig.VERSION_NAME)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SettingRow("패키지", "com.jinisoft.jinimemo")
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SettingRow("저장 위치", "내 Google 드라이브 (앱 전용 폴더)")
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SettingRow("개발자 서버", "사용 안 함")
            }
        }
    }
}

@Composable
private fun GeminiKeySection(state: NotesUiState, onSave: (String) -> Unit) {
    var key by remember { mutableStateOf("") }
    Column(
        Modifier.fillMaxWidth().padding(start = 4.dp, top = 2.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            when {
                state.geminiKeySet ->
                    "내 API 키가 저장되어 있습니다. 바꾸려면 새 키를 넣으세요. 키를 지우면 앱에 들어 있는 기본 키로 돌아갑니다."
                state.geminiBuiltIn ->
                    "비워 두면 기본 내장 키 사용. 내 AI Studio 키를 넣으면 그 키를 먼저 씁니다."
                else ->
                    "AI Studio(ai.google.dev)에서 만든 API 키를 넣어 주세요."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = key,
            onValueChange = { key = it.trim() },
            label = { Text("Gemini API 키") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { onSave(key); key = "" }, enabled = key.isNotBlank()) {
                Text("키 저장")
            }
            if (state.geminiKeySet) {
                TextButton(onClick = { onSave("") }) { Text("키 지우기") }
            }
        }
        // 지금 실제로 어느 키로 동작하는지 한 줄로 보여 줍니다.
        Text(
            when {
                state.geminiKeySet -> "지금은 내가 넣은 키로 동작합니다."
                state.geminiBuiltIn -> "지금은 기본 내장 키로 동작합니다."
                else -> "지금은 쓸 수 있는 키가 없어 제미나이를 부를 수 없습니다."
            },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ModelOption(
    model: AiModel,
    current: AiModel,
    title: String,
    description: String,
    onSelect: (AiModel) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .selectable(selected = model == current, onClick = { onSelect(model) })
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.Top,
    ) {
        RadioButton(selected = model == current, onClick = { onSelect(model) })
        Column(Modifier.padding(top = 10.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(
                description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ThemeOption(
    mode: ThemeMode,
    current: ThemeMode,
    title: String,
    description: String,
    onSelect: (ThemeMode) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .selectable(selected = mode == current, onClick = { onSelect(mode) })
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = mode == current, onClick = { onSelect(mode) })
        Column {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(
                description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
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
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.heightIn(max = 80.dp),
        )
    }
}
