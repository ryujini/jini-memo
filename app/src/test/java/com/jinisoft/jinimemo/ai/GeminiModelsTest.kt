package com.jinisoft.jinimemo.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 제미나이 모델 차례(v1.1.5).
 *
 * 새로 만든 키는 `gemini-2.5-flash` 에서 404("no longer available to new users")가 나므로,
 * 2.5 로 시작하되 쓸 수 없으면 3.5 flash-lite 로 다시 시도합니다. 예전 키는 2.5 로 그대로 동작합니다.
 */
class GeminiModelsTest {

    @Test
    fun `먼저 2_5_flash 를 시도한다`() {
        assertEquals("gemini-2.5-flash", GeminiClient.models.first())
        assertEquals(GeminiClient.MODEL, GeminiClient.models.first())
    }

    @Test
    fun `새 키를 위해 3_5 flash-lite 가 다음 차례다`() {
        assertEquals("gemini-3.5-flash-lite", GeminiClient.models[1])
        assertTrue(GeminiClient.FALLBACK_MODELS.contains("gemini-flash-lite-latest"))
    }

    @Test
    fun `모델 이름은 비어 있거나 겹치지 않는다`() {
        val models = GeminiClient.models
        assertTrue(models.all { it.isNotBlank() })
        assertEquals(models.size, models.distinct().size)
    }
}
