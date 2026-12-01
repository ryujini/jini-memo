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
 * 로그인하면 [com.jinisoft.jinimemo.sync.NotesSyncEngine] 이 이 DB 와 Firestore 를 맞춰 줍니다.
 */
class NotesLocalStore(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLE (
                $ID TEXT PRIMARY KEY NOT NULL,
                $TITLE TEXT NOT NULL DEFAULT '',
                $CONTENT TEXT NOT NULL DEFAULT '',
                $UPDATED_AT INTEGER NOT NULL DEFAULT 0,
                $DELETED INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_notes_updated ON $TABLE ($UPDATED_AT DESC)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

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
        updatedAt = getLong(getColumnIndexOrThrow(UPDATED_AT)),
        deleted = getInt(getColumnIndexOrThrow(DELETED)) != 0,
    )

    private companion object {
        const val DB_NAME = "jinimemo.db"
        const val DB_VERSION = 1
        const val TABLE = "notes"
        const val ID = "id"
        const val TITLE = "title"
        const val CONTENT = "content"
        const val UPDATED_AT = "updated_at"
        const val DELETED = "deleted"
        val COLUMNS = arrayOf(ID, TITLE, CONTENT, UPDATED_AT, DELETED)
    }
}
