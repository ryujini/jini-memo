package com.jinisoft.jinimemo.data

/**
 * 메모 한 건.
 *
 * 로컬 SQLite 와 Firestore 에 같은 모양으로 저장됩니다.
 * - [updatedAt] 은 마지막으로 고친 시각(밀리초). 두 곳을 합칠 때 최신 쪽이 이깁니다.
 * - [deleted] 는 삭제 표시(무덤돌). 폰과 클라우드에서 같이 지우려면 행을 지우는 대신
 *   이 값을 true 로 두고 updatedAt 을 올립니다.
 */
data class Note(
    val id: String,
    val title: String = "",
    val content: String = "",
    val updatedAt: Long = 0L,
    val deleted: Boolean = false,
) {
    /** 실제로 저장할 내용이 있는지 (빈 새 메모인지) 확인할 때 씁니다. */
    val isEmpty: Boolean
        get() = title.isBlank() && content.isBlank()
}
