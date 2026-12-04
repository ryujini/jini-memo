package com.jinisoft.jinimemo.nearby

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 신호 세기로 '바로 옆'을 정하는 규칙(히스테리시스)을 확인합니다. */
class ProximityGateTest {

    @Test
    fun `보통 감도는 세 번 연속 세야 가깝다고 본다`() {
        val gate = ProximityGate(NearbySensitivity.NORMAL)
        assertFalse(gate.onRssi(-60))
        assertFalse(gate.onRssi(-62))
        assertTrue(gate.onRssi(-64))
        assertTrue(gate.isNear)
    }

    @Test
    fun `경계에서 흔들려도 상태가 깜빡이지 않는다`() {
        val gate = ProximityGate(NearbySensitivity.NORMAL)
        repeat(3) { gate.onRssi(-60) }
        assertTrue(gate.isNear)
        // 가까움 기준(-68)과 멀어짐 기준(-78) 사이 값은 상태를 바꾸지 않습니다.
        assertTrue(gate.onRssi(-72))
        assertTrue(gate.onRssi(-74))
        assertTrue(gate.isNear)
    }

    @Test
    fun `확실히 멀어지면 멀어졌다고 본다`() {
        val gate = ProximityGate(NearbySensitivity.NORMAL)
        repeat(3) { gate.onRssi(-55) }
        assertTrue(gate.isNear)
        assertTrue(gate.onRssi(-80))
        assertTrue(gate.onRssi(-82))
        assertFalse(gate.onRssi(-85))
        assertFalse(gate.isNear)
    }

    @Test
    fun `감도를 둔감하게 하면 더 가까워야 잡는다`() {
        val low = ProximityGate(NearbySensitivity.LOW)
        repeat(4) { assertFalse(low.onRssi(-70)) }
        assertFalse(low.isNear)

        val high = ProximityGate(NearbySensitivity.HIGH)
        assertFalse(high.onRssi(-56))
        assertTrue(high.onRssi(-58))
        assertTrue(high.isNear)
    }

    @Test
    fun `값이 없으면 판단하지 않는다`() {
        val gate = ProximityGate(NearbySensitivity.HIGH)
        assertFalse(gate.onRssi(0))
        assertFalse(gate.onRssi(127))
        assertFalse(gate.isNear)
    }

    @Test
    fun `저장된 이름이 없거나 이상하면 보통으로 돌아온다`() {
        assertEquals(NearbySensitivity.NORMAL, NearbySensitivity.fromStored(null))
        assertEquals(NearbySensitivity.NORMAL, NearbySensitivity.fromStored("WHAT"))
        assertEquals(NearbySensitivity.LOW, NearbySensitivity.fromStored("LOW"))
    }
}
