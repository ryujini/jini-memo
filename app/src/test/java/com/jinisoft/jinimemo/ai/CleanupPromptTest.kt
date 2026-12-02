package com.jinisoft.jinimemo.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CleanupPromptTest {

    @Test
    fun `정리 파라미터가 사용자가 정한 값이다`() {
        assertEquals(0.3, CleanupPrompt.TEMPERATURE, 0.0001)
        assertEquals(0.8, CleanupPrompt.TOP_P, 0.0001)
        assertEquals(20, CleanupPrompt.TOP_K)
        assertEquals(1.1, CleanupPrompt.REPEAT_PENALTY, 0.0001)
        assertEquals(1024, CleanupPrompt.MAX_TOKENS)
        assertTrue(CleanupPrompt.DO_SAMPLE)
    }

    @Test
    fun `지시문과 본문이 함께 들어간다`() {
        val prompt = CleanupPrompt.build("오늘 회의는 세시. 참석자는 나와 김 대리.")
        assertTrue(prompt.startsWith("당신은 한국어 전문 문장 교정 및 본문 정리 AI입니다."))
        assertTrue(prompt.contains("10. 지나치게 짧게 요약하거나 내용을 생략하지 않습니다."))
        assertTrue(prompt.contains("* 마크다운 코드 블록은 사용하지 않습니다."))
        assertTrue(prompt.endsWith("본문:\n오늘 회의는 세시. 참석자는 나와 김 대리."))
    }

    @Test
    fun `Qwen 채팅 템플릿으로 감싼다`() {
        val prompt = CleanupPrompt.qwen("본문")
        assertTrue(prompt.startsWith("<|im_start|>system\n"))
        assertTrue(prompt.endsWith("<|im_start|>assistant\n"))
        assertTrue(prompt.contains("<|im_start|>user\n본문:\n본문\n<|im_end|>"))
    }

    @Test
    fun `코드 울타리를 걷어 낸다`() {
        assertEquals("정리한 본문\n둘째 줄", CleanupPrompt.clean("```\n정리한 본문\n둘째 줄\n```"))
        assertEquals("", CleanupPrompt.clean("   "))
    }
}
