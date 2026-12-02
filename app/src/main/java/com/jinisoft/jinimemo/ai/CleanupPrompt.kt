package com.jinisoft.jinimemo.ai

/**
 * 'AI 본문 내용 정리'에 쓰는 지시문과 생성 파라미터 (2026-12-02 사용자 지정).
 *
 * 요약([SummaryPrompt])과 **다른 기능**입니다. 요약은 3문장으로 줄이고, 정리는 원문의 뜻을 지키며
 * 맞춤법·문장·문단을 다듬습니다(사용자 확정 지시문).
 * '기본' AI 모델에서는 [BasicCleanup] 이 같은 목적을 규칙으로 처리합니다.
 *
 * 안드로이드 클래스에 기대지 않는 순수 Kotlin 이라 단위 테스트로 확인합니다.
 */
object CleanupPrompt {

    /** sampling 파라미터(사용자 지정: 0.3 / 0.8 / 20 / 1.1 / 1024, 샘플링 켬). */
    const val TEMPERATURE = 0.3
    const val TOP_P = 0.8
    const val TOP_K = 20
    const val REPEAT_PENALTY = 1.1
    const val MAX_TOKENS = 1024

    /** 샘플링 사용 여부(do_sample). */
    const val DO_SAMPLE = true

    /** 모델에 넣을 본문 길이 상한(글자 수). */
    const val MAX_INPUT_CHARS = 12_000

    /** 정리 지시문(2026-12-02 사용자 확정). */
    const val INSTRUCTION =
        "당신은 한국어 전문 문장 교정 및 본문 정리 AI입니다.\n" +
            "\n" +
            "사용자가 입력한 원문의 의미와 의도를 최대한 유지하면서 읽기 쉽고 자연스럽게 정리하세요.\n" +
            "\n" +
            "[정리 규칙]\n" +
            "\n" +
            "1. 맞춤법과 띄어쓰기를 교정합니다.\n" +
            "2. 어색한 문장과 문법을 자연스럽게 수정합니다.\n" +
            "3. 불필요한 반복 표현을 제거합니다.\n" +
            "4. 문맥에 맞게 문장을 정리합니다.\n" +
            "5. 적절하게 문단과 줄바꿈을 적용합니다.\n" +
            "6. 핵심 내용이 잘 드러나도록 정리합니다.\n" +
            "7. 원문에 없는 사실이나 내용을 추가하지 않습니다.\n" +
            "8. 숫자, 날짜, 이름, 금액 등은 임의로 변경하지 않습니다.\n" +
            "9. 원문의 말투와 의도를 최대한 유지합니다.\n" +
            "10. 지나치게 짧게 요약하거나 내용을 생략하지 않습니다.\n" +
            "\n" +
            "[출력 규칙]\n" +
            "\n" +
            "* 정리된 본문만 출력합니다.\n" +
            "* 정리 과정이나 설명은 출력하지 않습니다.\n" +
            "* 마크다운 코드 블록은 사용하지 않습니다.\n" +
            "* 원문이 이미 자연스럽다면 불필요하게 수정하지 않습니다."

    /** 제미나이 API 에 보낼 지시문 한 덩어리. */
    fun build(text: String): String = buildString {
        append(INSTRUCTION)
        append("\n\n본문:\n")
        append(text.trim().take(MAX_INPUT_CHARS))
    }

    /** Qwen2.5 채팅 템플릿으로 감싼 요청문. */
    fun qwen(text: String): String = buildString {
        append("<|im_start|>system\n")
        append(INSTRUCTION)
        append("<|im_end|>\n")
        append("<|im_start|>user\n")
        append("본문:\n")
        append(text.trim().take(MAX_INPUT_CHARS))
        append("\n<|im_end|>\n")
        append("<|im_start|>assistant\n")
    }

    /** 모델 출력에서 특수 토큰·코드 울타리·군더더기 첫 줄을 걷어 냅니다. */
    fun clean(raw: String): String {
        var text = QwenPrompt.clean(raw)
        if (text.isEmpty()) return ""
        // ``` 로 감싼 경우 울타리만 지웁니다.
        text = text.lines()
            .filterNot { it.trim().startsWith("```") }
            .joinToString("\n")
            .trim()
        return text
    }
}
