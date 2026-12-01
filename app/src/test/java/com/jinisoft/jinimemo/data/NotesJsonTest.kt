package com.jinisoft.jinimemo.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NotesJsonTest {

    @Test
    fun `저장한 메모를 그대로 다시 읽는다`() {
        val notes = listOf(
            Note(id = "a", title = "장보기", content = "우유\n계란", updatedAt = 1000, deleted = false),
            Note(id = "b", title = "", content = "지운 메모", updatedAt = 2000, deleted = true),
        )

        val decoded = NotesJson.decode(NotesJson.encode(notes, savedAt = 1234))

        assertEquals(1234L, decoded?.savedAt)
        assertEquals(notes, decoded?.notes)
    }

    @Test
    fun `한글과 줄바꿈이 깨지지 않는다`() {
        val note = Note(id = "k", title = "메모 제목 ‘따옴표’", content = "첫 줄\n둘째 줄 \"인용\"", updatedAt = 5)

        val decoded = NotesJson.decode(NotesJson.encode(listOf(note)))

        assertEquals(note, decoded?.notes?.single())
    }

    @Test
    fun `메모가 없어도 읽을 수 있다`() {
        val decoded = NotesJson.decode(NotesJson.encode(emptyList(), savedAt = 1))

        assertEquals(0, decoded?.notes?.size)
        assertEquals(1L, decoded?.savedAt)
    }

    @Test
    fun `빈 파일이나 깨진 내용은 null 로 돌려준다`() {
        assertNull(NotesJson.decode(""))
        assertNull(NotesJson.decode("not json"))
        assertNull(NotesJson.decode("{]"))
    }

    @Test
    fun `id 가 없는 메모는 건너뛴다`() {
        val decoded = NotesJson.decode("""{"version":1,"savedAt":0,"notes":[{"title":"아이디 없음"},{"id":"ok","title":"정상"}]}""")

        assertEquals(listOf("ok"), decoded?.notes?.map { it.id })
    }

    @Test
    fun `손글씨·읽은 글자·사진·잠금도 함께 저장한다`() {
        val note = Note(
            id = "ink",
            title = "손글씨",
            ink = Ink.encode(listOf(InkStroke(listOf(InkPoint(1f, 2f), InkPoint(3f, 4f)), 0x11223344, 3f))),
            ocrText = "읽은 글자",
            image = "aW1hZ2U=",
            imageText = "사진 글자",
            locked = true,
            pinHash = "aa:bb",
            updatedAt = 7,
        )

        val decoded = NotesJson.decode(NotesJson.encode(listOf(note)))?.notes?.single()

        assertEquals(note, decoded)
    }

    @Test
    fun `예전 v1 파일을 읽으면 새 칸은 빈 값이다`() {
        val old = """{"version":1,"savedAt":3,"notes":[{"id":"a","title":"예전","content":"본문","updatedAt":1,"deleted":false}]}"""

        val note = NotesJson.decode(old)?.notes?.single()

        assertEquals("예전", note?.title)
        assertEquals("", note?.ink)
        assertEquals("", note?.ocrText)
        assertEquals("", note?.image)
        assertEquals(false, note?.locked)
        assertEquals("", note?.pinHash)
    }

    @Test
    fun `저장 형식에 버전이 들어간다`() {
        val text = NotesJson.encode(listOf(Note(id = "a", updatedAt = 1)))

        assertTrue(text.contains("\"version\":${NotesJson.VERSION}"))
        assertTrue(text.contains("\"notes\""))
    }

    @Test
    fun `사진 여러 장과 동영상 첨부도 함께 저장한다`() {
        val mediaJson = Media.encode(
            listOf(
                MediaItem(MediaType.PHOTO),
                MediaItem(MediaType.VIDEO, base64 = "thumb", file = "v_1.mp4", durationMs = 9000),
                MediaItem(MediaType.PHOTO, base64 = "second"),
            )
        )
        val note = Note(id = "m", title = "첨부", image = "first", media = mediaJson, updatedAt = 9)

        val decoded = NotesJson.decode(NotesJson.encode(listOf(note)))?.notes?.single()

        assertEquals(note, decoded)
        assertEquals("first", decoded?.image)
        assertEquals(3, Media.forNote(decoded!!.image, decoded.media).size)
    }

    @Test
    fun `v2 파일에는 media 칸이 없어도 잘 읽는다`() {
        val old = """{"version":2,"savedAt":1,"notes":[{"id":"a","title":"예전","image":"abc","updatedAt":2}]}"""

        val note = NotesJson.decode(old)?.notes?.single()

        assertEquals("abc", note?.image)
        assertEquals("", note?.media)
        assertEquals(1, Media.forNote(note!!.image, note.media).size)
    }

    @Test
    fun `저장 형식 버전이 3 이다`() {
        assertEquals(3, NotesJson.VERSION)
    }
}
