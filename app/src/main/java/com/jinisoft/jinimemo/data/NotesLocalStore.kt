package com.jinisoft.jinimemo.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * 폰 안에만 있는 메모 저장소(SQLite).
 *
 * 구글 로그인을 하지 않아도 메모는 여기에 남습니다.
 * 로그인하면 [com.jinisoft.jinimemo.sync.DriveNotesSync] 가 이 DB 와 드라이브를 맞춰 줍니다.
 *
 * v1.1.0 에서 손글씨·검색 글자·사진·잠금 칸이 늘었습니다(DB 버전 1 → 2).
 * v1.1.3 에서 사진 여러 장·동영상 첨부(`media`) 칸이 늘었습니다(DB 버전 2 → 3).
 * v1.1.6 에서 본문 안에 넣은 첨부(`blocks`) 칸이 늘었습니다(DB 버전 3 → 4).
 * 예전 앱에서 쓰던 메모는 그대로 두고 칸만 더합니다.
 */
class NotesLocalStore(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLE (
                $ID TEXT PRIMARY KEY NOT NULL,
                $TITLE TEXT NOT NULL DEFAULT '',
                $CONTENT TEXT NOT NULL DEFAULT '',
                $INK TEXT NOT NULL DEFAULT '',
                $OCR_TEXT TEXT NOT NULL DEFAULT '',
                $IMAGE TEXT NOT NULL DEFAULT '',
                $IMAGE_TEXT TEXT NOT NULL DEFAULT '',
                $MEDIA TEXT NOT NULL DEFAULT '',
                $BLOCKS TEXT NOT NULL DEFAULT '',
                $LOCKED INTEGER NOT NULL DEFAULT 0,
                $PIN_HASH TEXT NOT NULL DEFAULT '',
                $UPDATED_AT INTEGER NOT NULL DEFAULT 0,
                $DELETED INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_notes_updated ON $TABLE ($UPDATED_AT DESC)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE $TABLE ADD COLUMN $INK TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE $TABLE ADD COLUMN $OCR_TEXT TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE $TABLE ADD COLUMN $IMAGE TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE $TABLE ADD COLUMN $IMAGE_TEXT TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE $TABLE ADD COLUMN $LOCKED INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE $TABLE ADD COLUMN $PIN_HASH TEXT NOT NULL DEFAULT ''")
        }
        if (oldVersion < 3) {
            db.execSQL("ALTER TABLE $TABLE ADD COLUMN $MEDIA TEXT NOT NULL DEFAULT ''")
        }
        if (oldVersion < 4) {
            db.execSQL("ALTER TABLE $TABLE ADD COLUMN $BLOCKS TEXT NOT NULL DEFAULT ''")
        }
    }

    /** 지운 표시가 없는 메모를 최신 순으로. */
    fun loadVisible(): List<Note> =
        readableDatabase.query(
            TABLE, COLUMNS,
            "$DELETED = 0", null, null, null,
            "$UPDATED_AT DESC"
        ).use { cursor -> cursor.readNotes() }

    /** 삭제 표시까지 포함한 모든 행. 동기화 비교에 씁니다. */
    fun loadAll(): List<Note> =
        readableDatabase.query(TABLE, COLUMNS, null, null, null, null, "$UPDATED_AT DESC")
            .use { cursor -> cursor.readNotes() }

    fun find(id: String): Note? =
        readableDatabase.query(
            TABLE, COLUMNS, "$ID = ?", arrayOf(id), null, null, null
        ).use { cursor -> if (cursor.moveToFirst()) cursor.toNote() else null }

    fun upsert(note: Note) {
        writableDatabase.insertWithOnConflict(TABLE, null, note.toValues(), SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun upsertAll(notes: List<Note>) {
        if (notes.isEmpty()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (note in notes) {
                db.insertWithOnConflict(TABLE, null, note.toValues(), SQLiteDatabase.CONFLICT_REPLACE)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun Note.toValues(): ContentValues = ContentValues().apply {
        put(ID, id)
        put(TITLE, title)
        put(CONTENT, content)
        put(INK, ink)
        put(OCR_TEXT, ocrText)
        put(IMAGE, image)
        put(IMAGE_TEXT, imageText)
        put(MEDIA, media)
        put(BLOCKS, blocks)
        put(LOCKED, if (locked) 1 else 0)
        put(PIN_HASH, pinHash)
        put(UPDATED_AT, updatedAt)
        put(DELETED, if (deleted) 1 else 0)
    }

    private fun Cursor.readNotes(): List<Note> = buildList {
        while (moveToNext()) add(toNote())
    }

    private fun Cursor.toNote(): Note = Note(
        id = getString(getColumnIndexOrThrow(ID)),
        title = getString(getColumnIndexOrThrow(TITLE)),
        content = getString(getColumnIndexOrThrow(CONTENT)),
        ink = getString(getColumnIndexOrThrow(INK)),
        ocrText = getString(getColumnIndexOrThrow(OCR_TEXT)),
        image = getString(getColumnIndexOrThrow(IMAGE)),
        imageText = getString(getColumnIndexOrThrow(IMAGE_TEXT)),
        media = getString(getColumnIndexOrThrow(MEDIA)),
        blocks = getString(getColumnIndexOrThrow(BLOCKS)),
        locked = getInt(getColumnIndexOrThrow(LOCKED)) != 0,
        pinHash = getString(getColumnIndexOrThrow(PIN_HASH)),
        updatedAt = getLong(getColumnIndexOrThrow(UPDATED_AT)),
        deleted = getInt(getColumnIndexOrThrow(DELETED)) != 0,
    )

    private companion object {
        const val DB_NAME = "jinimemo.db"
        const val DB_VERSION = 4
        const val TABLE = "notes"
        const val ID = "id"
        const val TITLE = "title"
        const val CONTENT = "content"
        const val INK = "ink"
        const val OCR_TEXT = "ocr_text"
        const val IMAGE = "image"
        const val IMAGE_TEXT = "image_text"
        const val MEDIA = "media"
        const val BLOCKS = "blocks"
        const val LOCKED = "locked"
        const val PIN_HASH = "pin_hash"
        const val UPDATED_AT = "updated_at"
        const val DELETED = "deleted"
        val COLUMNS = arrayOf(
            ID, TITLE, CONTENT, INK, OCR_TEXT, IMAGE, IMAGE_TEXT, MEDIA, BLOCKS,
            LOCKED, PIN_HASH, UPDATED_AT, DELETED,
        )
    }
}
