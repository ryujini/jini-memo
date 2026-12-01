package com.jinisoft.jinimemo.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PinTest {

    @Test
    fun `정한 암호로만 잠금을 풀 수 있다`() {
        val stored = Pin.create("1234")

        assertTrue(Pin.verify("1234", stored))
        assertFalse(Pin.verify("1235", stored))
        assertFalse(Pin.verify("", stored))
    }

    @Test
    fun `저장된 값에 암호 원문이 남지 않는다`() {
        val stored = Pin.create("9876")

        assertFalse(stored.contains("9876"))
        assertTrue(stored.contains(":"))
    }

    @Test
    fun `같은 암호라도 저장할 때마다 값이 다르다`() {
        assertNotEquals(Pin.create("1111"), Pin.create("1111"))
    }

    @Test
    fun `암호는 4~8자리 숫자만 받는다`() {
        assertTrue(Pin.isValid("1234"))
        assertTrue(Pin.isValid("12345678"))
        assertFalse(Pin.isValid("123"))
        assertFalse(Pin.isValid("123456789"))
        assertFalse(Pin.isValid("12a4"))
        assertFalse(Pin.isValid(""))
    }

    @Test
    fun `잘못된 저장 값은 풀리지 않는다`() {
        assertFalse(Pin.verify("1234", ""))
        assertFalse(Pin.verify("1234", "garbage"))
        assertFalse(Pin.verify("1234", "zz:zz"))
    }

    @Test
    fun `잠금 표시와 해시가 모두 있어야 잠긴 메모다`() {
        assertTrue(Pin.isLocked(true, "aa:bb"))
        assertFalse(Pin.isLocked(true, ""))
        assertFalse(Pin.isLocked(false, "aa:bb"))
    }

    @Test
    fun `메모는 잠금 값이 있을 때만 잠긴 것으로 본다`() {
        val hash = Pin.create("4321")
        assertEquals(true, Note(id = "a", locked = true, pinHash = hash).isLocked)
        assertEquals(false, Note(id = "b", locked = false, pinHash = hash).isLocked)
        assertEquals(false, Note(id = "c", locked = true).isLocked)
    }
}
