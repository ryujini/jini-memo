package com.jinisoft.jinimemo.nearby

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

/** 전송 한 건 전용 암호와 지문 계산을 확인합니다. */
class SessionCipherTest {

    @Test
    fun `같은 전송 같은 위치는 다시 보내도 그대로 풀린다`() {
        val cipher = SessionCipher("transfer-a")
        val plain = "사진 한 장과 글".toByteArray(Charsets.UTF_8)
        val first = cipher.seal(4_096L, plain)
        val second = cipher.seal(4_096L, plain)
        assertNotNull(cipher.open(4_096L, first))
        assertEquals("사진 한 장과 글", String(cipher.open(4_096L, second)!!, Charsets.UTF_8))
    }

    @Test
    fun `다른 전송의 열쇠로는 풀리지 않는다`() {
        val sender = SessionCipher("transfer-a")
        val stranger = SessionCipher("transfer-b")
        val sealed = sender.seal(0L, "비밀 메모".toByteArray())
        assertNull(stranger.open(0L, sealed))
    }

    @Test
    fun `위치가 다르면 다른 암호문이 된다`() {
        val cipher = SessionCipher("transfer-a")
        val plain = ByteArray(32) { 1 }
        val first = cipher.seal(0L, plain)
        val second = cipher.seal(32L, plain)
        assertNotEquals(Sha256.hex(first), Sha256.hex(second))
    }

    @Test
    fun `SHA-256 은 바이트와 파일에서 같은 값이 나온다`() {
        val bytes = "지니메모 근거리 전송".toByteArray(Charsets.UTF_8)
        val file = File.createTempFile("jnmy", ".bin").apply {
            writeBytes(bytes)
            deleteOnExit()
        }
        val digest = Sha256.of(bytes)
        assertEquals(64, digest.length)
        assertEquals(digest, Sha256.ofFile(file))
        assertEquals(digest, Sha256.hex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes)))
    }

    @Test
    fun `빈 값·없는 파일의 지문은 빈 글자다`() {
        assertEquals("", Sha256.ofFile(File("/없는/파일.bin")))
        assertEquals("", Sha256.ofHead(File("/없는/파일.bin"), 10))
    }
}
