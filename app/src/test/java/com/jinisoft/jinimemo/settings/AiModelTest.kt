package com.jinisoft.jinimemo.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 설정에 저장된 AI 모델 값 읽기 (v1.1.8).
 *
 * 온디바이스 모델을 없앴으므로, 예전 버전에서 고른 `ON_DEVICE`·`Qwen`·`Gemma 4` 값은
 * 모두 '기본'으로 옮겨 앱을 업데이트한 폰이 예전 선택 때문에 막히지 않게 합니다.
 */
class AiModelTest {

    @Test
    fun `저장된 이름을 그대로 읽는다`() {
        assertEquals(AiModel.BASIC, AiModel.fromStored("BASIC"))
        assertEquals(AiModel.GEMINI, AiModel.fromStored("GEMINI"))
    }

    @Test
    fun `예전 온디바이스 선택지는 기본으로 옮긴다`() {
        assertEquals(AiModel.BASIC, AiModel.fromStored("ON_DEVICE"))
        assertEquals(AiModel.BASIC, AiModel.fromStored("ON_DEVICE_QWEN"))
        assertEquals(AiModel.BASIC, AiModel.fromStored("GEMMA"))
        assertEquals(AiModel.BASIC, AiModel.fromStored("ON_DEVICE_GEMMA"))
        assertEquals(AiModel.BASIC, AiModel.fromStored("  on_device_qwen  "))
    }

    @Test
    fun `저장된 값이 없거나 모르는 값이면 기본 요약이다`() {
        assertEquals(AiModel.BASIC, AiModel.fromStored(null))
        assertEquals(AiModel.BASIC, AiModel.fromStored(""))
        assertEquals(AiModel.BASIC, AiModel.fromStored("무엇인가"))
    }

    @Test
    fun `선택지는 기본과 제미나이 둘뿐이다`() {
        assertEquals(2, AiModel.entries.size)
        assertEquals(AiModel.BASIC, AiModel.entries[0])
        assertEquals(AiModel.GEMINI, AiModel.entries[1])
        assertTrue("화면에는 '제미나이 API'로 보입니다", AiModel.GEMINI.label == "제미나이 API")
        assertTrue("온디바이스는 없어졌습니다", AiModel.entries.none { it.name.contains("ON_DEVICE") })
    }
}
