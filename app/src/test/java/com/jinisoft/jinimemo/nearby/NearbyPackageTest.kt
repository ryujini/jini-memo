package com.jinisoft.jinimemo.nearby

import com.jinisoft.jinimemo.data.Note
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File

/** 메모 한 장을 바이트로 묶고(직렬화) 다시 푸는 과정을 확인합니다. */
class NearbyPackageTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val note = Note(
        id = "note-1",
        title = "회의 메모",
        content = "내일 10시 회의\n준비물: 노트북",
        ink = "{\"v\":1,\"s\":[]}",
        ocrText = "회의",
        image = "BASE64PHOTO",
        imageText = "화이트보드",
        media = "{\"v\":1,\"m\":[{\"t\":\"v\",\"f\":\"v_1a2b.mp4\",\"d\":7000}]}",
        blocks = "{\"v\":1,\"b\":[{\"i\":\"b1\",\"t\":\"a\",\"p\":3,\"f\":\"a_9c8d.m4a\",\"d\":12000}]}",
        updatedAt = 1_700_000_000_000L,
        locked = true,
        pinHash = "secret-hash",
    )

    private fun videoBytes(): ByteArray = ByteArray(5_000) { (it % 251).toByte() }

    @Test
    fun `메모의 모든 칸이 JSON 에 담긴다`() {
        val video = folder.newFile("v_1a2b.mp4").apply { writeBytes(videoBytes()) }
        val packed = NearbyPackage.pack(note, listOf(NearbyPackage.Part("v_1a2b.mp4", "video/mp4", NearbyPackage.FileSource(video))))

        val envelope = NearbyPackage.parseEnvelope(packed.envelope)
        assertNotNull(envelope)
        assertEquals("회의 메모", envelope!!.note.title)
        assertEquals(note.content, envelope.note.content)
        assertEquals(note.ink, envelope.note.ink)
        assertEquals(note.ocrText, envelope.note.ocrText)
        assertEquals(note.image, envelope.note.image)
        assertEquals(note.imageText, envelope.note.imageText)
        assertEquals(note.media, envelope.note.media)
        assertEquals(note.blocks, envelope.note.blocks)
        assertEquals(note.updatedAt, envelope.note.updatedAt)
        assertEquals(1, envelope.files.size)
        assertEquals("v_1a2b.mp4", envelope.files[0].name)
        assertEquals(5_000L, envelope.files[0].size)
        assertEquals(Sha256.of(videoBytes()), envelope.files[0].sha256)
    }

    @Test
    fun `전체 지문은 메모 JSON 과 파일을 이어 붙인 것과 같다`() {
        val video = folder.newFile("v_1a2b.mp4").apply { writeBytes(videoBytes()) }
        val audio = folder.newFile("a_9c8d.m4a").apply { writeBytes(ByteArray(1_200) { 7 }) }
        val packed = NearbyPackage.pack(
            note,
            listOf(
                NearbyPackage.Part("v_1a2b.mp4", "video/mp4", NearbyPackage.FileSource(video)),
                NearbyPackage.Part("a_9c8d.m4a", "audio/mp4", NearbyPackage.FileSource(audio)),
            ),
        )

        val whole = ByteArrayOutputStream().apply {
            write(packed.envelope)
            write(videoBytes())
            write(ByteArray(1_200) { 7 })
        }.toByteArray()

        assertEquals(whole.size.toLong(), packed.totalBytes)
        assertEquals(Sha256.of(whole), packed.sha256())
    }

    @Test
    fun `어느 위치에서 잘라도 원래 바이트와 같다`() {
        val video = folder.newFile("v_1a2b.mp4").apply { writeBytes(videoBytes()) }
        val packed = NearbyPackage.pack(note, listOf(NearbyPackage.Part("v_1a2b.mp4", "video/mp4", NearbyPackage.FileSource(video))))
        val whole = ByteArrayOutputStream().apply {
            write(packed.envelope)
            write(videoBytes())
        }.toByteArray()

        var offset = 0L
        val step = 350
        while (offset < packed.totalBytes) {
            val slice = packed.slice(offset, step)
            assertArrayEquals(
                whole.copyOfRange(offset.toInt(), minOf(whole.size, offset.toInt() + step)),
                slice,
            )
            offset += step
        }
        // 범위를 벗어난 요청은 빈 바이트.
        assertTrue(packed.slice(packed.totalBytes, 10).isEmpty())
        assertTrue(packed.slice(-1L, 10).isEmpty())
    }

    @Test
    fun `받은 메모는 새 번호로 열리고 잠금은 풀린 채 저장된다`() {
        val packed = NearbyPackage.pack(note, emptyList())
        val envelope = NearbyPackage.parseEnvelope(packed.envelope)!!
        val received = NearbyPackage.receivedNote(envelope, newId = "new-id", now = 1_800_000_000_000L)
        assertEquals("new-id", received.id)
        assertEquals(note.title, received.title)
        assertEquals(1_800_000_000_000L, received.updatedAt)
        assertTrue(!received.locked)
        assertEquals("", received.pinHash)
        assertNotEquals(note.id, received.id)
    }

    @Test
    fun `메모 JSON 이 아니면 받지 않는다`() {
        assertNull(NearbyPackage.parseEnvelope("그냥 글자".toByteArray()))
        assertNull(NearbyPackage.parseEnvelope("{\"v\":2,\"k\":\"other\"}".toByteArray()))
    }

    @Test
    fun `보내는 쪽 토막을 받는 쪽 규칙으로 이어 붙이면 원래 내용이 된다`() {
        val video = folder.newFile("v_1a2b.mp4").apply { writeBytes(videoBytes()) }
        val packed = NearbyPackage.pack(note, listOf(NearbyPackage.Part("v_1a2b.mp4", "video/mp4", NearbyPackage.FileSource(video))))
        val transferId = "transfer-1"
        val cipher = SessionCipher(transferId)

        val received = ByteArrayOutputStream()
        var good = 0L
        var offset = 0L
        val chunk = 300
        while (offset < packed.totalBytes) {
            val bytes = packed.slice(offset, chunk)
            val frame = NearbyProtocol.parse(NearbyProtocol.data(offset, bytes, cipher))!!
            val (frameOffset, sealed) = NearbyProtocol.decodeData(frame)!!
            val plain = cipher.open(frameOffset, sealed)!!
            val plan = Receive.plan(good, packed.totalBytes, frameOffset, plain.size)
            assertEquals(Receive.ACCEPT, plan.code)
            received.write(plain, plan.skip, plan.length)
            good = plan.nextOffset
            offset += bytes.size
        }
        val result = received.toByteArray()
        assertEquals(packed.totalBytes, result.size.toLong())
        assertEquals(packed.sha256(), Sha256.of(result))

        val envelope = NearbyPackage.parseEnvelope(result.copyOfRange(0, packed.envelope.size))
        assertNotNull(envelope)
        assertEquals(note.title, envelope!!.note.title)
    }

    @Test
    fun `이어받기로 중간부터 다시 보내도 같은 파일이 된다`() {
        val video = folder.newFile("v_1a2b.mp4").apply { writeBytes(videoBytes()) }
        val packed = NearbyPackage.pack(note, listOf(NearbyPackage.Part("v_1a2b.mp4", "video/mp4", NearbyPackage.FileSource(video))))
        val cipher = SessionCipher("transfer-2")

        // 1) 앞의 1,000바이트를 받은 상태에서 끊겼습니다.
        val firstHalf = packed.slice(0, 1_000)
        val received = ByteArrayOutputStream().apply { write(firstHalf) }
        var good = 1_000L

        // 2) 다시 인사하고 900바이트부터 이어 받습니다.
        var offset = 900L
        while (offset < packed.totalBytes) {
            val bytes = packed.slice(offset, 512)
            val frame = NearbyProtocol.parse(NearbyProtocol.data(offset, bytes, cipher))!!
            val (frameOffset, sealed) = NearbyProtocol.decodeData(frame)!!
            val plain = cipher.open(frameOffset, sealed)!!
            val plan = Receive.plan(good, packed.totalBytes, frameOffset, plain.size)
            if (plan.code == Receive.ACCEPT) {
                received.write(plain, plan.skip, plan.length)
                good = plan.nextOffset
            }
            offset += bytes.size
        }
        val result = received.toByteArray()
        assertEquals(packed.totalBytes, result.size.toLong())
        assertEquals(packed.sha256(), Sha256.of(result))
    }

    @Test
    fun `파일에서 필요한 부분만 읽는다`() {
        val file = folder.newFile("a_9c8d.m4a").apply { writeBytes(ByteArray(1_000) { (it % 100).toByte() }) }
        val source = NearbyPackage.FileSource(file)
        assertEquals(1_000L, source.size)
        assertArrayEquals(ByteArray(100) { (it % 100).toByte() }, source.read(0, 100))
        assertArrayEquals(ByteArray(100) { ((it + 900) % 100).toByte() }, source.read(900, 100))
        assertTrue(source.read(1_000, 10).isEmpty())
        assertTrue(source.read(500, 10_000).size == 500)
    }

    @Test
    fun `없는 파일을 가리키면 크기가 0 이라 보내지 않는다`() {
        val missing = File(folder.root, "없는파일.mp4")
        val source = NearbyPackage.FileSource(missing)
        assertEquals(0L, source.size)
        assertTrue(source.read(0, 10).isEmpty())
    }
}
