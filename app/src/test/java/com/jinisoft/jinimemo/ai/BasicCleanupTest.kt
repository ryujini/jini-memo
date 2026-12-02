package com.jinisoft.jinimemo.ai

import org.junit.Assert.assertEquals
import org.junit.Test

class BasicCleanupTest {

    @Test
    fun `여러 칸 띄우기와 문장부호 앞 공백을 정리한다`() {
        assertEquals("오늘 회의는 세시입니다.", BasicCleanup.clean("오늘   회의는  세시입니다 ."))
    }

    @Test
    fun `같은 줄이 연달아 나오면 하나만 남긴다`() {
        assertEquals("장보기\n우유", BasicCleanup.clean("장보기\n장보기\n우유"))
    }

    @Test
    fun `빈 줄이 여러 개면 한 줄로 줄인다`() {
        assertEquals("첫 문단\n\n둘째 문단", BasicCleanup.clean("첫 문단\n\n\n\n둘째 문단"))
    }

    @Test
    fun `날짜와 숫자와 이름은 그대로 둔다`() {
        assertEquals(
            "2026년 12월 5일 오후 3시, 김보민 님과 약속. 금액은 12,000원.",
            BasicCleanup.clean("2026년 12월 5일 오후 3시 ,  김보민 님과 약속 .  금액은 12,000원 ."),
        )
    }

    @Test
    fun `빈 글은 빈 글`() {
        assertEquals("", BasicCleanup.clean("   \n\n  "))
    }
}
