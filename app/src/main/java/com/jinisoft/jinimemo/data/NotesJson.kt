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
 * v1.1.0 에서 손글씨(`ink`), 검색용 글자(`ocrText`), 사진(`image`), 잠금(`locked`/`pinHash`)이
 * 늘었습니다. v1.1.3 에서는 사진 여러 장·동영상 첨부(`media`)가, v1.1.6 에서는 본문 안에
 * 넣은 음성·사진·동영상·첨부파일(`blocks`)이 늘었습니다.
 * 예전(v1·v2·v3) 파일을 읽어도 그대로 동작하고, 새 필드가 없으면 빈 값으로 채웁니다.
 * 예전 앱이 새 파일을 읽어도 모르는 필드는 무시하므로 메모 글자는 그대로 살아 있습니다.
 *
 * 안드로이드 클래스 없이 org.json 만 쓰므로 단위 테스트로 확인합니다.
 */
object NotesJson {

    const val VERSION = 4
    const val FILE_NAME = "jinimemo_notes.json"

    fun encode(notes: List<Note>, savedAt: Long = System.currentTimeMillis()): String {
        val array = JSONArray()
        for (note in notes) {
            array.put(
                JSONObject().apply {
                    put("id", note.id)
                    put("title", note.title)
                    put("content", note.content)
                    if (note.ink.isNotBlank()) put("ink", note.ink)
                    if (note.ocrText.isNotBlank()) put("ocrText", note.ocrText)
                    if (note.image.isNotBlank()) put("image", note.image)
                    if (note.imageText.isNotBlank()) put("imageText", note.imageText)
                    if (note.media.isNotBlank()) put("media", note.media)
                    if (note.blocks.isNotBlank()) put("blocks", note.blocks)
                    if (note.locked) put("locked", true)
                    if (note.pinHash.isNotBlank()) put("pinHash", note.pinHash)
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
                        ink = item.optString("ink"),
                        ocrText = item.optString("ocrText"),
                        image = item.optString("image"),
                        imageText = item.optString("imageText"),
                        media = item.optString("media"),
                        blocks = item.optString("blocks"),
                        locked = item.optBoolean("locked"),
                        pinHash = item.optString("pinHash"),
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
