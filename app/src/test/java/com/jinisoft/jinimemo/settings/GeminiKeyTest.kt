package com.jinisoft.jinimemo.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 설정의 제미나이 키가 비어 있을 때 앱에 넣어 둔 기본 키로 넘어가는지(v1.1.5).
 * 빌드에 어떤 키가 들어 있든(빈 값이든) 규칙이 같도록 두 키를 인자로 넘겨 확인합니다.
 */
class GeminiKeyTest {

    @Test
    fun `내 키가 비어 있으면 기본 내장 키를 쓴다`() {
        assertEquals("AQ.builtin-key", effectiveGeminiKey(savedKey = "", builtInKey = "AQ.builtin-key"))
        assertEquals("AQ.builtin-key", effectiveGeminiKey(savedKey = "   ", builtInKey = "AQ.builtin-key"))
    }

    @Test
    fun `내 키가 있으면 내 키가 먼저다`() {
        assertEquals(
            "AQ.my-own-key",
            effectiveGeminiKey(savedKey = "AQ.my-own-key", builtInKey = "AQ.builtin-key"),
        )
    }

    @Test
    fun `둘 다 비어 있으면 빈 값이다`() {
        assertEquals("", effectiveGeminiKey(savedKey = "", builtInKey = ""))
        assertEquals("", effectiveGeminiKey(savedKey = "  ", builtInKey = "  "))
    }

    @Test
    fun `앞뒤 공백은 떼고 쓴다`() {
        assertEquals("AQ.my-own-key", effectiveGeminiKey(savedKey = " AQ.my-own-key \n", builtInKey = ""))
        assertEquals("AQ.builtin-key", effectiveGeminiKey(savedKey = "", builtInKey = " AQ.builtin-key "))
    }

    @Test
    fun `설정에 내 키가 있으면 저장된 키로 표시한다`() {
        val settings = AppSettings(geminiKey = "AQ.my-own-key")
        assertTrue(settings.geminiKeySaved)
        assertEquals("AQ.my-own-key", settings.activeGeminiKey)
        assertTrue(settings.geminiReady)
    }

    @Test
    fun `설정에 키가 비어 있으면 저장된 키는 없는 것으로 본다`() {
        val settings = AppSettings(geminiKey = "  ")
        assertFalse(settings.geminiKeySaved)
        // 내장 키는 CI 빌드에만 들어가므로, 이 테스트에서는 '내 키가 없으면 내장 키 값이 그대로 온다'만 봅니다.
        assertEquals(BuiltInGeminiKey.value, settings.activeGeminiKey)
        assertEquals(BuiltInGeminiKey.value.isNotBlank(), settings.geminiReady)
    }

    @Test
    fun `내 키를 지우면 다시 기본 키로 돌아간다`() {
        val withMyKey = AppSettings(geminiKey = "AQ.my-own-key")
        val afterClear = withMyKey.copy(geminiKey = "")
        assertEquals("AQ.my-own-key", withMyKey.activeGeminiKey)
        assertEquals(BuiltInGeminiKey.value, afterClear.activeGeminiKey)
        assertFalse(afterClear.geminiKeySaved)
    }
}
