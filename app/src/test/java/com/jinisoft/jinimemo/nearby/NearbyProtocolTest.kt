package com.jinisoft.jinimemo.nearby

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 근거리 전송의 약속(프레임·인사·이어받기)이 그대로 지켜지는지 확인합니다. */
class NearbyProtocolTest {

    private val hello = NearbyHello(
        transferId = "8c2b7f2e-1d1a-4f9a-9a3d-2b6f9f1c1a10",
        totalBytes = 123_456L,
        sha256 = "a".repeat(64),
        envelopeBytes = 9_000,
        noteTitle = "장보기 목록",
        senderName = "SM-S911N",
        fileCount = 2,
        createdAt = 1_700_000_000_000L,
    )

    @Test
    fun `프레임을 만들면 첫머리와 종류와 길이가 그대로 읽힌다`() {
        val frame = NearbyProtocol.frame(NearbyFrame.DATA, byteArrayOf(1, 2, 3))
        assertTrue(NearbyProtocol.looksLikeOurs(frame))
        assertEquals(NearbyProtocol.HEADER_BYTES + 3, frame.size)
        val parsed = NearbyProtocol.parse(frame)
        assertNotNull(parsed)
        assertEquals(NearbyFrame.DATA, parsed!!.kind)
        assertEquals(listOf<Byte>(1, 2, 3), parsed.payload.toList())
    }

    @Test
    fun `남의 기기가 보낸 바이트는 받지 않는다`() {
        val foreign = byteArrayOf(0x41, 0x42, 0x43, 0x44, 0x45, 0x01, 0, 0, 0, 1, 9)
        assertFalse(NearbyProtocol.looksLikeOurs(foreign))
        assertNull(NearbyProtocol.parse(foreign))
    }

    @Test
    fun `길이가 맞지 않는 프레임은 버린다`() {
        val frame = NearbyProtocol.frame(NearbyFrame.ACK, ByteArray(4))
        assertNull(NearbyProtocol.parse(frame.copyOf(frame.size - 2)))
        assertNull(NearbyProtocol.parse(ByteArray(5)))
    }

    @Test
    fun `인사는 그대로 돌아오고 이상한 값은 받지 않는다`() {
        val frame = NearbyProtocol.parse(NearbyProtocol.hello(hello))
        assertNotNull(frame)
        val decoded = NearbyProtocol.decodeHello(frame!!)
        assertEquals(hello, decoded)

        val broken = NearbyProtocol.frame(NearbyFrame.HELLO, "{\"t\":\"\"}".toByteArray())
        assertNull(NearbyProtocol.decodeHello(NearbyProtocol.parse(broken)!!))
    }

    @Test
    fun `길게 홀수 바이트도 위치와 함께 풀린다`() {
        val cipher = SessionCipher(hello.transferId)
        val frame = NearbyProtocol.parse(
            NearbyProtocol.data(5_000L, "가나다라마".toByteArray(Charsets.UTF_8), cipher)
        )
        assertNotNull(frame)
        val (offset, sealed) = NearbyProtocol.decodeData(frame!!)!!
        assertEquals(5_000L, offset)
        val plain = cipher.open(offset, sealed)
        assertEquals("가나다라마", String(plain!!, Charsets.UTF_8))
    }

    @Test
    fun `ACK 와 DONE 은 상태와 위치를 잃지 않는다`() {
        val ackFrame = NearbyProtocol.parse(NearbyProtocol.ack(NearbyAck(AckStatus.MORE, 4_096L)))
        val ack = NearbyProtocol.decodeAck(ackFrame!!)!!
        assertEquals(AckStatus.MORE, ack.status)
        assertEquals(4_096L, ack.offset)

        val doneFrame = NearbyProtocol.parse(NearbyProtocol.done(NearbyDone(123_456L, "b".repeat(64))))
        val done = NearbyProtocol.decodeDone(doneFrame!!)!!
        assertEquals(123_456L, done.totalBytes)
        assertEquals("b".repeat(64), done.sha256)
    }

    @Test
    fun `Wi-Fi Direct 제안은 인사 뒤의 암호로만 풀린다`() {
        val cipher = SessionCipher(hello.transferId)
        val offer = WifiOffer(
            transferId = hello.transferId,
            ssid = "DIRECT-jn-ABCD",
            passphrase = "12345678",
            groupOwner = "12:34:56:78:9A:BC",
            port = 45_123,
            totalBytes = hello.totalBytes,
            sha256 = hello.sha256,
            envelopeBytes = hello.envelopeBytes,
            noteTitle = hello.noteTitle,
        )
        val frame = NearbyProtocol.parse(NearbyProtocol.wifiOffer(offer, cipher))!!
        assertEquals(offer, NearbyProtocol.decodeWifiOffer(frame, cipher))

        // 다른 전송의 열쇠로는 풀리지 않습니다.
        assertNull(NearbyProtocol.decodeWifiOffer(frame, SessionCipher("다른-전송")))
    }

    @Test
    fun `큰 정수도 바이트 순서를 지켜 오간다`() {
        val bytes = ByteArray(8)
        NearbyProtocol.putLong(bytes, 0, 3_000_000_000L)
        assertEquals(3_000_000_000L, NearbyProtocol.getLong(bytes, 0))
        val ints = ByteArray(4)
        NearbyProtocol.putInt(ints, 0, 250_000)
        assertEquals(250_000, NearbyProtocol.getInt(ints, 0))
    }

    @Test
    fun `암호문이 중간에 바뀌면 풀리지 않는다`() {
        val cipher = SessionCipher(hello.transferId)
        val sealed = cipher.seal(0L, "중요한 내용".toByteArray(Charsets.UTF_8))
        sealed[3] = (sealed[3].toInt() xor 0xFF).toByte()
        assertNull(cipher.open(0L, sealed))
    }
}
