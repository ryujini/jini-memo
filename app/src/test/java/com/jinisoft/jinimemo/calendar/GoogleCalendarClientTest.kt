package com.jinisoft.jinimemo.calendar

import com.jinisoft.jinimemo.ai.EventDraft
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * v1.1.9: 구글 캘린더 일정 등록이 화면(메인) 스레드에서 인터넷을 부르다
 * `NetworkOnMainThreadException` 으로 실패하던 문제를 막는 검사입니다.
 */
class GoogleCalendarClientTest {

    private val seoul: ZoneId = ZoneId.of("Asia/Seoul")

    private fun draft(
        title: String = "치과 예약",
        description: String = "스케일링",
    ) = EventDraft(
        title = title,
        start = LocalDateTime.of(2026, 12, 5, 15, 0),
        end = LocalDateTime.of(2026, 12, 5, 16, 0),
        description = description,
    )

    /** `2026-12-05T15:00:00+09:00` 처럼 시간대까지 붙여 보냅니다. */
    @Test
    fun `iso 는 시간대를 붙인 글자를 만든다`() {
        assertEquals(
            "2026-12-05T15:00:00+09:00",
            GoogleCalendarClient.iso(LocalDateTime.of(2026, 12, 5, 15, 0), seoul),
        )
    }

    /**
     * 일정 등록 요청은 부른 스레드(화면 = 메인 스레드)가 아니라 IO 스레드에서 보내야 합니다.
     * 여기서는 runBlocking 의 시험 스레드를 메인 스레드로 보고, 요청이 다른 스레드에서 도는지 봅니다.
     */
    @Test
    fun `일정 등록은 부른 스레드가 아닌 IO 스레드에서 요청한다`() {
        val caller = Thread.currentThread()
        var requestThread: String? = null
        val client = GoogleCalendarClient(
            tokenProvider = { "token-1" },
            transport = { _, _ ->
                requestThread = Thread.currentThread().name
                200 to """{"id":"evt-1"}"""
            },
        )

        val id = runBlocking { client.createEvent(draft(), seoul) }

        assertEquals("evt-1", id)
        assertTrue("요청을 보내지 않았습니다.", requestThread != null)
        assertNotEquals(
            "화면(메인) 스레드에서 인터넷 요청을 보냈습니다: $requestThread",
            caller.name,
            requestThread,
        )
    }

    /** 보내는 내용(제목·시작·끝·시간대·설명)이 구글 캘린더 형식인지. */
    @Test
    fun `일정 내용을 구글 캘린더 형식으로 보낸다`() {
        var payload: JSONObject? = null
        val client = GoogleCalendarClient(
            tokenProvider = { "token-1" },
            transport = { body, _ ->
                payload = JSONObject(body)
                200 to """{"id":"evt-1"}"""
            },
        )

        runBlocking { client.createEvent(draft(), seoul) }

        val json = payload
        if (json == null) {
            fail("요청 내용이 없습니다.")
            return
        }
        assertEquals("치과 예약", json.getString("summary"))
        assertEquals("스케일링", json.getString("description"))
        val start = json.getJSONObject("start")
        val end = json.getJSONObject("end")
        assertEquals("2026-12-05T15:00:00+09:00", start.getString("dateTime"))
        assertEquals("2026-12-05T16:00:00+09:00", end.getString("dateTime"))
        assertEquals("Asia/Seoul", start.getString("timeZone"))
        assertEquals("Asia/Seoul", end.getString("timeZone"))
    }

    /** 제목이 비어 있으면 기본 제목으로 넣습니다. */
    @Test
    fun `제목이 비면 기본 제목을 쓴다`() {
        var payload: JSONObject? = null
        val client = GoogleCalendarClient(
            tokenProvider = { "token-1" },
            transport = { body, _ ->
                payload = JSONObject(body)
                200 to "{}"
            },
        )

        runBlocking { client.createEvent(draft(title = "   ", description = ""), seoul) }

        val json = payload
        if (json == null) {
            fail("요청 내용이 없습니다.")
            return
        }
        assertEquals("지니메모 일정", json.getString("summary"))
        assertTrue("설명이 비면 보내지 않습니다.", !json.has("description"))
    }

    /** 토큰이 만료(401)되면 새 토큰을 받아 한 번 더 보냅니다. */
    @Test
    fun `401 이면 토큰을 새로 받아 다시 보낸다`() {
        val forces = mutableListOf<Boolean>()
        val tokens = ArrayDeque(listOf("old", "new"))
        val client = GoogleCalendarClient(
            tokenProvider = { force ->
                forces += force
                tokens.removeFirst()
            },
            transport = { _, token -> if (token == "old") 401 to "" else 200 to """{"id":"evt-2"}""" },
        )

        val id = runBlocking { client.createEvent(draft(), seoul) }

        assertEquals("evt-2", id)
        assertEquals(listOf(false, true), forces)
    }

    /** 403(Calendar API 꺼짐·동의 취소)이면 사용자가 알아볼 수 있는 안내를 돌려줍니다. */
    @Test
    fun `403 이면 안내 문구가 담긴 오류를 던진다`() {
        val client = GoogleCalendarClient(
            tokenProvider = { "token-1" },
            transport = { _, _ -> 403 to """{"error":"forbidden"}""" },
        )

        try {
            runBlocking { client.createEvent(draft(), seoul) }
            fail("오류가 나야 합니다.")
        } catch (e: CalendarApiException) {
            assertEquals(403, e.code)
            assertTrue("권한 안내가 없습니다: ${e.message}", e.message.orEmpty().contains("권한"))
        }
    }
}
