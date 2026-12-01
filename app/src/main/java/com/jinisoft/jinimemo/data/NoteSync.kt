package com.jinisoft.jinimemo.data

/** 한 번의 동기화에서 어느 쪽을 고쳐야 하는지 정리한 결과. */
data class SyncPlan(
    /** 로컬이 더 최신이라 클라우드로 올려야 하는 메모 */
    val toRemote: List<Note>,
    /** 클라우드가 더 최신이라 폰으로 내려받아야 하는 메모 */
    val toLocal: List<Note>,
    /** 양쪽이 같은 메모 */
    val unchanged: List<Note>,
) {
    val isEmpty: Boolean
        get() = toRemote.isEmpty() && toLocal.isEmpty()
}

/**
 * 폰(로컬)과 클라우드(Firestore)의 메모를 비교해 동기화 방향을 정합니다.
 *
 * 규칙
 * 1. 한쪽에만 있는 메모는 없는 쪽으로 복사합니다(로그인 첫 동기화에서 기존 로컬 메모가 올라갑니다).
 * 2. 양쪽에 있으면 [Note.updatedAt] 이 더 최신인 쪽이 이깁니다.
 * 3. 시각이 같으면 클라우드를 그대로 두고 아무것도 하지 않습니다(양쪽이 계속 서로 밀어내는 일 방지).
 */
object NoteSync {

    fun plan(local: List<Note>, remote: Map<String, Note>): SyncPlan {
        val toRemote = mutableListOf<Note>()
        val toLocal = mutableListOf<Note>()
        val unchanged = mutableListOf<Note>()

        for (note in local) {
            val other = remote[note.id]
            when {
                other == null -> toRemote += note
                note.updatedAt > other.updatedAt -> toRemote += note
                note.updatedAt < other.updatedAt -> toLocal += other
                else -> unchanged += note
            }
        }
        val localIds = local.map { it.id }.toHashSet()
        for ((id, note) in remote) {
            if (id !in localIds) toLocal += note
        }
        return SyncPlan(toRemote, toLocal, unchanged)
    }
}
