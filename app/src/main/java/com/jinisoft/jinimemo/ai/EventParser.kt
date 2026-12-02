package com.jinisoft.jinimemo.ai

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.temporal.TemporalAdjusters

/**
 * 메모 본문에서 일정(제목·시작·끝·설명)을 뽑아낸 결과.
 *
 * 날짜·시간을 찾지 못했으면 [dateFound]/[timeFound] 가 false 이고, 그때는
 * 사용자가 확인 팝업에서 직접 고르도록 기본값(내일 오전 9시 등)이 들어 있습니다.
 */
data class EventDraft(
    val title: String,
    val start: LocalDateTime,
    val end: LocalDateTime,
    val description: String,
    val dateFound: Boolean = true,
    val timeFound: Boolean = true,
) {
    val valid: Boolean get() = end.isAfter(start)
}

/**
 * '기본' AI 모델(1번)에 쓰는 한국어 날짜·시간 파서.
 *
 * 외부 AI 없이 본문 글자만 보고 일정을 뽑습니다. 예:
 * - "내일 오후 3시 치과 예약" → 다음 날 15:00~16:00, 제목 "치과 예약"
 * - "12월 5일 14:00~15:30 팀 회의" → 12월 5일 14:00~15:30, 제목 "팀 회의"
 * - "다음 주 월요일 저녁 7시 반 약속" → 다음 주 월요일 19:30
 *
 * 안드로이드 클래스에 기대지 않는 순수 Kotlin 이라 단위 테스트로 확인합니다.
 */
object EventParser {

    /** 일정 하나의 기본 길이(분). 끝 시간을 못 찾으면 이만큼으로 잡습니다. */
    const val DEFAULT_MINUTES = 60L

    /** 제목 길이 상한. */
    const val MAX_TITLE = 60

    /** 설명 길이 상한. */
    const val MAX_DESCRIPTION = 2000

    /** [text] 에서 일정을 뽑습니다. 날짜·시간이 없으면 [now] 기준 기본값을 채웁니다. */
    fun parse(text: String, now: ZonedDateTime = ZonedDateTime.now()): EventDraft {
        val clean = normalize(text)
        val today = now.toLocalDate()
        val nowDateTime = now.toLocalDateTime()

        val date = findDate(clean, today)
        val times = findTimes(clean)

        var start: LocalDateTime
        var dateFound = date != null
        var timeFound = times != null

        when {
            date != null && times != null -> {
                start = LocalDateTime.of(date, times.start)
                if (!times.hasMarker && start.isBefore(nowDateTime)) {
                    // "3시"처럼 오전/오후를 안 적었으면 지난 시각일 때 오후로 한 번 더 봅니다.
                    val afternoon = LocalDateTime.of(date, plusTwelve(times.start))
                    if (afternoon.isAfter(nowDateTime)) start = afternoon
                }
            }
            date != null -> start = LocalDateTime.of(date, LocalTime.of(9, 0))
            times != null -> {
                var day = today
                var candidate = LocalDateTime.of(day, times.start)
                if (!times.hasMarker && candidate.isBefore(nowDateTime)) {
                    val afternoon = LocalDateTime.of(day, plusTwelve(times.start))
                    if (afternoon.isAfter(nowDateTime)) candidate = afternoon
                }
                if (candidate.isBefore(nowDateTime)) {
                    day = day.plusDays(1)
                    candidate = LocalDateTime.of(day, candidate.toLocalTime())
                }
                start = candidate
                dateFound = false
            }
            else -> {
                start = LocalDateTime.of(today.plusDays(1), LocalTime.of(9, 0))
                dateFound = false
                timeFound = false
            }
        }

        val end = when {
            times?.end != null -> {
                var value = LocalDateTime.of(start.toLocalDate(), times.end)
                if (!value.isAfter(start)) value = value.plusDays(1)
                value
            }
            times?.durationMinutes != null -> start.plusMinutes(times.durationMinutes)
            else -> start.plusMinutes(DEFAULT_MINUTES)
        }

        return EventDraft(
            title = titleFrom(clean),
            start = start,
            end = end,
            description = clean.take(MAX_DESCRIPTION).trim(),
            dateFound = dateFound,
            timeFound = timeFound,
        )
    }

    // -- 날짜 -------------------------------------------------------------

    private val FULL_DATE = Regex("(\\d{4})\\s*[년./-]\\s*(\\d{1,2})\\s*[월./-]\\s*(\\d{1,2})\\s*일?")
    private val MONTH_DAY = Regex("(?<!\\d)(\\d{1,2})\\s*월\\s*(\\d{1,2})\\s*일")
    private val SLASH_DATE = Regex("(?<![\\d:])(\\d{1,2})/(\\d{1,2})(?![\\d:])")
    private val WEEKDAY = Regex("(이번\\s*주|다음\\s*주|담주|다다음\\s*주)?\\s*(월|화|수|목|금|토|일)\\s*요일")
    private val RELATIVE = Regex("(오늘|금일|내일|명일|모레|글피|어제)")
    private val WEEKEND = Regex("주말")

    private fun findDate(text: String, today: LocalDate): LocalDate? {
        FULL_DATE.find(text)?.let { match ->
            val year = match.groupValues[1].toIntOrNull()
            val month = match.groupValues[2].toIntOrNull()
            val day = match.groupValues[3].toIntOrNull()
            if (year != null && month != null && day != null) {
                runCatching { LocalDate.of(year, month, day) }.getOrNull()?.let { return it }
            }
        }
        MONTH_DAY.find(text)?.let { match ->
            val month = match.groupValues[1].toIntOrNull()
            val day = match.groupValues[2].toIntOrNull()
            if (month != null && day != null) {
                nextMonthDay(today, month, day)?.let { return it }
            }
        }
        SLASH_DATE.find(text)?.let { match ->
            val month = match.groupValues[1].toIntOrNull()
            val day = match.groupValues[2].toIntOrNull()
            if (month != null && day != null && month in 1..12 && day in 1..31) {
                nextMonthDay(today, month, day)?.let { return it }
            }
        }
        RELATIVE.find(text)?.let { match ->
            val days = when (match.value) {
                "내일", "명일" -> 1L
                "모레" -> 2L
                "글피" -> 3L
                "어제" -> -1L
                else -> 0L
            }
            return today.plusDays(days)
        }
        WEEKDAY.find(text)?.let { match ->
            val modifier = match.groupValues[1].replace(" ", "")
            val weekday = dayOfWeek(match.groupValues[2])
            if (weekday != null) {
                return when (modifier) {
                    "다음주", "담주" -> today.with(TemporalAdjusters.next(weekday))
                    "다다음주" -> today.with(TemporalAdjusters.next(weekday)).plusWeeks(1)
                    else -> today.with(TemporalAdjusters.nextOrSame(weekday))
                }
            }
        }
        if (WEEKEND.containsMatchIn(text)) {
            return today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SATURDAY))
        }
        return null
    }

    /** 월·일만 적혔으면 올해로 보고, 이미 지났으면 내년으로 봅니다. */
    private fun nextMonthDay(today: LocalDate, month: Int, day: Int): LocalDate? {
        val thisYear = runCatching { LocalDate.of(today.year, month, day) }.getOrNull() ?: return null
        return if (thisYear.isBefore(today)) {
            runCatching { LocalDate.of(today.year + 1, month, day) }.getOrNull() ?: thisYear
        } else {
            thisYear
        }
    }

    private fun dayOfWeek(text: String): DayOfWeek? = when (text) {
        "월" -> DayOfWeek.MONDAY
        "화" -> DayOfWeek.TUESDAY
        "수" -> DayOfWeek.WEDNESDAY
        "목" -> DayOfWeek.THURSDAY
        "금" -> DayOfWeek.FRIDAY
        "토" -> DayOfWeek.SATURDAY
        "일" -> DayOfWeek.SUNDAY
        else -> null
    }

    // -- 시간 -------------------------------------------------------------

    private data class Times(
        val start: LocalTime,
        val end: LocalTime?,
        val durationMinutes: Long?,
        val hasMarker: Boolean,
        val range: IntRange,
    )

    private const val MERIDIEM_WORDS = "오전|오후|아침|점심|저녁|밤|낮|새벽|정오|자정"
    private val MERIDIEM = Regex(MERIDIEM_WORDS)
    private val KOREAN_TIME = Regex("($MERIDIEM_WORDS)?\\s*(\\d{1,2})\\s*시(?!\\s*간)(?:\\s*(\\d{1,2})\\s*분|\\s*(반))?")
    private val CLOCK_TIME = Regex("(?<![\\d:])(\\d{1,2}):(\\d{2})(?![\\d:])")
    private val DURATION_HOURS = Regex("(\\d{1,2})\\s*시간")
    private val DURATION_MINUTES = Regex("(\\d{1,3})\\s*분\\s*(?:동안|간|정도)")
    private val HALF_HOUR = Regex("한\\s*시간")
    private val RANGE_WORDS = setOf("~", "-", "부터", "에서", "까지")

    private fun findTimes(text: String): Times? {
        val matches = (KOREAN_TIME.findAll(text).toList() + CLOCK_TIME.findAll(text).toList())
            .sortedBy { it.range.first }
        val startMatch = matches.firstOrNull() ?: return null
        val start = toLocalTime(startMatch) ?: return null
        val hasMarker = MERIDIEM.find(startMatch.value) != null

        var end: LocalTime? = null
        if (matches.size > 1) {
            val second = matches[1]
            val gap = text.substring(startMatch.range.last + 1, second.range.first).trim()
            if (gap.isEmpty() || gap in RANGE_WORDS || gap.contains("~") || gap.contains("부터") || gap.contains("까지")) {
                end = toLocalTime(second)
            }
        }

        val duration = if (end == null) durationMinutes(text) else null
        return Times(start = start, end = end, durationMinutes = duration, hasMarker = hasMarker, range = startMatch.range)
    }

    /** "1시간 30분", "30분 동안", "한 시간" 같은 길이 표현. */
    fun durationMinutes(text: String): Long? {
        var total = 0L
        DURATION_HOURS.find(text)?.let { match ->
            val hours = match.groupValues[1].toLongOrNull() ?: 0L
            if (hours in 1..24) total += hours * 60
        }
        if (total == 0L && HALF_HOUR.containsMatchIn(text)) total = 60
        DURATION_MINUTES.find(text)?.let { match ->
            val minutes = match.groupValues[1].toLongOrNull() ?: 0L
            if (minutes in 1..600) total += minutes
        }
        return total.takeIf { it in 1..1440 }
    }

    private fun toLocalTime(match: MatchResult): LocalTime? {
        val raw = match.value
        val marker = MERIDIEM.find(raw)?.value.orEmpty()
        val numbers = Regex("\\d{1,4}").findAll(raw).mapNotNull { it.value.toIntOrNull() }.toList()
        val hourText = numbers.firstOrNull() ?: return null
        val minute = when {
            numbers.size > 1 -> numbers[1]
            raw.contains("반") -> 30
            else -> 0
        }
        var hour = hourText
        if (minute !in 0..59) return null
        hour = when (marker) {
            "오전", "아침", "새벽" -> if (hour == 12) 0 else hour
            "오후", "점심", "저녁", "밤", "낮" -> if (hour in 1..11) hour + 12 else hour
            "정오" -> 12
            "자정" -> 0
            else -> hour
        }
        if (hour !in 0..23) return null
        return LocalTime.of(hour, minute)
    }

    private fun plusTwelve(time: LocalTime): LocalTime =
        if (time.hour < 12) time.plusHours(12) else time

    // -- 제목 -------------------------------------------------------------

    private val SEPARATORS = Regex("[,;·|]+")

    /**
     * 날짜·시간 표현을 걷어 낸 나머지에서 제목을 만듭니다.
     * 첫 줄을 쓰고, 남는 글자가 없으면 빈 문자열(메모 제목을 대신 씁니다).
     */
    fun titleFrom(text: String): String {
        var stripped = text
        listOf(FULL_DATE, MONTH_DAY, SLASH_DATE, WEEKDAY, RELATIVE, WEEKEND).forEach { regex ->
            stripped = regex.replace(stripped, " ")
        }
        stripped = KOREAN_TIME.replace(stripped, " ")
        stripped = CLOCK_TIME.replace(stripped, " ")
        stripped = Regex("\\s*[~]\\s*").replace(stripped, " ")
        stripped = stripped
            .lineSequence()
            .map { it.trim() }
            .firstOrNull { line -> line.any { ch -> ch.isLetterOrDigit() } }
            .orEmpty()
        stripped = SEPARATORS.replace(stripped, " ")
        stripped = Regex("\\s+").replace(stripped, " ").trim()
        stripped = stripped.trim(' ', ',', '.', '-', '·', ':', '~')
        stripped = Regex("(에|에서|부터|까지|에는|쯤)$").replace(stripped, "").trim()
        return if (stripped.length > MAX_TITLE) stripped.take(MAX_TITLE).trim() + "…" else stripped
    }

    /** 전각·특수 문자를 다루기 쉬운 모양으로 바꿉니다. */
    private fun normalize(text: String): String = text
        .replace("\r\n", "\n")
        .replace('～', '~')
        .replace('－', '-')
        .replace('–', '-')
        .replace('—', '-')
        .replace('\u00A0', ' ')
        .trim()
}
