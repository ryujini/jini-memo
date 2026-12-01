package com.jinisoft.jinimemo.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 설정에 저장된 AI 모델 값 읽기 (v1.1.4, 요구사항 3).
 *
 * 예전 버전에서 고른 `온디바이스 Qwen 1.5B`·`Gemma 4` 같은 값도 모두
 * 온디바이스 Qwen 하나로 옮겨, 앱을 업데이트한 폰이 예전 선택 때문에 막히지 않게 합니다.
 */
class AiModelTest {

    @Test
    fun `저장된 이름을 그대로 읽는다`() {
        assertEquals(AiModel.BASIC, AiModel.fromStored("BASIC"))
        assertEquals(AiModel.ON_DEVICE, AiModel.fromStored("ON_DEVICE"))
        assertEquals(AiModel.GEMINI, AiModel.fromStored("GEMINI"))
    }

    @Test
    fun `예전에 고른 값은 온디바이스 Qwen 으로 옮긴다`() {
        assertEquals(AiModel.ON_DEVICE, AiModel.fromStored("ON_DEVICE_QWEN"))
        assertEquals(AiModel.ON_DEVICE, AiModel.fromStored("GEMMA"))
        assertEquals(AiModel.ON_DEVICE, AiModel.fromStored("ON_DEVICE_GEMMA"))
        assertEquals(AiModel.ON_DEVICE, AiModel.fromStored("  on_device_qwen  "))
    }

    @Test
    fun `저장된 값이 없거나 모르는 값이면 기본 요약이다`() {
        assertEquals(AiModel.BASIC, AiModel.fromStored(null))
        assertEquals(AiModel.BASIC, AiModel.fromStored(""))
        assertEquals(AiModel.BASIC, AiModel.fromStored("무엇인가"))
    }

    @Test
    fun `온디바이스 선택지는 하나만 남는다`() {
        val onDevice = AiModel.entries.filter { it.name.contains("ON_DEVICE") }
        assertEquals("Gemma 선택지를 없애고 Qwen 하나만 남깁니다", 1, onDevice.size)
        assertEquals(AiModel.ON_DEVICE, onDevice.single())
        assertTrue(
            "화면에 Qwen 과 지니 앱 공유가 보여야 합니다",
            onDevice.single().label.contains("Qwen2.5-1.5B") && onDevice.single().label.contains("지니 앱 공유")
        )
        assertTrue("Gemma 라는 이름은 더 이상 쓰지 않습니다", AiModel.entries.none { it.label.contains("Gemma") })
    }
}
