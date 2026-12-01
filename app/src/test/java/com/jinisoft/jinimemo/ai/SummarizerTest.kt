package com.jinisoft.jinimemo.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SummarizerTest {

    private val memo = """
        오늘 회의에서는 다음 달 출시 일정을 다시 정했다. 디자인 시안이 늦어져서 출시일을 이틀 미뤘다.
        개발팀은 테스트 자동화를 먼저 붙이기로 했고, 마케팅팀은 사전 예약 페이지를 다음 주까지 만들기로 했다.
        예산은 아직 확정되지 않았지만 광고비는 줄이지 않기로 했다.
        다음 회의는 금요일 오후 세 시에 열기로 했다. 그때까지 각 팀이 준비 상황을 공유한다.
    """.trimIndent()

    @Test
    fun `긴 글은 짧게 줄인다`() {
        val summary = Summarizer.summarize(memo)

        assertTrue(summary.length < memo.length)
        assertTrue(summary.isNotBlank())
    }

    @Test
    fun `요약에 원문 문장을 그대로 쓴다`() {
        val summary = Summarizer.summarize(memo)
        val sentences = Summarizer.splitSentences(memo)

        assertTrue(sentences.any { summary.contains(it) })
    }

    @Test
    fun `짧은 글은 그대로 돌려준다`() {
        val short = "우유 사기"
        assertEquals(short, Summarizer.summarize(short))
    }

    @Test
    fun `빈 글은 빈 값`() {
        assertEquals("", Summarizer.summarize(""))
        assertEquals("", Summarizer.summarize("   "))
    }

    @Test
    fun `문장이 적으면 그대로 이어 준다`() {
        val text = "첫 번째 문장이다. 두 번째 문장이다."
        val summary = Summarizer.summarize(text, maxSentences = 3)
        assertEquals("첫 번째 문장이다. 두 번째 문장이다.", summary)
    }

    @Test
    fun `문장 나누기는 줄바꿈과 마침표를 본다`() {
        val sentences = Summarizer.splitSentences("하나. 둘!\n셋?")

        assertEquals(3, sentences.size)
        assertFalse(sentences.any { it.isBlank() })
    }

    @Test
    fun `자주 나오는 낱말이 점수에 들어간다`() {
        val frequency = Summarizer.wordFrequency("출시 일정 출시 예산 출시")

        assertEquals(3, frequency["출시"])
        assertEquals(1, frequency["예산"])
    }
}
