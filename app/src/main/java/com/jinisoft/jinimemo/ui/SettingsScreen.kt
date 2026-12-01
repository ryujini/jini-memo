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
import com.jinisoft.jinimemo.settings.AiModel
import com.jinisoft.jinimemo.settings.ThemeMode
import com.jinisoft.jinimemo.sync.SyncState
import com.jinisoft.jinimemo.model.ModelStore
import com.jinisoft.jinimemo.update.ModelDownloader
import com.jinisoft.jinimemo.update.UpdateChecker

/** 설정 화면: 계정·동기화, AI 모델, 테마, 최신 버전, 앱 정보. */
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
    onRefreshModel: () -> Unit,
    onImportSharedModel: () -> Unit,
    onDownloadGemmaModel: (String) -> Unit,
    onDeleteGemmaModel: () -> Unit,
    onImportGemmaModel: () -> Unit,
    onDownloadModel: () -> Unit,
    onDeleteModel: () -> Unit,
    onImportModel: () -> Unit,
    onCheckUpdate: () -> Unit,
    onDownloadUpdate: () -> Unit,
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

            SettingsCard(title = "AI 모델") {
                Text(
                    "요약과 손글씨 글자 읽기에 쓸 방식을 고릅니다.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                ModelOption(
                    model = AiModel.BASIC,
                    current = state.aiModel,
                    title = "기본",
                    description = "API 키나 모델 다운로드 없이 바로 동작합니다. 요약은 폰 안에서 핵심 문장을 골라 만들고, 손글씨는 ML Kit, 읽어 주기는 신경망 음성(기기 음성 대체)을 씁니다.",
                    onSelect = onAiModel,
                )
                ModelOption(
                    model = AiModel.ON_DEVICE,
                    current = state.aiModel,
                    title = "온디바이스 Gemma 4",
                    description = "폰에 받아 둔 Gemma 4 모델(MediaPipe LLM Inference)로 폰 안에서만 요약합니다. 다른 지니 앱(브라우저·장기·자막·포토)이 이미 받아 둔 모델이 있으면 다시 받지 않고 그대로 가져와 씁니다. 인터넷·API 키가 필요 없고 메모가 밖으로 나가지 않습니다.",
                    onSelect = onAiModel,
                )
                if (state.aiModel == AiModel.ON_DEVICE) {
                    SharedGemmaSection(
                        state = state,
                        onRefresh = onRefreshModel,
                        onImportShared = onImportSharedModel,
                        onDownload = onDownloadGemmaModel,
                        onImport = onImportGemmaModel,
                        onDelete = onDeleteGemmaModel,
                    )
                }
                ModelOption(
                    model = AiModel.ON_DEVICE_QWEN,
                    current = state.aiModel,
                    title = "온디바이스 Qwen 1.5B",
                    description = "이 앱에만 받아 두는 큰 모델(Qwen2.5-1.5B Instruct, 약 1.6GB)로 요약합니다. 지니 앱끼리 나눠 쓰지 않으므로 앱마다 따로 받습니다. 더 자연스러운 문장을 원할 때 고르세요.",
                    onSelect = onAiModel,
                )
                if (state.aiModel == AiModel.ON_DEVICE_QWEN) {
                    OnDeviceModelSection(
                        state = state,
                        onDownload = onDownloadModel,
                        onDelete = onDeleteModel,
                        onImport = onImportModel,
                    )
                }
                ModelOption(
                    model = AiModel.GEMINI,
                    current = state.aiModel,
                    title = "제미나이 API",
                    description = "Gemini API 키를 넣으면 gemini-2.5-flash 모델로 더 자연스러운 요약과 손글씨·사진 글자 인식을 합니다. 키는 이 폰에만 저장됩니다.",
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
                    state.update.error != null -> Text(
                        state.update.error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                    state.update.checked && state.update.latest -> Text(
                        "지금이 최신 버전입니다.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    state.update.info != null && !state.update.latest -> Text(
                        "새 버전 v${state.update.info.version} 이 있습니다.",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 4.dp),
                ) {
                    OutlinedButton(onClick = onCheckUpdate, enabled = !state.update.checking) {
                        Text("최신 버전 확인")
                    }
                    if (state.update.info != null && !state.update.latest) {
                        Button(onClick = onDownloadUpdate) { Text("업데이트 받기") }
                        TextButton(onClick = onOpenReleasePage) { Text("릴리스 페이지") }
                    }
                }
                Text(
                    "GitHub 릴리스(${UpdateChecker.REPO})를 확인해 새 버전이 있으면 내려받기를 시작합니다. 설치 화면은 알림을 눌러 열 수 있습니다.",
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
private fun SharedGemmaSection(
    state: NotesUiState,
    onRefresh: () -> Unit,
    onImportShared: () -> Unit,
    onDownload: (String) -> Unit,
    onImport: () -> Unit,
    onDelete: () -> Unit,
) {
    var url by remember { mutableStateOf(ModelStore.DEFAULT_URL) }
    val status = state.modelStatus
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = 4.dp, top = 2.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "모델: ${status.summary}",
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                color = if (status.ready) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(onClick = onRefresh, enabled = !state.downloadingModel) { Text("다시 확인") }
        }

        if (state.downloadingModel) {
            val percent = state.modelPercent
            if (percent != null) {
                LinearProgressIndicator(progress = { percent }, modifier = Modifier.fillMaxWidth())
            } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            Text(state.modelProgress ?: "준비 중…", style = MaterialTheme.typography.bodySmall)
        }

        if (!status.ready) {
            state.sharedModel?.let { shared ->
                Text(
                    "다른 지니 앱(${shared.label})이 나눠 줄 모델이 있습니다 · ${shared.sizeLabel}",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.primary,
                )
                TextButton(onClick = onImportShared, enabled = !state.downloadingModel) {
                    Text("지금 가져오기 (다시 받지 않음)")
                }
            }
            Text(
                "처음 한 번만 내려받으면(약 555MB) 같은 서명 키의 다른 지니 앱(브라우저·장기·자막·포토)과 함께 씁니다. 한 앱이 받아 두면 나머지는 다시 받지 않습니다.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
                value = url,
                onValueChange = { url = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("모델 주소", style = MaterialTheme.typography.labelSmall) },
                textStyle = MaterialTheme.typography.bodySmall,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { onDownload(url) }, enabled = !state.downloadingModel) {
                    Text("내려받기")
                }
                TextButton(onClick = onImport, enabled = !state.downloadingModel) {
                    Text("기기에 받은 파일 불러오기")
                }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "다른 지니 앱(브라우저·장기·자막·포토)도 이 모델을 함께 씁니다.",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(onClick = onDelete, enabled = !state.downloadingModel) {
                    Text("모델 지우기", color = MaterialTheme.colorScheme.error)
                }
            }
        }
        Text(
            "Gemma 4 가 응답하지 않으면 위의 '기본'으로 바꿔 폰 안 요약을 그대로 쓸 수 있습니다.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun OnDeviceModelSection(
    state: NotesUiState,
    onDownload: () -> Unit,
    onDelete: () -> Unit,
    onImport: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = 4.dp, top = 2.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            "기본 모델: ${ModelDownloader.DEFAULT_MODEL_LABEL}",
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
        )
        Text(
            if (state.onDeviceModelPath.isNotBlank()) {
                "준비됨 · ${ModelDownloader.formatSize(state.onDeviceBytes)}"
            } else {
                "아직 모델이 없습니다. 모델은 앱에 들어 있지 않고 필요할 때 내려받습니다."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (state.downloadingModel) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.size(8.dp))
                Text(
                    state.modelProgress ?: "내려받는 중…",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onDownload, enabled = !state.downloadingModel) {
                Text(if (state.onDeviceModelPath.isBlank()) "모델 내려받기" else "다시 내려받기")
            }
            TextButton(onClick = onImport, enabled = !state.downloadingModel) { Text("파일에서 선택") }
            if (state.onDeviceModelPath.isNotBlank()) {
                TextButton(onClick = onDelete, enabled = !state.downloadingModel) { Text("모델 지우기") }
            }
        }
        Text(
            "다른 MediaPipe .task 모델을 폰에 받아 '파일에서 선택'으로 고를 수도 있습니다.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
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
            if (state.geminiKeySet) "API 키가 저장되어 있습니다. 바꾸려면 새 키를 넣으세요."
            else "AI Studio(ai.google.dev)에서 만든 API 키를 넣어 주세요.",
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
