package com.jinisoft.jinimemo.nearby

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 블루투스 한 번 쓰기에 담을 본문 크기 계산을 확인합니다. */
class BleChunkTest {

    @Test
    fun `MTU 517 이면 한 번에 480바이트까지 담는다`() {
        assertEquals(514, BleChunk.capacity(517))
        assertEquals(480, BleChunk.chunkSize(517))
        assertTrue(BleChunk.usable(517))
    }

    @Test
    fun `MTU 를 키우지 못한 폰은 블루투스로 보내지 않는다`() {
        assertFalse(BleChunk.usable(23))
        assertEquals(0, BleChunk.chunkSize(23))
    }

    @Test
    fun `프레임이 겨우 들어가는 MTU 부터 보낼 수 있다`() {
        // 34(프레임) + 16(최소 본문) + 3 = 53
        assertFalse(BleChunk.usable(52))
        assertTrue(BleChunk.usable(53))
        assertEquals(16, BleChunk.chunkSize(53))
    }

    @Test
    fun `본문과 프레임이 MTU 안에 들어간다`() {
        for (mtu in 53..517) {
            val chunk = BleChunk.chunkSize(mtu)
            val frame = NearbyProtocol.HEADER_BYTES + 8 + chunk + 16
            assertTrue("MTU $mtu", frame <= BleChunk.capacity(mtu))
        }
    }
}
