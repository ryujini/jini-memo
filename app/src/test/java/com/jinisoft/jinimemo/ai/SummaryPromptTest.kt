package com.jinisoft.jinimemo.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SummaryPromptTest {

    @Test
    fun `사용자가 정한 지시문이 그대로 들어간다`() {
        val prompt = SummaryPrompt.build("내일 세시에 치과 예약. 보험 카드 챙기기.")
        assertTrue(prompt.startsWith("다음 글의 핵심 사실만 한국어로 요약해."))
        assertTrue(prompt.contains("원문에 없는 내용은 추측하거나 추가하지 마."))
        assertTrue(prompt.contains("한자, 외국어, 불필요한 특수기호는 쓰지 말고 자연스러운 한국어로만 써."))
        assertTrue(prompt.contains("- 요약: 2~3문장 이내"))
        assertTrue(prompt.contains("- 핵심 내용: 주요 사실 3줄 이내"))
        assertTrue(prompt.endsWith("본문:\n내일 세시에 치과 예약. 보험 카드 챙기기."))
    }

    @Test
    fun `생성 파라미터가 사용자가 정한 값이다`() {
        assertEquals(0.15, SummaryPrompt.TEMPERATURE, 0.0001)
        assertEquals(0.85, SummaryPrompt.TOP_P, 0.0001)
        assertEquals(30, SummaryPrompt.TOP_K)
        assertEquals(1.1, SummaryPrompt.REPEAT_PENALTY, 0.0001)
        assertEquals(300, SummaryPrompt.MAX_TOKENS)
        assertTrue(SummaryPrompt.DO_SAMPLE)
    }

    @Test
    fun `Qwen 채팅 템플릿으로 감싼다`() {
        val prompt = SummaryPrompt.qwen("메모 본문")
        assertTrue(prompt.startsWith("<|im_start|>system\n"))
        assertTrue(prompt.contains("<|im_end|>\n<|im_start|>user\n본문:\n메모 본문\n<|im_end|>"))
        assertTrue(prompt.endsWith("<|im_start|>assistant\n"))
    }

    @Test
    fun `형식에 맞는 답은 그대로 두고 없으면 다듬기만 한다`() {
        val formatted = "- 요약: 치과 예약이 내일 세시에 있다.\n- 핵심 내용\n- 보험 카드 챙기기"
        assertEquals(formatted, SummaryPrompt.clean(formatted))
        assertEquals("짧은 요약", SummaryPrompt.clean("**짧은 요약**"))
    }

    @Test
    fun `본문이 너무 길면 잘라 넣는다`() {
        val long = "가".repeat(SummaryPrompt.MAX_INPUT_CHARS + 100)
        val prompt = SummaryPrompt.build(long)
        assertEquals(SummaryPrompt.MAX_INPUT_CHARS, prompt.substringAfter("본문:\n").length)
    }
}
