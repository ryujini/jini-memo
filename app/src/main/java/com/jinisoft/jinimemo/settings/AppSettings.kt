package com.jinisoft.jinimemo.settings

import android.content.Context

/** 설정에서 고르는 AI 모델. */
enum class AiModel(val label: String) {
    /** API 키·모델 다운로드 없이 바로 동작(자체 요약 + ML Kit 손글씨 인식 + 기기 TTS). */
    BASIC("기본"),

    /**
     * 폰에 받아 둔 온디바이스 모델(Qwen2.5-1.5B)로 폰 안에서 요약합니다.
     * 같은 서명 키의 다른 지니 앱과 모델 파일 한 벌을 나눠 씁니다(설정 › AI 모델).
     */
    ON_DEVICE("온디바이스 (Qwen2.5-1.5B · 지니 앱 공유)"),

    /** Gemini API 키를 넣고 고품질 요약·손글씨/사진 인식을 씁니다. */
    GEMINI("제미나이 API");

    companion object {
        /**
         * 저장해 둔 이름을 모델로. 예전 버전에서 고른 `ON_DEVICE_QWEN`(이 앱에만 받던 Qwen)과
         * `Gemma 4` 계열 값도 같은 온디바이스 Qwen 으로 옮겨 줍니다(2026-12-01 통일 결정).
         */
        fun fromStored(name: String?): AiModel {
            val key = name.orEmpty().trim().uppercase()
            return when {
                key == "BASIC" -> BASIC
                key == "GEMINI" -> GEMINI
                key.contains("ON_DEVICE") || key.contains("GEMMA") || key.contains("QWEN") -> ON_DEVICE
                else -> BASIC
            }
        }
    }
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
    /**
     * 예전 버전(v1.1.3 이하)이 이 앱에만 받아 둔 온디바이스 모델 파일의 경로.
     * v1.1.4 부터는 `filesDir/models` 의 공유 모델 하나만 쓰지만, 예전에 받아 둔 파일을
     * 찾아 옮기는 데(다시 1.6GB 를 받지 않게) 이 값을 그대로 씁니다.
     */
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
        // 예전에 고른 값(ON_DEVICE_QWEN·Gemma)도 온디바이스 Qwen 하나로 옮겨 읽습니다.
        aiModel = AiModel.fromStored(prefs.getString(KEY_MODEL, null)),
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
