package com.jinisoft.jinimemo.settings

import android.content.Context
import com.jinisoft.jinimemo.BuildConfig
import com.jinisoft.jinimemo.net.NetworkGate
import com.jinisoft.jinimemo.nearby.NearbySensitivity

/**
 * 빌드에 심어 둔 기본 Gemini 키.
 *
 * 공개 저장소에 키 원문을 적지 않으려고, GitHub Actions secret(`GEMINI_API_KEY`)을
 * 빌드할 때만 [BuildConfig.GEMINI_API_KEY] 로 넣습니다. secret 이 없으면 빈 값입니다.
 */
object BuiltInGeminiKey {
    /** 빌드에 기본 키가 들어 있는지. */
    val present: Boolean get() = value.isNotBlank()

    /** 빌드에 들어 있는 기본 키(없으면 빈 값). */
    val value: String get() = BuildConfig.GEMINI_API_KEY.trim()
}

/**
 * 실제 Gemini 호출에 쓸 키.
 *
 * 설정에 사용자가 넣어 둔 키가 있으면 그 키를 먼저 쓰고, 비어 있으면 빌드에 넣어 둔
 * [builtInKey] 를 씁니다. 설정에서 키를 지우면 다시 기본 키로 돌아갑니다.
 */
fun effectiveGeminiKey(savedKey: String, builtInKey: String): String {
    val saved = savedKey.trim()
    return if (saved.isNotBlank()) saved else builtInKey.trim()
}

/**
 * 설정에서 고르는 AI 모델. v1.1.8 부터 두 가지만 남겼습니다.
 *
 * 예전 버전에 있던 온디바이스 모델(Qwen2.5-1.5B·Gemma 4) 선택지는 코드와 함께 없앴습니다.
 * 예전에 그 값을 골라 둔 폰은 [fromStored] 가 '기본'으로 옮겨 줍니다.
 */
enum class AiModel(val label: String) {
    /** API 키·모델 다운로드 없이 바로 동작(자체 요약 + ML Kit 손글씨 인식 + 기기 TTS). */
    BASIC("기본"),

    /** Gemini API 키로 고품질 요약·손글씨/사진 인식. 키 칸이 비면 내장 키를 씁니다. */
    GEMINI("제미나이 API");

    companion object {
        /**
         * 저장해 둔 이름을 모델로. 예전 버전에서 고른 `ON_DEVICE`, `ON_DEVICE_QWEN`,
         * `GEMMA` 같은 값은 온디바이스 모델을 없앴으므로 '기본'으로 옮겨 줍니다
         * (앱을 업데이트한 폰이 예전 선택 때문에 막히지 않게).
         */
        fun fromStored(name: String?): AiModel {
            val key = name.orEmpty().trim().uppercase()
            return when {
                key == "GEMINI" -> GEMINI
                key.contains("ON_DEVICE") || key.contains("GEMMA") || key.contains("QWEN") -> BASIC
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
     * 외부 인터넷 연결 허용(설정 › 인터넷). 기본값 ON.
     * 끄면 제미나이·드라이브 동기화·업데이트 확인·온라인 STT/TTS 를 모두 멈추고 폰 안 기능만 씁니다.
     */
    val internetAllowed: Boolean = true,
    /**
     * 홈 화면 위젯에 고정해 보여 줄 메모 ID. 비어 있으면 위젯이 가장 최근 메모를 보여 줍니다.
     */
    val widgetNoteId: String = "",
    /**
     * 근거리 수신 대기(v1.2.0). 켜면 앱을 닫아도 블루투스로 들어오는 메모를 받습니다.
     */
    val nearbyReceiveEnabled: Boolean = false,
    /** 근거리에서 상대 폰을 '바로 옆'으로 볼 신호 세기 민감도. */
    val nearbySensitivity: NearbySensitivity = NearbySensitivity.NORMAL,
) {
    /** 설정에 내 키가 저장되어 있는지. */
    val geminiKeySaved: Boolean get() = geminiKey.isNotBlank()

    /** 빌드에 들어 있는 기본 키가 있는지. */
    val geminiBuiltIn: Boolean get() = BuiltInGeminiKey.present

    /** 지금 Gemini 를 부를 때 실제로 쓰는 키(내 키가 비어 있으면 기본 내장 키). */
    val activeGeminiKey: String get() = effectiveGeminiKey(geminiKey, BuiltInGeminiKey.value)

    /** 쓸 수 있는 키가 있는지(내 키 또는 기본 내장 키). */
    val geminiReady: Boolean get() = activeGeminiKey.isNotBlank()

    /** 지금 외부 인터넷을 쓸 수 있는지(설정 + [NetworkGate] 둘 다). */
    val onlineReady: Boolean get() = internetAllowed && NetworkGate.isAllowed
}

/** 설정을 폰에 저장합니다(SharedPreferences). */
class SettingsStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(): AppSettings {
        val settings = AppSettings(
            // 예전에 고른 값(ON_DEVICE_QWEN·Gemma)은 온디바이스 모델을 없앴으므로 '기본'이 됩니다.
            aiModel = AiModel.fromStored(prefs.getString(KEY_MODEL, null)),
            theme = ThemeMode.entries.firstOrNull { it.name == prefs.getString(KEY_THEME, null) } ?: ThemeMode.LIGHT,
            geminiKey = prefs.getString(KEY_GEMINI, "").orEmpty(),
            internetAllowed = prefs.getBoolean(KEY_INTERNET, true),
            widgetNoteId = prefs.getString(KEY_WIDGET_NOTE, "").orEmpty(),
            nearbyReceiveEnabled = prefs.getBoolean(KEY_NEARBY_RECEIVE, false),
            nearbySensitivity = NearbySensitivity.fromStored(prefs.getString(KEY_NEARBY_SENSITIVITY, null)),
        )
        // 서비스·화면이 어디서 읽든 같은 값을 보도록 바로 옮겨 둡니다.
        NetworkGate.set(settings.internetAllowed)
        // 온디바이스 모델을 없앴으므로 남아 있던 경로 값만 지웁니다(받아 둔 파일은 다른 지니 앱이 씁니다).
        if (prefs.contains(KEY_LEGACY_ON_DEVICE)) prefs.edit().remove(KEY_LEGACY_ON_DEVICE).apply()
        return settings
    }

    fun save(settings: AppSettings) {
        prefs.edit()
            .putString(KEY_MODEL, settings.aiModel.name)
            .putString(KEY_THEME, settings.theme.name)
            .putString(KEY_GEMINI, settings.geminiKey)
            .putBoolean(KEY_INTERNET, settings.internetAllowed)
            .putString(KEY_WIDGET_NOTE, settings.widgetNoteId)
            .putBoolean(KEY_NEARBY_RECEIVE, settings.nearbyReceiveEnabled)
            .putString(KEY_NEARBY_SENSITIVITY, settings.nearbySensitivity.name)
            .apply()
        NetworkGate.set(settings.internetAllowed)
    }

    fun setAiModel(model: AiModel) = update { it.copy(aiModel = model) }

    fun setTheme(theme: ThemeMode) = update { it.copy(theme = theme) }

    fun setGeminiKey(key: String) = update { it.copy(geminiKey = key.trim()) }

    fun setInternetAllowed(allow: Boolean) = update { it.copy(internetAllowed = allow) }

    /** 근거리 수신 대기 켜기/끄기. */
    fun setNearbyReceive(enabled: Boolean) = update { it.copy(nearbyReceiveEnabled = enabled) }

    /** 근거리 신호 세기 민감도. */
    fun setNearbySensitivity(sensitivity: NearbySensitivity) = update { it.copy(nearbySensitivity = sensitivity) }

    private fun update(change: (AppSettings) -> AppSettings) = save(change(load()))

    private companion object {
        const val PREFS = "jinimemo_settings"
        const val KEY_MODEL = "ai_model"
        const val KEY_THEME = "theme"
        const val KEY_GEMINI = "gemini_key"
        const val KEY_INTERNET = "internet_allowed"
        const val KEY_WIDGET_NOTE = "widget_note"
        const val KEY_NEARBY_RECEIVE = "nearby_receive"
        const val KEY_NEARBY_SENSITIVITY = "nearby_sensitivity"

        /** 예전 버전이 이 앱에만 받아 둔 온디바이스 모델 경로. 읽지 않고 지우기만 합니다. */
        const val KEY_LEGACY_ON_DEVICE = "on_device_model"
    }
}
