package com.jinisoft.jinimemo.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

class EventParserTest {

    // 2026-12-02(수) 11:33 서울
    private val now: ZonedDateTime =
        ZonedDateTime.of(LocalDateTime.of(2026, 12, 2, 11, 33), ZoneId.of("Asia/Seoul"))

    @Test
    fun `내일 오후 세시 치과 예약`() {
        val draft = EventParser.parse("내일 오후 3시 치과 예약", now)
        assertEquals(LocalDateTime.of(2026, 12, 3, 15, 0), draft.start)
        assertEquals(LocalDateTime.of(2026, 12, 3, 16, 0), draft.end)
        assertEquals("치과 예약", draft.title)
        assertTrue(draft.dateFound)
        assertTrue(draft.timeFound)
    }

    @Test
    fun `날짜와 시간 범위를 함께 읽는다`() {
        val draft = EventParser.parse("12월 5일 14:00~15:30 팀 회의", now)
        assertEquals(LocalDateTime.of(2026, 12, 5, 14, 0), draft.start)
        assertEquals(LocalDateTime.of(2026, 12, 5, 15, 30), draft.end)
        assertEquals("팀 회의", draft.title)
    }

    @Test
    fun `오전과 오후를 구분한다`() {
        val draft = EventParser.parse("2026년 12월 10일 오전 9시 30분 병원", now)
        assertEquals(LocalDateTime.of(2026, 12, 10, 9, 30), draft.start)
        assertEquals("병원", draft.title)
    }

    @Test
    fun `저녁 시각은 오후로 읽는다`() {
        val draft = EventParser.parse("12월 7일 저녁 7시 반 저녁 약속", now)
        assertEquals(LocalDateTime.of(2026, 12, 7, 19, 30), draft.start)
        assertEquals("저녁 약속", draft.title)
    }

    @Test
    fun `요일만 적으면 다가오는 그 요일`() {
        // 2026-12-02 는 수요일 → 금요일은 12-04
        val draft = EventParser.parse("금요일 오후 2시 미팅", now)
        assertEquals(LocalDateTime.of(2026, 12, 4, 14, 0), draft.start)
    }

    @Test
    fun `다음 주 월요일`() {
        val draft = EventParser.parse("다음 주 월요일 오전 10시 회의", now)
        assertEquals(LocalDateTime.of(2026, 12, 7, 10, 0), draft.start)
    }

    @Test
    fun `시간만 있으면 지난 시각은 내일로`() {
        val draft = EventParser.parse("아침 8시에 은행", now)
        assertEquals(LocalDateTime.of(2026, 12, 3, 8, 0), draft.start)
        assertFalse(draft.dateFound)
    }

    @Test
    fun `오전 오후 표시가 없으면 지난 시각은 오후로`() {
        // 지금 11:33, "3시" → 오늘 15:00
        val draft = EventParser.parse("3시에 전화", now)
        assertEquals(LocalDateTime.of(2026, 12, 2, 15, 0), draft.start)
    }

    @Test
    fun `길이 표현으로 끝 시간을 잡는다`() {
        val draft = EventParser.parse("12월 4일 오후 1시부터 2시간 동안 워크숍", now)
        assertEquals(LocalDateTime.of(2026, 12, 4, 13, 0), draft.start)
        assertEquals(LocalDateTime.of(2026, 12, 4, 15, 0), draft.end)
    }

    @Test
    fun `날짜도 시간도 없으면 내일 오전 아홉시`() {
        val draft = EventParser.parse("그냥 메모 내용", now)
        assertEquals(LocalDateTime.of(2026, 12, 3, 9, 0), draft.start)
        assertFalse(draft.dateFound)
        assertFalse(draft.timeFound)
        assertEquals("그냥 메모 내용", draft.title)
    }

    @Test
    fun `이미 지난 날짜 없이 적힌 월일은 내년으로`() {
        val draft = EventParser.parse("1월 5일 오후 3시 신년회", now)
        assertEquals(LocalDateTime.of(2027, 1, 5, 15, 0), draft.start)
    }

    @Test
    fun `제목에서 날짜와 시간 표현을 걷어낸다`() {
        assertEquals("치과 예약", EventParser.titleFrom("내일 오후 3시 치과 예약"))
        assertEquals("팀 회의", EventParser.titleFrom("12월 5일 14:00 팀 회의"))
        assertEquals("", EventParser.titleFrom("내일 오후 3시"))
    }

    @Test
    fun `잘못된 날짜는 읽지 않는다`() {
        assertNull(EventJson.dateTime("2026-13-45T99:99"))
        assertEquals(LocalDateTime.of(2026, 12, 5, 0, 0), EventJson.dateTime("2026-12-05"))
        assertEquals(
            LocalDateTime.of(2026, 12, 5, 15, 30),
            EventJson.dateTime("2026-12-05T15:30:00+09:00"),
        )
    }
}
