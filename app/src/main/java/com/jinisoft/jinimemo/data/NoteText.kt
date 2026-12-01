package com.jinisoft.jinimemo.data

/**
 * 메모 목록에 보여 줄 제목·미리보기와, 목록 검색 규칙.
 * 안드로이드 클래스에 기대지 않는 순수 Kotlin 이라 단위 테스트로 확인합니다.
 */
object NoteText {

    const val UNTITLED = "제목 없는 메모"
    const val EMPTY_PREVIEW = "내용 없음"
    const val LOCKED_PREVIEW = "🔒 잠긴 메모"
    const val MAX_PREVIEW = 100

    /**
     * 목록에 보여 줄 제목. 제목이 비어 있으면 본문 첫 줄, 그것도 없으면 손글씨·사진에서
     * 뽑아낸 글자를 제목처럼 씁니다.
     */
    fun displayTitle(note: Note): String {
        val title = note.title.trim()
        if (title.isNotEmpty()) return title
        val body = note.content.trim()
        if (body.isNotEmpty()) {
            val first = body.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() } ?: return UNTITLED
            return clip(first, 60)
        }
        val recognized = (note.ocrText + "\n" + note.imageText).trim()
        if (recognized.isNotEmpty()) {
            val first = recognized.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() } ?: return UNTITLED
            return clip(first, 60)
        }
        return UNTITLED
    }

    /**
     * 목록에 보여 줄 본문 미리보기. 줄바꿈과 여러 칸 띄우기는 한 칸으로 줄입니다.
     * 잠긴 메모는 내용을 보여 주지 않습니다.
     */
    fun preview(note: Note): String {
        if (note.isLocked) return LOCKED_PREVIEW
        val body = note.content.trim().replace(WHITESPACE, " ")
        if (body.isEmpty()) {
            val recognized = (note.ocrText + " " + note.imageText).trim().replace(WHITESPACE, " ")
            if (recognized.isNotEmpty()) return clip(recognized, MAX_PREVIEW)
            if (note.hasInk) return "✍ 손글씨 메모"
            if (note.image.isNotBlank()) return "🖼 사진 메모"
            return EMPTY_PREVIEW
        }
        return clip(body, MAX_PREVIEW)
    }

    /**
     * 제목·본문·손글씨/사진에서 뽑은 글자에 검색어가 들어 있으면 true. 대소문자는 구분하지 않습니다.
     */
    fun matches(note: Note, query: String): Boolean {
        val q = query.trim()
        if (q.isEmpty()) return true
        return note.title.contains(q, ignoreCase = true) ||
            note.content.contains(q, ignoreCase = true) ||
            note.ocrText.contains(q, ignoreCase = true) ||
            note.imageText.contains(q, ignoreCase = true)
    }

    /**
     * 지운 메모를 빼고, 검색어로 거른 목록. 검색어가 비면 최신 순 전체를 돌려줍니다.
     */
    fun filter(notes: List<Note>, query: String): List<Note> =
        notes.filter { !it.deleted }
            .filter { matches(it, query) }
            .sortedByDescending { it.updatedAt }

    private fun clip(text: String, max: Int): String = if (text.length > max) text.take(max) + "…" else text

    private val WHITESPACE = Regex("\\s+")
}
