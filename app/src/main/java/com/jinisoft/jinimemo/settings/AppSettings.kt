package com.jinisoft.jinimemo.settings

import android.content.Context

/** 설정에서 고르는 AI 모델. */
enum class AiModel(val label: String) {
    /** API 키·모델 다운로드 없이 바로 동작(자체 요약 + ML Kit 손글씨 인식 + 기기 TTS). */
    BASIC("기본"),

    /** 폰 안에 내려받은 온디바이스 모델(MediaPipe LLM Inference). 요약을 폰에서 직접 합니다. */
    ON_DEVICE("온디바이스"),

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
    )

    fun save(settings: AppSettings) {
        prefs.edit()
            .putString(KEY_MODEL, settings.aiModel.name)
            .putString(KEY_THEME, settings.theme.name)
            .putString(KEY_GEMINI, settings.geminiKey)
            .putString(KEY_ON_DEVICE, settings.onDeviceModelPath)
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
    }
}
