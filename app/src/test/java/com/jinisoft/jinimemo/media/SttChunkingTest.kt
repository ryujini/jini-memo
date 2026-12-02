package com.jinisoft.jinimemo.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test


/**
 * 긴 녹음을 조각으로 나누는 규칙 (v1.1.8, '10초 넘는 녹음이 인터넷 오류로 끊기던 문제').
 *
 * 16비트 모노 16kHz = 1초에 32,000바이트.
 */
class SttChunkingTest {

    private val rate = 16_000
    private val bytesPerMs = rate * 2 / 1000 // 32

    /** 말소리처럼 일정한 세기의 소리. */
    private fun tone(ms: Int): ByteArray {
        val bytes = ByteArray(ms * bytesPerMs)
        for (index in bytes.indices step 2) {
            val value = if ((index / 2) % 2 == 0) 8000 else -8000
            bytes[index] = (value and 0xFF).toByte()
            bytes[index + 1] = ((value shr 8) and 0xFF).toByte()
        }
        return bytes
    }

    /** 10초짜리 소리(예전에 '인터넷 연결 안 됨'이 나던 길이). */
    @Test
    fun `10초 녹음은 7초 안팎 두 조각으로 나뉜다`() {
        val pcm = tone(10_000)
        val chunks = SttChunking.split(pcm, rate)

        assertEquals(2, chunks.size)
        chunks.forEach { chunk ->
            val ms = chunk.size.toDouble() / bytesPerMs
            assertTrue("조각이 너무 깁니다: ${ms}ms", ms <= SttChunking.DEFAULT_CHUNK_MS + SttChunking.SEARCH_BACK_MS)
            assertTrue("조각이 너무 짧습니다: ${ms}ms", ms >= 2_500)
        }
    }

    @Test
    fun `조각을 이어 붙이면 원래 소리와 같다`() {
        val pcm = tone(25_000)
        val joined = SttChunking.split(pcm, rate).reduce { acc, bytes -> acc + bytes }
        assertEquals("소리가 빠지거나 겹치면 안 됩니다", pcm.size, joined.size)
        assertTrue(pcm.contentEquals(joined))
    }

    @Test
    fun `짧은 녹음은 나누지 않는다`() {
        val pcm = tone(4_000)
        val chunks = SttChunking.split(pcm, rate)
        assertEquals(1, chunks.size)
        assertTrue(pcm.contentEquals(chunks.single()))
    }

    @Test
    fun `5분 녹음도 모두 조각에 담긴다`() {
        val pcm = tone(300_000)
        val chunks = SttChunking.split(pcm, rate)
        assertTrue("조각이 여러 개여야 합니다", chunks.size >= 40)
        assertEquals(pcm.size, chunks.sumOf { it.size })
        chunks.forEach {
            assertTrue("조각 길이가 7초대여야 합니다", it.size <= (SttChunking.DEFAULT_CHUNK_MS + SttChunking.SEARCH_BACK_MS) * bytesPerMs)
        }
    }

    @Test
    fun `조용한 곳이 있으면 말소리 중간이 아니라 그 근처에서 자른다`() {
        // 6.75~7.0초(자를 자리 바로 앞)는 거의 무음(0), 나머지는 말소리.
        val pcm = ByteArray(14_000 * bytesPerMs)
        var index = 0
        while (index < pcm.size - 1) {
            val ms = index / bytesPerMs
            val value = if (ms in 6_750 until 7_000) 0 else 8_000
            pcm[index] = (value and 0xFF).toByte()
            pcm[index + 1] = ((value shr 8) and 0xFF).toByte()
            index += 2
        }

        val first = SttChunking.split(pcm, rate).first()
        val cutMs = first.size.toDouble() / bytesPerMs
        assertTrue("조용한 곳(6.75초 근처)에서 잘라야 합니다: ${cutMs}ms", cutMs in 6_700.0..7_000.0)
        assertTrue("말소리 한가운데(7초)에서 자르지 않았습니다", cutMs < 7_000.0)
    }
}
