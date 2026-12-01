package com.jinisoft.jinimemo.ui

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val KOREA = Locale.KOREA
private val timeFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("a h:mm", KOREA)
private val dateFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("M월 d일", KOREA)
private val fullFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy년 M월 d일 a h:mm", KOREA)

/** 목록에 쓰는 짧은 시각. 오늘이면 "오후 3:12", 아니면 "11월 29일". */
fun formatListTime(millis: Long, now: Long = System.currentTimeMillis()): String {
    if (millis <= 0L) return ""
    val zone = ZoneId.systemDefault()
    val time = Instant.ofEpochMilli(millis).atZone(zone)
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    return if (time.toLocalDate() == today) time.format(timeFormat) else time.toLocalDate().format(dateFormat)
}

/** 편집 화면 아래에 쓰는 자세한 시각. */
fun formatSavedTime(millis: Long): String =
    Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(fullFormat)
