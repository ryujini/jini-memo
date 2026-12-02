package com.jinisoft.jinimemo.ai

import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/**
 * AI 모델(온디바이스 Qwen / Gemini)이 돌려준 '일정 JSON'을 읽고, 앱의 [EventDraft] 로 바꿉니다.
 *
 * 모델에게는 아래 모양으로만 답하라고 시킵니다.
 * ```
 * {"title":"치과 예약","start":"2026-12-03T15:00","end":"2026-12-03T16:00","description":"..."}
 * ```
 * 모델이 대답을 ```json 울타리로 감싸거나 앞뒤에 말을 붙여도, 첫 `{` 부터 짝이 맞는 `}` 까지만 잘라 읽습니다.
 *
 * 안드로이드 클래스 없이 org.json 만 쓰므로 단위 테스트로 확인합니다.
 */
object EventJson {

    /** 모델이 준 값. 못 읽은 칸은 null 입니다. */
    data class Answer(
        val title: String? = null,
        val start: LocalDateTime? = null,
        val end: LocalDateTime? = null,
        val description: String? = null,
    )

    /** 모델에 넣을 본문 길이 상한(글자 수). */
    const val MAX_INPUT_CHARS = 2500

    private val NOW_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd(E) HH:mm")

    /** Gemini 에 넣을 지시문. */
    fun geminiPrompt(text: String, now: ZonedDateTime): String = buildString {
        append("다음은 내 메모야. 이 메모에서 일정 하나를 뽑아 줘.\n")
        append("지금 시각은 ").append(now.format(NOW_FORMAT)).append(" (").append(now.zone.id).append(") 이야.\n")
        append("날짜·시간이 메모에 없으면 지금 시각 다음으로 자연스러운 때를 골라.\n")
        append("아래 JSON 하나만 보내. 설명이나 코드 울타리는 쓰지 마.\n")
        append("{\"title\":\"일정 제목\",\"start\":\"YYYY-MM-DDTHH:mm\",\"end\":\"YYYY-MM-DDTHH:mm\",\"description\":\"메모 내용\"}\n\n")
        append(text.trim().take(MAX_INPUT_CHARS))
    }

    /** Qwen2.5 채팅 템플릿으로 감싼 일정 추출 요청문. */
    fun qwenPrompt(text: String, now: ZonedDateTime): String = buildString {
        append("<|im_start|>system\n")
        append("한국어 메모에서 일정을 뽑는 도우미입니다. 반드시 JSON 하나만 답하고 다른 말은 하지 마세요. ")
        append("형식: {\"title\":\"\",\"start\":\"YYYY-MM-DDTHH:mm\",\"end\":\"YYYY-MM-DDTHH:mm\",\"description\":\"\"}")
        append("<|im_end|>\n")
        append("<|im_start|>user\n")
        append("지금 시각: ").append(now.format(NOW_FORMAT)).append(" (").append(now.zone.id).append(")\n")
        append("메모:\n").append(text.trim().take(MAX_INPUT_CHARS))
        append("\n<|im_end|>\n")
        append("<|im_start|>assistant\n")
    }

    /** 모델 출력에서 JSON 부분만 남깁니다(첫 번째로 짝이 맞는 중괄호 덩어리). */
    fun clean(raw: String): String = candidates(raw).firstOrNull().orEmpty()

    /** 글 안의 모든 `{...}` 덩어리. 앞에 다른 중괄호 글이 섞여 있어도 진짜 JSON 을 찾습니다. */
    private fun candidates(raw: String): List<String> {
        val text = raw.replace("\r\n", "\n")
        val found = mutableListOf<String>()
        var index = text.indexOf('{')
        while (index >= 0) {
            val block = balanced(text, index)
            if (block != null) found += block
            index = text.indexOf('{', index + 1)
        }
        return found
    }

    private fun balanced(text: String, start: Int): String? {
        var depth = 0
        var inString = false
        var escaped = false
        for (index in start until text.length) {
            val ch = text[index]
            if (inString) {
                when {
                    escaped -> escaped = false
                    ch == '\\' -> escaped = true
                    ch == '"' -> inString = false
                }
                continue
            }
            when (ch) {
                '"' -> inString = true
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return text.substring(start, index + 1)
                }
            }
        }
        return null
    }

    /** 모델 출력을 [Answer] 로. JSON 을 못 읽으면 null. */
    fun parse(raw: String): Answer? {
        val root = candidates(raw).firstNotNullOfOrNull { block ->
            runCatching { JSONObject(block) }.getOrNull()
        } ?: return null
        return Answer(
            title = root.optString("title").takeIf { it.isNotBlank() },
            start = dateTime(root.optString("start")),
            end = dateTime(root.optString("end")),
            description = root.optString("description").takeIf { it.isNotBlank() },
        )
    }

    /**
     * 모델 답과 기본 파서 결과를 합쳐 [EventDraft] 를 만듭니다.
     * 모델이 못 채운 칸은 기본 파서 값으로 채우고, 제목·설명도 비면 메모에서 가져옵니다.
     */
    fun toDraft(raw: String, text: String, now: ZonedDateTime): Pair<EventDraft, Boolean> {
        val base = EventParser.parse(text, now)
        val answer = parse(raw) ?: return base to false
        val start = answer.start ?: base.start
        val end = when {
            answer.end != null && answer.end.isAfter(start) -> answer.end
            answer.end == null -> start.plusMinutes(EventParser.DEFAULT_MINUTES)
            else -> start.plusMinutes(EventParser.DEFAULT_MINUTES)
        }
        val title = answer.title?.trim().orEmpty().ifBlank { base.title }
        val draft = EventDraft(
            title = title,
            start = start,
            end = end,
            description = answer.description?.trim().orEmpty().ifBlank { base.description },
            dateFound = answer.start != null || base.dateFound,
            timeFound = answer.start != null || base.timeFound,
        )
        return draft to true
    }

    /** "2026-12-05T15:00:00+09:00", "2026-12-05 15:00", "2026-12-05" 같은 글자를 읽습니다. */
    fun dateTime(raw: String): LocalDateTime? {
        val text = raw.trim().replace(' ', 'T')
        if (text.isBlank()) return null
        runCatching { LocalDateTime.parse(text) }.getOrNull()?.let { return it }
        runCatching { OffsetDateTime.parse(text).toLocalDateTime() }.getOrNull()?.let { return it }
        runCatching { LocalDate.parse(text).atStartOfDay() }.getOrNull()?.let { return it }
        // "2026-12-05T15" 처럼 분이 빠진 경우
        runCatching {
            LocalDateTime.parse(text, DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH"))
        }.getOrNull()?.let { return it }
        return null
    }
}
