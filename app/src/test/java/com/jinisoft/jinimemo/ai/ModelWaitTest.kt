package com.jinisoft.jinimemo.ai

import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 모델을 기다리는 일의 시간 제한 (v1.1.4, 요구사항 1).
 *
 * ML Kit 손글씨 모델이 응답하지 않을 때 화면이 무한히 돌지 않도록, 기다리다 지나면
 * null 이 되어 '실패'로 다룰 수 있는지 확인합니다.
 */
class ModelWaitTest {

    @Test
    fun `제한 시간 안에 끝나면 값을 그대로 돌려준다`() = runBlocking {
        assertEquals(7, awaitWithin(500L) { 7 })
        assertEquals("글자", awaitWithin(500L) { "글자" })
    }

    @Test
    fun `응답이 없으면 기다리다 그만두고 null 을 돌려준다`() = runBlocking {
        val started = System.currentTimeMillis()
        val result = awaitWithin(60L) {
            delay(5_000L)
            "늦은 답"
        }
        val spent = System.currentTimeMillis() - started

        assertNull("시간이 지나면 null", result)
        assertTrue("5초를 다 기다리지 않고 60ms 근처에서 그칩니다 ($spent ms)", spent < 2_000L)
    }

    @Test
    fun `그 밖의 예외는 시간 제한과 상관없이 그대로 올라간다`() = runBlocking {
        val error = runCatching {
            awaitWithin(500L) { throw IllegalStateException("모델을 내려받지 못했습니다") }
        }.exceptionOrNull()

        assertTrue(error is IllegalStateException)
    }

    @Test
    fun `모델을 기다리는 시간은 25초로 잡혀 있다`() {
        assertEquals(25_000L, HANDWRITING_MODEL_TIMEOUT_MS)
        assertTrue("글자 인식은 모델보다 짧게 기다립니다", HANDWRITING_RECOGNIZE_TIMEOUT_MS <= HANDWRITING_MODEL_TIMEOUT_MS)
    }

    @Test
    fun `시간 초과 안내는 인터넷과 구글 플레이 서비스를 확인하라고 알려 준다`() {
        assertTrue(MODEL_TIMEOUT_MESSAGE.contains("인터넷"))
        assertTrue(MODEL_TIMEOUT_MESSAGE.contains("Google Play 서비스"))
        assertTrue(MODEL_DOWNLOAD_FAILED_MESSAGE.contains("인터넷"))
        assertTrue(MODEL_DOWNLOAD_FAILED_MESSAGE.contains("Google Play 서비스"))
        assertTrue(RECOGNIZE_TIMEOUT_MESSAGE.contains("다시 시도"))
    }
}
