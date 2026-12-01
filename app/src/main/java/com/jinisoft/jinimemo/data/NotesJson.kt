package com.jinisoft.jinimemo.data

import org.json.JSONArray
import org.json.JSONObject

/** 드라이브에 저장하는 메모 묶음. */
data class NotesSnapshot(
    val savedAt: Long,
    val notes: List<Note>,
)

/**
 * 드라이브 `appDataFolder` 에 올리는 JSON 한 덩어리.
 *
 * 파일 하나에 메모 전체를 담아 두고, 메모마다 [Note.updatedAt] 으로 최신 것을 고릅니다.
 * 지운 메모도 `deleted: true` 로 남겨 두어 다른 폰에서도 삭제가 반영됩니다.
 *
 * 안드로이드 클래스 없이 org.json 만 쓰므로 단위 테스트로 확인합니다.
 */
object NotesJson {

    const val VERSION = 1
    const val FILE_NAME = "jinimemo_notes.json"

    fun encode(notes: List<Note>, savedAt: Long = System.currentTimeMillis()): String {
        val array = JSONArray()
        for (note in notes) {
            array.put(
                JSONObject().apply {
                    put("id", note.id)
                    put("title", note.title)
                    put("content", note.content)
                    put("updatedAt", note.updatedAt)
                    put("deleted", note.deleted)
                }
            )
        }
        return JSONObject().apply {
            put("version", VERSION)
            put("savedAt", savedAt)
            put("notes", array)
        }.toString()
    }

    /** 읽을 수 없는 내용이면 null. */
    fun decode(text: String): NotesSnapshot? = try {
        val root = JSONObject(text)
        val array = root.optJSONArray("notes") ?: JSONArray()
        val notes = buildList {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val id = item.optString("id")
                if (id.isBlank()) continue
                add(
                    Note(
                        id = id,
                        title = item.optString("title"),
                        content = item.optString("content"),
                        updatedAt = item.optLong("updatedAt"),
                        deleted = item.optBoolean("deleted"),
                    )
                )
            }
        }
        NotesSnapshot(savedAt = root.optLong("savedAt"), notes = notes)
    } catch (e: Exception) {
        null
    }
}
