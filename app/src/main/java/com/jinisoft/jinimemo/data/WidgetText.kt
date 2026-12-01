package com.jinisoft.jinimemo.data

/** 안드로이드 홈 화면 위젯에 보여 줄 글. */
data class WidgetContent(
    /** 누르면 열 메모. 보여 줄 메모가 없으면 null. */
    val noteId: String? = null,
    val title: String = "",
    val body: String = "",
    /** 지금 보여 줄 메모가 있는지(없으면 안내 글). */
    val hasNote: Boolean = false,
    /** 잠긴 메모라 내용을 가렸는지. */
    val locked: Boolean = false,
)

/**
 * 홈 화면 위젯에 띄울 메모를 고르고 글을 만듭니다.
 *
 * - 사용자가 위젯에 고정한 메모가 있으면 그것을, 없으면 가장 최근에 고친 메모를 보여 줍니다.
 * - 잠긴 메모는 제목·본문을 모두 숨기고 `🔒 잠긴 메모` 만 보여 줍니다.
 * - 지운 메모는 고르지 않습니다.
 *
 * 안드로이드 클래스에 기대지 않는 순수 Kotlin 이라 단위 테스트로 확인합니다.
 */
object WidgetText {

    const val EMPTY_TITLE = "지니메모"
    const val EMPTY_BODY = "메모가 없습니다. ‘+ 새 메모’로 시작해 보세요."
    const val LOCKED_TEXT = "🔒 잠긴 메모"
    const val MAX_BODY = 140

    /** 위젯에 보여 줄 메모 하나. 없으면 null. */
    fun choose(notes: List<Note>, pinnedId: String?): Note? {
        val visible = notes.filter { !it.deleted }
        val pinned = pinnedId?.takeIf { it.isNotBlank() }
            ?.let { id -> visible.firstOrNull { it.id == id } }
        return pinned ?: visible.maxByOrNull { it.updatedAt }
    }

    fun content(notes: List<Note>, pinnedId: String?): WidgetContent {
        val note = choose(notes, pinnedId)
            ?: return WidgetContent(noteId = null, title = EMPTY_TITLE, body = EMPTY_BODY, hasNote = false)
        if (note.isLocked) {
            return WidgetContent(noteId = note.id, title = LOCKED_TEXT, body = "", hasNote = true, locked = true)
        }
        val preview = NoteText.preview(note)
        val body = if (preview == NoteText.EMPTY_PREVIEW) "" else clip(preview, MAX_BODY)
        return WidgetContent(
            noteId = note.id,
            title = NoteText.displayTitle(note),
            body = body,
            hasNote = true,
            locked = false,
        )
    }

    private fun clip(text: String, max: Int): String =
        if (text.length > max) text.take(max).trimEnd() + "…" else text
}
