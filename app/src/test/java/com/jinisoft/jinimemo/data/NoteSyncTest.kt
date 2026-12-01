package com.jinisoft.jinimemo.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteSyncTest {

    private fun note(id: String, updatedAt: Long, title: String = "", deleted: Boolean = false) =
        Note(id = id, title = title, content = "", updatedAt = updatedAt, deleted = deleted)

    @Test
    fun `폰에만 있는 메모는 클라우드로 올린다`() {
        val plan = NoteSync.plan(listOf(note("a", 100)), emptyMap())

        assertEquals(listOf("a"), plan.toRemote.map { it.id })
        assertTrue(plan.toLocal.isEmpty())
    }

    @Test
    fun `클라우드에만 있는 메모는 폰으로 내린다`() {
        val plan = NoteSync.plan(emptyList(), mapOf("b" to note("b", 100)))

        assertEquals(listOf("b"), plan.toLocal.map { it.id })
        assertTrue(plan.toRemote.isEmpty())
    }

    @Test
    fun `양쪽에 있고 폰이 더 최신이면 클라우드로 올린다`() {
        val plan = NoteSync.plan(listOf(note("a", 200, "새 제목")), mapOf("a" to note("a", 100, "옛 제목")))

        assertEquals(listOf("새 제목"), plan.toRemote.map { it.title })
        assertTrue(plan.toLocal.isEmpty())
    }

    @Test
    fun `양쪽에 있고 클라우드가 더 최신이면 폰으로 내린다`() {
        val plan = NoteSync.plan(listOf(note("a", 100)), mapOf("a" to note("a", 200)))

        assertEquals(listOf("a"), plan.toLocal.map { it.id })
        assertTrue(plan.toRemote.isEmpty())
    }

    @Test
    fun `시각이 같으면 아무것도 하지 않는다`() {
        val plan = NoteSync.plan(listOf(note("a", 100)), mapOf("a" to note("a", 100)))

        assertTrue(plan.isEmpty)
        assertEquals(1, plan.unchanged.size)
    }

    @Test
    fun `폰에서 지운 메모의 삭제 표시도 클라우드로 올린다`() {
        val plan = NoteSync.plan(listOf(note("a", 300, deleted = true)), mapOf("a" to note("a", 100)))

        assertEquals(1, plan.toRemote.size)
        assertTrue(plan.toRemote.single().deleted)
    }

    @Test
    fun `여러 메모를 섞어도 방향을 각각 맞게 정한다`() {
        val local = listOf(
            note("only-local", 10),
            note("local-newer", 300),
            note("remote-newer", 100),
            note("same", 500),
        )
        val remote = mapOf(
            "local-newer" to note("local-newer", 200),
            "remote-newer" to note("remote-newer", 400),
            "same" to note("same", 500),
            "only-remote" to note("only-remote", 50),
        )

        val plan = NoteSync.plan(local, remote)

        assertEquals(setOf("only-local", "local-newer"), plan.toRemote.map { it.id }.toSet())
        assertEquals(setOf("remote-newer", "only-remote"), plan.toLocal.map { it.id }.toSet())
        assertEquals(listOf("same"), plan.unchanged.map { it.id })
    }
}
