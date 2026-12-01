package com.jinisoft.jinimemo.ui

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 진행 표시(busyLabel)가 어떤 경우에도 지워지는지 (v1.1.4, 요구사항 1).
 *
 * 손글씨 모델을 기다리는 일이 성공·실패·예외·시간 초과 어느 쪽으로 끝나도
 * "읽는 중…" 이 화면에 남지 않아야 합니다.
 */
class BusyStateTest {

    @Test
    fun `진행 표시를 켜고 끝나면 지운다`() = runBlocking {
        val state = MutableStateFlow(NotesUiState())

        val result = state.withBusy("손글씨를 글자로 읽는 중…") {
            assertTrue("일하는 동안에는 안내가 보입니다", state.value.busyLabel != null)
            delay(5)
            "안녕"
        }

        assertEquals("안녕", result)
        assertNull(state.value.busyLabel)
    }

    @Test
    fun `예외가 나도 진행 표시는 지운다`() = runBlocking {
        val state = MutableStateFlow(NotesUiState())

        val error = runCatching {
            state.withBusy("손글씨를 글자로 읽는 중…") { throw IllegalStateException("모델 없음") }
        }.exceptionOrNull()

        assertTrue(error is IllegalStateException)
        assertNull("예외 뒤에 '읽는 중…' 이 남으면 안 됩니다", state.value.busyLabel)
    }

    @Test
    fun `일하는 중에 바뀐 안내도 끝나면 지운다`() = runBlocking {
        val state = MutableStateFlow(NotesUiState())

        state.withBusy("손글씨를 글자로 읽는 중…") {
            // 모델을 내려받는 동안의 안내로 바뀌는 경우
            state.update { it.copy(busyLabel = "손글씨 인식 모델을 처음 한 번 내려받는 중입니다…") }
            delay(5)
        }

        assertNull(state.value.busyLabel)
    }

    @Test
    fun `안내 이름이 없으면 진행 표시를 건드리지 않는다`() = runBlocking {
        val state = MutableStateFlow(NotesUiState(busyLabel = "다른 작업 중…"))

        state.withBusy(null) { delay(5) }

        assertNull("끝나면 지웁니다", state.value.busyLabel)
    }
}
