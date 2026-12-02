package com.jinisoft.jinimemo.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

class EventJsonTest {

    private val now: ZonedDateTime =
        ZonedDateTime.of(LocalDateTime.of(2026, 12, 2, 11, 33), ZoneId.of("Asia/Seoul"))

    @Test
    fun `코드 울타리와 앞뒤 말을 걷어내고 JSON 만 읽는다`() {
        val raw = """
            좋아요, 이렇게 정리했습니다.
            ```json
            {"title":"치과 예약","start":"2026-12-03T15:00","end":"2026-12-03T16:00","description":"내일 오후 3시 치과"}
            ```
        """.trimIndent()
        assertEquals("{\"title\":\"치과 예약\",\"start\":\"2026-12-03T15:00\",\"end\":\"2026-12-03T16:00\",\"description\":\"내일 오후 3시 치과\"}", EventJson.clean(raw))
        val answer = EventJson.parse(raw)
        assertEquals("치과 예약", answer?.title)
        assertEquals(LocalDateTime.of(2026, 12, 3, 15, 0), answer?.start)
    }

    @Test
    fun `중괄호가 글 안에 있어도 짝이 맞는 곳까지만 읽는다`() {
        val raw = "설명 {본문} {\"title\":\"회의\",\"start\":\"2026-12-04 09:00\"}"
        val answer = EventJson.parse(raw)
        assertEquals("회의", answer?.title)
        assertEquals(LocalDateTime.of(2026, 12, 4, 9, 0), answer?.start)
        assertNull(answer?.end)
    }

    @Test
    fun `JSON 이 아니면 null`() {
        assertNull(EventJson.parse("죄송해요, 잘 모르겠습니다."))
        assertNull(EventJson.parse(""))
    }

    @Test
    fun `모델이 비운 칸은 기본 파서 값으로 채운다`() {
        val text = "12월 5일 오후 2시 팀 회의"
        val (draft, usedModel) = EventJson.toDraft("{\"title\":\"팀 회의\"}", text, now)
        assertTrue(usedModel)
        assertEquals("팀 회의", draft.title)
        assertEquals(LocalDateTime.of(2026, 12, 5, 14, 0), draft.start)
        assertEquals(LocalDateTime.of(2026, 12, 5, 15, 0), draft.end)
    }

    @Test
    fun `끝이 시작보다 빠르면 기본 길이로 고친다`() {
        val (draft, _) = EventJson.toDraft(
            "{\"title\":\"약속\",\"start\":\"2026-12-05T15:00\",\"end\":\"2026-12-05T14:00\"}",
            "12월 5일 오후 3시 약속",
            now,
        )
        assertEquals(LocalDateTime.of(2026, 12, 5, 16, 0), draft.end)
    }

    @Test
    fun `모델 답을 못 읽으면 기본 파서만 쓴다`() {
        val (draft, usedModel) = EventJson.toDraft("모르겠어요", "내일 오후 3시 치과", now)
        assertFalse(usedModel)
        assertEquals(LocalDateTime.of(2026, 12, 3, 15, 0), draft.start)
        assertEquals("치과", draft.title)
    }

    @Test
    fun `프롬프트에 지금 시각과 메모가 들어간다`() {
        val prompt = EventJson.geminiPrompt("내일 3시 회의", now)
        assertTrue(prompt.contains("2026-12-02"))
        assertTrue(prompt.contains("Asia/Seoul"))
        assertTrue(prompt.contains("내일 3시 회의"))
        assertTrue(prompt.contains("JSON"))

        val qwen = EventJson.qwenPrompt("내일 3시 회의", now)
        assertTrue(qwen.startsWith("<|im_start|>system"))
        assertTrue(qwen.endsWith("<|im_start|>assistant\n"))
    }
}
