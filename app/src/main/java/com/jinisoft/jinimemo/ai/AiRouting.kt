package com.jinisoft.jinimemo.ai

import com.jinisoft.jinimemo.settings.AiModel

/**
 * 설정에서 고른 AI 모델을 실제 요약 엔진으로 옮기는 규칙.
 *
 * 화면·안드로이드 클래스에 기대지 않는 순수 Kotlin 이라, 설정을 바꿨을 때 어느 엔진으로
 * 가는지(그리고 모델·키가 없을 때 무슨 안내를 할지)를 단위 테스트로 확인합니다.
 *
 * v1.1.4 부터 온디바이스는 **Qwen2.5-1.5B 하나**(지니 앱 다섯이 나눠 쓰는 모델)입니다.
 */
object AiRouting {

    /** 실제로 요약을 맡는 엔진. */
    enum class Engine(val label: String) {
        /** API 키·모델 없이 폰 안에서 핵심 문장을 고르는 기본 요약. */
        BASIC("기본 요약"),

        /** 지니 앱끼리 나눠 쓰는 Qwen2.5-1.5B 모델. */
        ON_DEVICE("온디바이스 Qwen2.5-1.5B"),

        /** Gemini API. */
        GEMINI("제미나이 API (${GeminiClient.MODEL})"),
    }

    /**
     * 요약 한 번을 맡을 엔진과, 지금 당장 쓸 수 없을 때 보여 줄 안내.
     * [problem] 이 null 이 아니면 그 엔진을 실행하지 않고 안내만 보여 줍니다.
     */
    data class Plan(val engine: Engine, val problem: String? = null) {
        val ready: Boolean get() = problem == null
        val label: String get() = engine.label
    }

    /**
     * @param model 설정에서 고른 모델
     * @param geminiKey 제미나이 API 키(없으면 빈 값)
     * @param onDeviceReady 폰에 공유 온디바이스 모델(Qwen2.5-1.5B) 파일이 있는지
     */
    fun plan(
        model: AiModel,
        geminiKey: String,
        onDeviceReady: Boolean,
    ): Plan = when (model) {
        AiModel.BASIC -> Plan(Engine.BASIC)

        AiModel.ON_DEVICE -> if (onDeviceReady) {
            Plan(Engine.ON_DEVICE)
        } else {
            Plan(
                Engine.ON_DEVICE,
                "온디바이스 모델이 없습니다. 설정 > AI 모델에서 모델을 내려받거나, " +
                    "다른 지니 앱이 받아 둔 모델을 가져와 주세요."
            )
        }

        AiModel.GEMINI -> if (geminiKey.isBlank()) {
            Plan(Engine.GEMINI, "제미나이 API 키가 없습니다. 설정 > AI 모델에서 키를 넣어 주세요.")
        } else {
            Plan(Engine.GEMINI)
        }
    }
}
