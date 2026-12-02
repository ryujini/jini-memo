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
 * 키·인터넷이 없을 때 어떤 안내가 나오는지 확인합니다.
 *
 * v1.1.8 부터 선택지는 기본 / 제미나이 API 두 가지이고, 제미나이 키가 비어 있으면
 * 빌드에 넣은 기본 키를 씁니다(그래서 여기서는 '키가 없다'는 빌드에 키도 없을 때만 나옵니다).
 */
class AiRoutingTest {

    @Test
    fun basicNeedsNothingAndUsesItsOwnSummary() {
        val plan = AiRouting.plan(AiModel.BASIC, geminiKey = "", online = false)
        assertEquals(AiRouting.Engine.BASIC, plan.engine)
        assertTrue(plan.ready)
        assertNull(plan.problem)
    }

    @Test
    fun geminiWithoutAKeyAsksForTheKey() {
        val plan = AiRouting.plan(AiModel.GEMINI, geminiKey = "   ", online = true)
        assertEquals(AiRouting.Engine.GEMINI, plan.engine)
        assertFalse(plan.ready)
        assertTrue("키를 넣으라고 안내해야 합니다", plan.problem!!.contains("제미나이 API 키"))
    }

    @Test
    fun geminiWithAKeyIsReady() {
        val plan = AiRouting.plan(AiModel.GEMINI, geminiKey = "AIza-test", online = true)
        assertEquals(AiRouting.Engine.GEMINI, plan.engine)
        assertTrue(plan.ready)
        assertTrue("어떤 Gemini 모델인지 알려 줍니다", plan.label.contains("gemini-2.5-flash"))
    }

    @Test
    fun geminiWithInternetOffExplainsTheSetting() {
        val offline = AiRouting.plan(AiModel.GEMINI, geminiKey = "AIza-test", online = false)
        assertFalse(offline.ready)
        val problem = offline.problem
        assertNotNull(problem)
        assertTrue("인터넷 설정을 안내해야 합니다", problem!!.contains("외부 인터넷 연결"))
        assertTrue(problem.contains("설정"))
        // 기본 모델은 인터넷 없이도 그대로 돕니다.
        assertTrue(AiRouting.plan(AiModel.BASIC, geminiKey = "", online = false).ready)
    }

    @Test
    fun switchingModelSwitchesEngine() {
        val engines = AiModel.entries.map {
            AiRouting.plan(it, "AIza-test", online = true).engine
        }
        assertEquals(listOf(AiRouting.Engine.BASIC, AiRouting.Engine.GEMINI), engines)
    }

    @Test
    fun onlyTwoModelsRemain() {
        assertEquals(2, AiModel.entries.size)
        assertTrue("온디바이스 모델 선택지는 없앴습니다", AiModel.entries.none { it.name.contains("ON_DEVICE") })
        assertTrue("Qwen 이름도 남지 않습니다", AiModel.entries.none { it.label.contains("Qwen") })
    }
}
