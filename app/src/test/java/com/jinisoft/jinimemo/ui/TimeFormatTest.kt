package com.jinisoft.jinimemo.ui

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.util.TimeZone

class TimeFormatTest {

    private lateinit var original: TimeZone

    @Before
    fun setUp() {
        original = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Seoul"))
    }

    @After
    fun tearDown() {
        TimeZone.setDefault(original)
    }

    private fun millisOf(text: String): Long =
        java.time.LocalDateTime.parse(text)
            .atZone(java.time.ZoneId.of("Asia/Seoul"))
            .toInstant()
            .toEpochMilli()

    @Test
    fun `오늘 쓴 메모는 시각으로 보여 준다`() {
        val saved = millisOf("2026-12-01T15:12:00")
        val now = millisOf("2026-12-01T20:00:00")

        assertEquals("오후 3:12", formatListTime(saved, now))
    }

    @Test
    fun `며칠 전 메모는 날짜로 보여 준다`() {
        val saved = millisOf("2026-11-29T09:05:00")
        val now = millisOf("2026-12-01T08:00:00")

        assertEquals("11월 29일", formatListTime(saved, now))
    }

    @Test
    fun `저장 시각이 없으면 빈 글자를 돌려준다`() {
        assertEquals("", formatListTime(0L))
    }

    @Test
    fun `자세한 저장 시각을 보여 준다`() {
        assertEquals("2026년 12월 1일 오후 3:12", formatSavedTime(millisOf("2026-12-01T15:12:00")))
    }
}
