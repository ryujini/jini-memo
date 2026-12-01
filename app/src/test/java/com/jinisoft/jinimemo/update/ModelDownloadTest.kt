package com.jinisoft.jinimemo.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelDownloadTest {

    @Test
    fun `진행률과 받은 양을 한 줄로 보여 준다`() {
        val text = DownloadProgress.of("내려받는 중", done = 1_000_000, total = 4_000_000)

        assertEquals("내려받는 중 25% (1MB / 4MB)", text.label)
        assertEquals(0.25f, text.percent!!, 0.001f)
    }

    @Test
    fun `전체 크기를 모르면 받은 양만 보여 준다`() {
        val text = DownloadProgress.of("내려받는 중", done = 5_000_000, total = -1)

        assertEquals("내려받는 중 5MB", text.label)
        assertNull(text.percent)
    }

    @Test
    fun `진행률은 0 과 100 사이로 맞춘다`() {
        val over = DownloadProgress.of("내려받는 중", done = 6_000_000, total = 4_000_000)
        assertEquals(1f, over.percent!!, 0.001f)
        assertEquals("내려받는 중 100% (6MB / 4MB)", over.label)
    }

    @Test
    fun `서비스가 진행률과 끝난 안내를 차례로 알려 준다`() {
        ModelDownloadBus.start("준비 중…")
        assertTrue(ModelDownloadBus.isRunning())
        assertEquals("준비 중…", ModelDownloadBus.state.value.label)

        ModelDownloadBus.progress(ProgressText("내려받는 중 50% (2MB / 4MB)", 0.5f))
        assertEquals("내려받는 중 50% (2MB / 4MB)", ModelDownloadBus.state.value.label)
        assertEquals(0.5f, ModelDownloadBus.state.value.percent!!, 0.001f)

        ModelDownloadBus.finish("모델을 준비했습니다.", success = true)
        val done = ModelDownloadBus.state.value
        assertFalse(done.running)
        assertTrue(done.success)
        assertEquals("모델을 준비했습니다.", done.message)

        ModelDownloadBus.consumeMessage()
        assertNull(ModelDownloadBus.state.value.message)
    }

    @Test
    fun `실패하면 실패 안내를 남긴다`() {
        ModelDownloadBus.start("준비 중…")
        ModelDownloadBus.finish("내려받지 못했습니다.", success = false)

        val state = ModelDownloadBus.state.value
        assertFalse(state.running)
        assertFalse(state.success)
        assertEquals("내려받지 못했습니다.", state.message)
        ModelDownloadBus.consumeMessage()
    }
}
