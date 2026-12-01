package com.jinisoft.jinimemo.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaTest {

    private fun photo(base64: String) = MediaItem(MediaType.PHOTO, base64 = base64)
    private fun video(file: String, duration: Long = 7000) =
        MediaItem(MediaType.VIDEO, base64 = "thumb", file = file, durationMs = duration)

    @Test
    fun `사진과 동영상을 함께 저장하고 그대로 다시 읽는다`() {
        val items = listOf(photo("aaa"), video("v_1.mp4"), photo("bbb"))

        val decoded = Media.decode(Media.encode(items))

        assertEquals(items, decoded)
    }

    @Test
    fun `첨부가 없으면 빈 글자로 저장한다`() {
        assertEquals("", Media.encode(emptyList()))
        assertTrue(Media.decode("").isEmpty())
        assertTrue(Media.decode("깨진 내용").isEmpty())
    }

    @Test
    fun `예전 메모의 사진 한 장은 첨부 하나로 읽힌다`() {
        // v1.1.2 메모: image 칸에만 사진이 있고 media 칸이 없다.
        val items = Media.forNote(image = "legacybase64", media = "")

        assertEquals(1, items.size)
        assertTrue(items[0].isPhoto)
        assertEquals("legacybase64", items[0].base64)
    }

    @Test
    fun `첫 사진은 image 칸에, 나머지는 media 칸에 나눠 담는다`() {
        val items = listOf(photo("first"), video("v_1.mp4"), photo("second"))

        val (image, media) = Media.fieldsOf(items)

        assertEquals("first", image)
        val rest = Media.decode(media)
        assertEquals(3, rest.size)
        // 첫 사진 자리는 빈 표시로 남겨 순서가 유지된다.
        assertTrue(rest[0].isPlaceholderPhoto)
        assertEquals("v_1.mp4", rest[1].file)
        assertEquals("second", rest[2].base64)
        // 다시 합치면 원래 순서 그대로.
        assertEquals(items, Media.forNote(image, media))
    }

    @Test
    fun `동영상만 있으면 image 칸은 비고 media 에만 담긴다`() {
        val items = listOf(video("v_9.mp4", 61000))

        val (image, media) = Media.fieldsOf(items)

        assertEquals("", image)
        assertEquals(items, Media.forNote(image, media))
    }

    @Test
    fun `첫 사진을 지우면 그 다음 사진이 image 칸으로 올라온다`() {
        val items = listOf(photo("first"), photo("second"), video("v_1.mp4"))

        val (image, media) = Media.fieldsOf(items.drop(1))

        assertEquals("second", image)
        assertEquals(listOf(photo("second"), video("v_1.mp4")), Media.forNote(image, media))
    }

    @Test
    fun `파일 이름 없는 동영상과 알 수 없는 종류는 건너뛴다`() {
        val text = """{"v":1,"m":[{"t":"v","d":100},{"t":"x","b":"?"},{"t":"p","b":"ok"}]}"""

        val items = Media.decode(text)

        assertEquals(listOf(photo("ok")), items)
    }

    @Test
    fun `동영상 길이를 분초로 보여 준다`() {
        assertEquals("0:07", Media.durationLabel(7000))
        assertEquals("1:05", Media.durationLabel(65000))
        assertEquals("", Media.durationLabel(0))
    }

    @Test
    fun `사진이나 동영상이 붙은 메모인지 구분한다`() {
        assertFalse(Note(id = "a", updatedAt = 1).hasMedia)
        assertTrue(Note(id = "a", image = "abc", updatedAt = 1).hasMedia)
        assertTrue(Note(id = "a", media = Media.encode(listOf(video("v.mp4"))), updatedAt = 1).hasMedia)
        assertTrue(Note(id = "a", media = Media.encode(listOf(video("v.mp4"))), updatedAt = 1).hasVideo)
        assertFalse(Note(id = "a", image = "abc", updatedAt = 1).hasVideo)
    }
}
