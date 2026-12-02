package com.jinisoft.jinimemo.net

import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 설정 › 인터넷의 '외부 인터넷 연결 허용' 스위치가 앱 전체의 네트워크 사용을 막는지 (v1.1.8).
 */
class NetworkGateTest {

    @After
    fun tearDown() {
        NetworkGate.reset()
    }

    @Test
    fun `처음에는 외부 인터넷을 허용한다`() {
        NetworkGate.reset()
        assertTrue(NetworkGate.isAllowed)
        assertFalse(NetworkGate.isBlocked)
    }

    @Test
    fun `끄면 막히고 켜면 다시 허용한다`() {
        NetworkGate.set(false)
        assertTrue(NetworkGate.isBlocked)
        assertFalse(NetworkGate.isAllowed)

        NetworkGate.set(true)
        assertTrue(NetworkGate.isAllowed)
        assertFalse(NetworkGate.isBlocked)
    }

    @Test
    fun `막혔을 때 안내는 설정 이름과 위치를 알려 준다`() {
        assertTrue(NetworkGate.BLOCKED_MESSAGE.contains("외부 인터넷 연결"))
        assertTrue(NetworkGate.BLOCKED_MESSAGE.contains("설정"))

        val message = NetworkGate.blockedMessage("음성 받아쓰기")
        assertTrue("무엇을 못 하는지 알려 줍니다", message.contains("음성 받아쓰기"))
        assertTrue("어디서 켜는지 알려 줍니다", message.contains("설정 › 인터넷"))
    }

    @Test
    fun `설정값이 꺼져 있으면 onlineReady 도 거짓이다`() {
        NetworkGate.reset()
        val on = com.jinisoft.jinimemo.settings.AppSettings(internetAllowed = true)
        val off = com.jinisoft.jinimemo.settings.AppSettings(internetAllowed = false)

        assertTrue(on.onlineReady)
        assertFalse(off.onlineReady)
    }
}
