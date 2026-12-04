package com.jinisoft.jinimemo.nearby

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 이어받기 위치 계산과 중복 무시, 이미 받은 전송 기억을 확인합니다. */
class ReceiveTest {

    @Test
    fun `처음 오는 토막은 그대로 받는다`() {
        val plan = Receive.plan(goodOffset = 0L, totalBytes = 1_000L, offset = 0L, length = 100)
        assertEquals(Receive.ACCEPT, plan.code)
        assertEquals(0, plan.skip)
        assertEquals(100, plan.length)
        assertEquals(100L, plan.nextOffset)
        assertTrue(plan.accepted)
    }

    @Test
    fun `이미 받은 토막이 다시 와도 두 번 쓰지 않는다`() {
        val plan = Receive.plan(goodOffset = 300L, totalBytes = 1_000L, offset = 200L, length = 100)
        assertEquals(Receive.DUPLICATE, plan.code)
        assertEquals(0, plan.length)
        assertEquals(300L, plan.nextOffset)
        assertFalse(plan.accepted)
    }

    @Test
    fun `일부만 겹치면 겹친 부분만 건너뛰고 나머지를 붙인다`() {
        val plan = Receive.plan(goodOffset = 250L, totalBytes = 1_000L, offset = 200L, length = 100)
        assertEquals(Receive.ACCEPT, plan.code)
        assertEquals(50, plan.skip)
        assertEquals(50, plan.length)
        assertEquals(300L, plan.nextOffset)
    }

    @Test
    fun `중간이 비면 받은 위치부터 다시 보내 달라고 한다`() {
        val plan = Receive.plan(goodOffset = 200L, totalBytes = 1_000L, offset = 400L, length = 100)
        assertEquals(Receive.GAP, plan.code)
        assertEquals(200L, plan.nextOffset)
        assertEquals(0, plan.length)
    }

    @Test
    fun `전체 크기를 넘어서면 받지 않는다`() {
        val plan = Receive.plan(goodOffset = 950L, totalBytes = 1_000L, offset = 950L, length = 100)
        assertEquals(Receive.OVERRUN, plan.code)
        assertEquals(950L, plan.nextOffset)
    }

    @Test
    fun `빈 토막은 무시한다`() {
        val plan = Receive.plan(goodOffset = 10L, totalBytes = 100L, offset = 10L, length = 0)
        assertEquals(Receive.EMPTY, plan.code)
        assertEquals(10L, plan.nextOffset)
    }

    @Test
    fun `진행률은 0과 1 사이로 계산한다`() {
        assertEquals(0f, Receive.progress(0L, 1_000L), 0.0001f)
        assertEquals(0.5f, Receive.progress(500L, 1_000L), 0.0001f)
        assertEquals(1f, Receive.progress(1_200L, 1_000L), 0.0001f)
        assertEquals(0f, Receive.progress(10L, 0L), 0.0001f)
    }

    @Test
    fun `받은 전송 번호는 다시 저장하지 않는다`() {
        val ledger = TransferLedger(listOf("A"))
        assertTrue(ledger.isDuplicate("A"))
        assertFalse(ledger.isDuplicate("B"))
        ledger.remember("B")
        assertTrue(ledger.isDuplicate("B"))
        assertEquals(listOf("A", "B"), ledger.snapshot())
    }

    @Test
    fun `기억은 정한 개수만 남는다`() {
        val ledger = TransferLedger(capacity = 3)
        ledger.remember("1")
        ledger.remember("2")
        ledger.remember("3")
        ledger.remember("4")
        assertEquals(listOf("2", "3", "4"), ledger.snapshot())
        assertFalse(ledger.isDuplicate("1"))
    }
}
