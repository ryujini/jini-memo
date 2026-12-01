package com.jinisoft.jinimemo.media

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.jinisoft.jinimemo.data.BlockItem
import com.jinisoft.jinimemo.data.BlockType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/** 본문 안 첨부의 폰 안 파일 다루기(음성 자리·첨부 복사·찾기·지우기). */
@RunWith(RobolectricTestRunner::class)
class BlockStoreTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Test
    fun `음성 메모 자리는 앱 안 media 폴더에 만든다`() {
        val file = BlockStore.newAudioFile(context)
        assertTrue(file.absolutePath.contains("media"))
        assertTrue(file.name.startsWith("a_"))
        assertTrue(file.name.endsWith(".m4a"))
    }

    @Test
    fun `고른 파일을 앱 폴더로 복사해 넣는다`() {
        val source = File(context.cacheDir, "회의자료.txt").apply { writeText("안녕하세요") }
        val result = BlockStore.importDocument(context, Uri.fromFile(source))
        val item = result.item
        assertNotNull(item)
        assertEquals(BlockType.FILE, item!!.type)
        assertTrue(item.name.isNotBlank())
        assertTrue(item.sizeBytes > 0L)
        val copied = BlockStore.fileOf(context, item)
        assertNotNull(copied)
        assertEquals("안녕하세요", copied!!.readText())
    }

    @Test
    fun `첨부 파일을 찾고 지운다`() {
        val dir = File(context.filesDir, "attachments").apply { mkdirs() }
        val file = File(dir, "d_test.pdf").apply { writeText("hello") }
        val item = BlockItem(
            id = "1",
            type = BlockType.FILE,
            file = file.name,
            name = "자료.pdf",
            mime = "application/pdf",
            sizeBytes = 5L,
        )
        assertEquals(file.absolutePath, BlockStore.fileOf(context, item)?.absolutePath)
        BlockStore.delete(context, item)
        assertFalse(file.exists())
    }

    @Test
    fun `사진은 폰 안 파일이 없어도 된다`() {
        val item = BlockItem(id = "p", type = BlockType.PHOTO, base64 = "AAAA")
        assertNull(BlockStore.fileOf(context, item))
        // 지워도 예외 없이 넘어갑니다(그림은 메모 JSON 안에 있습니다).
        BlockStore.delete(context, item)
    }

    @Test
    fun `파일 크기를 읽기 좋게 보여 준다`() {
        assertEquals("12KB", com.jinisoft.jinimemo.data.Blocks.sizeText(12 * 1024L))
    }
}
