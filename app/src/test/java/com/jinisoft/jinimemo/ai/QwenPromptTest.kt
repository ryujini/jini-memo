package com.jinisoft.jinimemo.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QwenPromptTest {

    @Test
    fun `Qwen2_5 채팅 템플릿으로 감싼다`() {
        val prompt = QwenPrompt.build("우유 사기")

        assertEquals(
            "<|im_start|>system\n" +
                QwenPrompt.SYSTEM_PROMPT +
                "<|im_end|>\n" +
                "<|im_start|>user\n" +
                "다음 메모를 요약해 주세요:\n" +
                "우유 사기\n" +
                "<|im_end|>\n" +
                "<|im_start|>assistant\n",
            prompt,
        )
    }

    @Test
    fun `긴 메모는 입력 상한까지만 넣는다`() {
        val memo = "가".repeat(QwenPrompt.MAX_INPUT_CHARS + 500)
        val prompt = QwenPrompt.build(memo)
        val body = prompt.substringAfter("다음 메모를 요약해 주세요:\n").substringBefore("\n<|im_end|>")

        assertEquals(QwenPrompt.MAX_INPUT_CHARS, body.length)
    }

    @Test
    fun `특수 토큰과 연속 줄바꿈을 걷어 낸다`() {
        val raw = "회의에서 출시일을 이틀 미뤘다.\n\n\n<|im_end|>\n<|endoftext|>"

        assertEquals("회의에서 출시일을 이틀 미뤘다.", QwenPrompt.clean(raw))
    }

    @Test
    fun `지시문을 되풀이하면 답만 남긴다`() {
        val raw = "다음 메모를 요약해 주세요:\n우유와 계란을 사야 한다. 금요일 회의는 세 시다."

        assertEquals("우유와 계란을 사야 한다. 금요일 회의는 세 시다.", QwenPrompt.clean(raw))
    }

    @Test
    fun `마크다운 기호와 글머리 기호를 없앤다`() {
        val raw = "**요약**\n- 첫째 내용\n- 둘째 내용"

        val cleaned = QwenPrompt.clean(raw)
        assertFalse(cleaned.contains("*"))
        assertFalse(cleaned.contains("- "))
        assertTrue(cleaned.contains("첫째 내용"))
    }
}
