package com.jinisoft.jinimemo.ai

import com.jinisoft.jinimemo.settings.AiModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 설정의 AI 모델 전환 — 고른 모델이 어느 엔진으로 가고,
 * 모델·키가 없을 때 어떤 안내가 나오는지 확인합니다.
 *
 * v1.1.4 부터 온디바이스는 Qwen2.5-1.5B 하나입니다(요구사항 3).
 */
class AiRoutingTest {

    @Test
    fun basicNeedsNothingAndUsesItsOwnSummary() {
        val plan = AiRouting.plan(AiModel.BASIC, geminiKey = "", onDeviceReady = false)
        assertEquals(AiRouting.Engine.BASIC, plan.engine)
        assertTrue(plan.ready)
        assertNull(plan.problem)
    }

    @Test
    fun onDeviceRunsWhenTheSharedQwenModelIsThere() {
        val plan = AiRouting.plan(AiModel.ON_DEVICE, geminiKey = "", onDeviceReady = true)
        assertEquals(AiRouting.Engine.ON_DEVICE, plan.engine)
        assertTrue(plan.ready)
        assertTrue("설정에 보이는 이름", plan.label.contains("Qwen2.5-1.5B"))
        assertFalse("Gemma 선택지는 없어졌습니다", plan.label.contains("Gemma"))
    }

    @Test
    fun onDeviceWithoutAModelExplainsWhereToGetIt() {
        val plan = AiRouting.plan(AiModel.ON_DEVICE, geminiKey = "", onDeviceReady = false)
        assertEquals(AiRouting.Engine.ON_DEVICE, plan.engine)
        assertFalse(plan.ready)
        val problem = plan.problem
        assertNotNull(problem)
        assertTrue("모델을 받거나 다른 앱에서 가져오라고 안내해야 합니다", problem!!.contains("설정 > AI 모델"))
        assertTrue(problem.contains("다른 지니 앱"))
    }

    @Test
    fun geminiWithoutAKeyAsksForTheKey() {
        val plan = AiRouting.plan(AiModel.GEMINI, geminiKey = "   ", onDeviceReady = false)
        assertEquals(AiRouting.Engine.GEMINI, plan.engine)
        assertFalse(plan.ready)
        assertTrue("키를 넣으라고 안내해야 합니다", plan.problem!!.contains("제미나이 API 키"))
    }

    @Test
    fun geminiWithAKeyIsReady() {
        val plan = AiRouting.plan(AiModel.GEMINI, geminiKey = "AIza-test", onDeviceReady = false)
        assertEquals(AiRouting.Engine.GEMINI, plan.engine)
        assertTrue(plan.ready)
        assertTrue("어떤 Gemini 모델인지 알려 줍니다", plan.label.contains("gemini-2.5-flash"))
    }

    @Test
    fun switchingModelSwitchesEngine() {
        val order = AiModel.entries
        val engines = order.map {
            AiRouting.plan(it, "AIza-test", onDeviceReady = true).engine
        }
        assertEquals(
            listOf(AiRouting.Engine.BASIC, AiRouting.Engine.ON_DEVICE, AiRouting.Engine.GEMINI),
            engines
        )
    }
}
