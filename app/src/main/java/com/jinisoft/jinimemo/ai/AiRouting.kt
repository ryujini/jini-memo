package com.jinisoft.jinimemo.ai

import com.jinisoft.jinimemo.net.NetworkGate
import com.jinisoft.jinimemo.settings.AiModel

/**
 * 설정에서 고른 AI 모델을 실제 요약 엔진으로 옮기는 규칙.
 *
 * 화면·안드로이드 클래스에 기대지 않는 순수 Kotlin 이라, 설정을 바꿨을 때 어느 엔진으로
 * 가는지(그리고 키·인터넷이 없을 때 무슨 안내를 할지)를 단위 테스트로 확인합니다.
 *
 * v1.1.8 부터 선택지는 **기본 / 제미나이 API 두 가지**입니다(온디바이스 모델은 없앴습니다).
 */
object AiRouting {

    /** 실제로 요약을 맡는 엔진. */
    enum class Engine(val label: String) {
        /** API 키·모델 없이 폰 안에서 핵심 문장을 고르는 기본 요약. */
        BASIC("기본 요약"),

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
     * @param geminiKey 제미나이 API 키(내 키 또는 빌드에 넣은 기본 키)
     * @param online 외부 인터넷 연결이 허용되어 있는지
     */
    fun plan(
        model: AiModel,
        geminiKey: String,
        online: Boolean = NetworkGate.isAllowed,
    ): Plan = when (model) {
        AiModel.BASIC -> Plan(Engine.BASIC)

        AiModel.GEMINI -> when {
            !online -> Plan(
                Engine.GEMINI,
                NetworkGate.blockedMessage("제미나이 API 요약·정리"),
            )
            geminiKey.isBlank() -> Plan(
                Engine.GEMINI,
                "제미나이 API 키가 없습니다. 설정 › AI 모델에서 키를 넣어 주세요.",
            )
            else -> Plan(Engine.GEMINI)
        }
    }
}
