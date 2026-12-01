package com.jinisoft.jinimemo.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VersionTest {

    @Test
    fun `새 버전인지 비교한다`() {
        assertTrue(Version.isNewer("v1.1.0", "1.0.0"))
        assertTrue(Version.isNewer("1.0.1", "1.0.0"))
        assertTrue(Version.isNewer("2.0", "1.9.9"))
        assertFalse(Version.isNewer("1.0.0", "1.0.0"))
        assertFalse(Version.isNewer("v1.0.0", "1.1.0"))
    }

    @Test
    fun `글자가 섞인 이름도 숫자만 비교한다`() {
        assertEquals(listOf(1, 1, 0), Version.parts("v1.1.0"))
        assertEquals(listOf(2, 0, 0), Version.parts("V2.0.0-beta"))
        assertEquals("1.1.0", Version.normalize("v1.1.0"))
    }

    @Test
    fun `숫자가 없으면 0 으로 본다`() {
        assertEquals(listOf(0, 0, 0), Version.parts(""))
        assertFalse(Version.isNewer("", "1.0.0"))
    }
}
