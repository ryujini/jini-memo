package com.jinisoft.jinimemo.settings

import android.content.Context

/** 설정에서 고르는 AI 모델. */
enum class AiModel(val label: String) {
    /** API 키·모델 다운로드 없이 바로 동작(자체 요약 + ML Kit 손글씨 인식 + 기기 TTS). */
    BASIC("기본"),

    /**
     * 폰에 받아 둔 Gemma 4 모델(MediaPipe LLM Inference)로 폰 안에서 요약합니다.
     * 같은 서명 키의 다른 지니 앱과 모델 파일을 나눠 씁니다(설정 › AI 모델).
     */
    ON_DEVICE("온디바이스 Gemma 4"),

    /**
     * 이 앱에만 두는 큰 온디바이스 모델(Qwen2.5-1.5B). 지니 앱끼리 나눠 쓰지 않습니다.
     */
    ON_DEVICE_QWEN("온디바이스 Qwen 1.5B"),

    /** Gemini API 키를 넣고 고품질 요약·손글씨/사진 인식을 씁니다. */
    GEMINI("제미나이 API"),
}

/** 설정에서 고르는 화면 테마. */
enum class ThemeMode(val label: String) {
    LIGHT("기본"),
    DARK("다크"),
    PAPER("종이"),
}

/** 앱 설정 값. */
data class AppSettings(
    val aiModel: AiModel = AiModel.BASIC,
    val theme: ThemeMode = ThemeMode.LIGHT,
    val geminiKey: String = "",
    /** 온디바이스 모델 파일(.task/.bin)의 폰 안 경로. 없으면 빈 값. */
    val onDeviceModelPath: String = "",
    /**
     * 홈 화면 위젯에 고정해 보여 줄 메모 ID. 비어 있으면 위젯이 가장 최근 메모를 보여 줍니다.
     */
    val widgetNoteId: String = "",
) {
    val geminiReady: Boolean get() = geminiKey.isNotBlank()
    val onDeviceReady: Boolean get() = onDeviceModelPath.isNotBlank()
}

/** 설정을 폰에 저장합니다(SharedPreferences). */
class SettingsStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(): AppSettings = AppSettings(
        aiModel = AiModel.entries.firstOrNull { it.name == prefs.getString(KEY_MODEL, null) } ?: AiModel.BASIC,
        theme = ThemeMode.entries.firstOrNull { it.name == prefs.getString(KEY_THEME, null) } ?: ThemeMode.LIGHT,
        geminiKey = prefs.getString(KEY_GEMINI, "").orEmpty(),
        onDeviceModelPath = prefs.getString(KEY_ON_DEVICE, "").orEmpty(),
        widgetNoteId = prefs.getString(KEY_WIDGET_NOTE, "").orEmpty(),
    )

    fun save(settings: AppSettings) {
        prefs.edit()
            .putString(KEY_MODEL, settings.aiModel.name)
            .putString(KEY_THEME, settings.theme.name)
            .putString(KEY_GEMINI, settings.geminiKey)
            .putString(KEY_ON_DEVICE, settings.onDeviceModelPath)
            .putString(KEY_WIDGET_NOTE, settings.widgetNoteId)
            .apply()
    }

    fun setAiModel(model: AiModel) = update { it.copy(aiModel = model) }

    fun setTheme(theme: ThemeMode) = update { it.copy(theme = theme) }

    fun setGeminiKey(key: String) = update { it.copy(geminiKey = key.trim()) }

    fun setOnDeviceModelPath(path: String) = update { it.copy(onDeviceModelPath = path) }

    private fun update(change: (AppSettings) -> AppSettings) = save(change(load()))

    private companion object {
        const val PREFS = "jinimemo_settings"
        const val KEY_MODEL = "ai_model"
        const val KEY_THEME = "theme"
        const val KEY_GEMINI = "gemini_key"
        const val KEY_ON_DEVICE = "on_device_model"
        const val KEY_WIDGET_NOTE = "widget_note"
    }
}
