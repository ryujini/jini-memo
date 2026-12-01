package com.jinisoft.jinimemo.ai

/**
 * Qwen2.5 의 채팅 템플릿(`<|im_start|>…<|im_end|>`)에 맞춰 요약 지시문을 만들고,
 * 모델이 돌려준 글에서 특수 토큰·마크다운 기호·군더더기 줄바꿈을 걷어 냅니다.
 *
 * 안드로이드 클래스에 기대지 않는 순수 Kotlin 이라 단위 테스트로 확인합니다.
 */
object QwenPrompt {

    /** 모델에 넣을 메모 길이 상한(글자 수). */
    const val MAX_INPUT_CHARS = 2500

    /** 생성 길이 상한(토큰). 모델 컨텍스트(ekv1280)를 넘지 않게 잡습니다. */
    const val MAX_TOKENS = 1024

    const val SYSTEM_PROMPT =
        "한국어 메모 요약 도우미입니다. 원문의 핵심만 간결한 한국어 3문장 이내로 요약하고 " +
            "불필요한 특수문자나 줄바꿈을 넣지 마세요."

    const val USER_HEADER = "다음 메모를 요약해 주세요:"

    private val SPECIAL_TOKENS = listOf(
        "<|im_end|>",
        "<|endoftext|>",
        "<|im_start|>",
        "<|endoftext|>",
    )

    /** Qwen2.5 채팅 템플릿으로 감싼 요약 요청문. */
    fun build(text: String): String = buildString {
        append("<|im_start|>system\n")
        append(SYSTEM_PROMPT)
        append("<|im_end|>\n")
        append("<|im_start|>user\n")
        append(USER_HEADER)
        append("\n")
        append(text.trim().take(MAX_INPUT_CHARS))
        append("\n<|im_end|>\n")
        append("<|im_start|>assistant\n")
    }

    /**
     * 모델 출력을 화면에 보여 줄 문장으로 다듬습니다.
     * 특수 토큰, 지시문이 그대로 따라 나온 부분, 마크다운 기호, 연속 줄바꿈을 없앱니다.
     */
    fun clean(raw: String): String {
        var text = raw.replace("\r\n", "\n").replace('\r', '\n')
        SPECIAL_TOKENS.forEach { token -> text = text.replace(token, " ") }

        // 지시문을 그대로 되풀이한 경우 그 뒤의 답만 남깁니다.
        if (text.contains(USER_HEADER)) text = text.substringAfterLast(USER_HEADER)

        return text
            .replace("**", "")
            .replace(Regex("[`*>#]"), "")
            .replace(Regex("(?m)^\\s*[-•·]\\s*"), "")        // 글머리 기호
            .replace(Regex("(?m)^\\s*\\d+[.)]\\s*"), "")     // 번호 목록
            .replace(Regex("[ \\t\\u00A0]+"), " ")           // 가로 공백 정리
            .replace(Regex("\\n\\s*\\n+"), "\n")              // 연속 줄바꿈 정리
            .lines()
            .joinToString("\n") { it.trim() }
            .trim()
    }
}
