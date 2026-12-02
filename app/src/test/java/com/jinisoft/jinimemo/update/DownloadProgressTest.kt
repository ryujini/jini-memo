package com.jinisoft.jinimemo.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 새 버전 APK 를 받는 동안 보여 줄 진행률 글 (v1.1.8). */
class DownloadProgressTest {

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
    fun `큰 파일은 GB 로 보여 준다`() {
        assertEquals("1.2GB", DownloadProgress.size(1_200_000_000L))
        assertEquals("500KB", DownloadProgress.size(500_000L))
        assertEquals("12B", DownloadProgress.size(12L))
    }
}
