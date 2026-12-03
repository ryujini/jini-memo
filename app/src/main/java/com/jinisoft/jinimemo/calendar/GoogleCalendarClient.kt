package com.jinisoft.jinimemo.calendar

import com.jinisoft.jinimemo.ai.EventDraft
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

/** 구글 캘린더 API 가 돌려준 오류. 403이면 대개 Calendar API 사용 설정이 꺼져 있거나 권한이 모자란 경우입니다. */
class CalendarApiException(val code: Int, val body: String, message: String) : Exception(message)

/**
 * 구글 캘린더 REST v3 로 사용자의 기본(`primary`) 캘린더에 일정을 만듭니다.
 *
 * 필요한 권한 범위는 `https://www.googleapis.com/auth/calendar.events` 입니다.
 * Google Cloud 프로젝트에서 Calendar API(`calendar-json.googleapis.com`)가 켜져 있어야 하고,
 * 꺼져 있으면 403 과 함께 안내 문구를 돌려줍니다(폰 캘린더로 대신 등록 가능).
 */
class GoogleCalendarClient(
    private val tokenProvider: suspend (forceRefresh: Boolean) -> String,
    /**
     * 인터넷 요청을 보낼 스레드. 기본은 [Dispatchers.IO] 입니다.
     * v1.1.9: 화면(메인) 스레드에서 부르더라도 OkHttp 의 동기 요청이 메인 스레드에서 돌아
     * `NetworkOnMainThreadException` 이 나지 않도록, 요청 전체를 이 디스패처에서 실행합니다.
     */
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
    /** 테스트에서 진짜 인터넷 대신 가짜 응답을 쓰기 위한 자리. 비어 있으면 실제 요청을 보냅니다. */
    private val transport: (suspend (payload: String, token: String) -> Pair<Int, String>)? = null,
) {
    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private val endpoint = DEFAULT_ENDPOINT

    /** 일정을 만들고 만들어진 일정의 id 를 돌려줍니다. */
    suspend fun createEvent(draft: EventDraft, zone: ZoneId): String {
        val payload = JSONObject().apply {
            put("summary", draft.title.ifBlank { "지니메모 일정" })
            if (draft.description.isNotBlank()) put("description", draft.description)
            put(
                "start",
                JSONObject()
                    .put("dateTime", iso(draft.start, zone))
                    .put("timeZone", zone.id),
            )
            put(
                "end",
                JSONObject()
                    .put("dateTime", iso(draft.end, zone))
                    .put("timeZone", zone.id),
            )
        }.toString()

        // 토큰 받기와 요청 보내기를 모두 IO 스레드에서 합니다(메인 스레드에서는 네트워크 금지).
        return withContext(dispatcher) {
            var token = tokenProvider(false)
            var response = send(payload, token)
            if (response.first == 401) {
                token = tokenProvider(true)
                response = send(payload, token)
            }
            val (code, body) = response
            if (code !in 200..299) throw CalendarApiException(code, body, friendlyMessage(code))
            runCatching { JSONObject(body).optString("id") }.getOrDefault("")
        }
    }

    private suspend fun send(payload: String, token: String): Pair<Int, String> =
        transport?.invoke(payload, token) ?: call(payload, token)

    /** 이미 [dispatcher] 위에서 불리는 동기 요청. */
    private fun call(payload: String, token: String): Pair<Int, String> {
        val request = Request.Builder()
            .url(endpoint)
            .header("Authorization", "Bearer $token")
            .header("Content-Type", "application/json; charset=utf-8")
            .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        http.newCall(request).execute().use { response ->
            return response.code to response.body?.string().orEmpty()
        }
    }

    private fun friendlyMessage(code: Int): String = when (code) {
        401 -> "구글 로그인이 만료됐습니다. 설정에서 구글 계정을 다시 연결해 주세요."
        403 -> "구글 캘린더에 쓸 권한이 없습니다. Google Cloud에서 Calendar API 사용 설정이 꺼져 있거나 " +
            "계정 동의가 취소된 경우입니다. 폰 캘린더로 등록할 수 있습니다."
        404 -> "구글 기본 캘린더를 찾지 못했습니다. 폰 캘린더로 등록해 주세요."
        429 -> "구글 캘린더 요청이 너무 많습니다. 잠시 뒤 다시 시도해 주세요."
        else -> "구글 캘린더에 등록하지 못했습니다($code)."
    }

    companion object {
        private const val DEFAULT_ENDPOINT =
            "https://www.googleapis.com/calendar/v3/calendars/primary/events"
        private val ISO = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss")

        /** `2026-12-05T15:00:00+09:00` 처럼 시간대까지 붙인 글자. */
        fun iso(time: LocalDateTime, zone: ZoneId): String {
            val offset = zone.rules.getOffset(time)
            return time.format(ISO) + offset.id
        }
    }
}
