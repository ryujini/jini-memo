package com.jinisoft.jinimemo.ai

/**
 * AI 본문 요약에 쓰는 지시문과 생성 파라미터 (2026-12-02 사용자 지정).
 *
 * 온디바이스(Qwen2.5-1.5B)와 제미나이 API 가 **같은 지시문**을 쓰도록 한 곳에 모았습니다.
 * - 요약: 2~3문장
 * - 핵심 내용: 주요 사실 3줄 이내
 *
 * 안드로이드 클래스에 기대지 않는 순수 Kotlin 이라 단위 테스트로 확인합니다.
 */
object SummaryPrompt {

    /** 요약 sampling 파라미터(2026-12-02 사용자 지정: 0.15 / 0.85 / 30 / 1.1 / 300). */
    const val TEMPERATURE = 0.15
    const val TOP_P = 0.85
    const val TOP_K = 30
    const val REPEAT_PENALTY = 1.1

    /** 생성 길이 상한(토큰). */
    const val MAX_TOKENS = 300

    /** 샘플링 사용 여부(do_sample). 끄면 늘 같은 답이 나오는 탐욕 생성이 됩니다. */
    const val DO_SAMPLE = true

    /** 모델에 넣을 본문 길이 상한(글자 수). */
    const val MAX_INPUT_CHARS = 12_000

    const val INSTRUCTION =
        "다음 글의 핵심 사실만 한국어로 요약해.\n" +
            "원문에 없는 내용은 추측하거나 추가하지 마.\n" +
            "한자, 외국어, 불필요한 특수기호는 쓰지 말고 자연스러운 한국어로만 써.\n" +
            "\n" +
            "형식:\n" +
            "- 요약: 2~3문장 이내\n" +
            "- 핵심 내용: 주요 사실 3줄 이내"

    /** 제미나이 API 에 보낼 지시문 한 덩어리. */
    fun build(text: String): String = buildString {
        append(INSTRUCTION)
        append("\n\n본문:\n")
        append(text.trim().take(MAX_INPUT_CHARS))
    }

    /** Qwen2.5 채팅 템플릿으로 감싼 요청문. 지시문은 system, 메모 본문은 user 에 넣습니다. */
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

    /** 모델 출력에서 특수 토큰·마크다운을 걷어 내고, 형식(`- 요약:`/`- 핵심 내용:`)만 남깁니다. */
    fun clean(raw: String): String {
        val cleaned = QwenPrompt.clean(raw)
        if (cleaned.isEmpty()) return ""
        val lines = cleaned.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toList()
        val hasFormat = lines.any { it.startsWith("- 요약") || it.startsWith("요약:") || it.startsWith("- 핵심") }
        if (!hasFormat) return cleaned
        val picked = mutableListOf<String>()
        var coreLines = 0
        for (line in lines) {
            val isSummary = line.startsWith("- 요약") || line.startsWith("요약:")
            val isCore = line.startsWith("- 핵심") || line.startsWith("핵심 내용")
            when {
                isSummary || isCore -> picked.add(normalizeBullet(line))
                picked.isNotEmpty() && coreLines < 3 && line.startsWith("-") -> {
                    picked.add(line)
                    coreLines += 1
                }
                picked.isNotEmpty() && coreLines < 3 && !line.startsWith("-") && picked.last().startsWith("- 핵심") -> {
                    // 모델이 `핵심 내용` 아래 줄을 글머리 기호 없이 쓴 경우
                    picked.add("- " + line)
                    coreLines += 1
                }
            }
        }
        return if (picked.isEmpty()) cleaned else picked.joinToString("\n")
    }

    private fun normalizeBullet(line: String): String = when {
        line.startsWith("요약:") -> "- 요약:" + line.removePrefix("요약:")
        line.startsWith("핵심 내용") -> "- 핵심 내용" + line.removePrefix("핵심 내용")
        else -> line
    }
}
