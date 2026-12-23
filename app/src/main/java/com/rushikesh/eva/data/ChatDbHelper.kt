package com.rushikesh.eva.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.rushikesh.eva.config.Persona
import java.util.UUID

data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val persona: String,
    val role: String, // "user" or "assistant"
    val text: String,
    val imageUrl: String? = null,
    val localImageB64: String? = null,
    val timestampMs: Long = System.currentTimeMillis(),
    val isError: Boolean = false,
    val source: String = "local" // "local" or "honcho"
)

class ChatDbHelper(context: Context) : SQLiteOpenHelper(context, "eva_chat.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE messages (
                id TEXT PRIMARY KEY,
                persona TEXT NOT NULL,
                role TEXT NOT NULL,
                text TEXT NOT NULL,
                image_url TEXT,
                local_image_b64 TEXT,
                timestamp_ms INTEGER NOT NULL,
                is_error INTEGER NOT NULL DEFAULT 0,
                source TEXT NOT NULL DEFAULT 'local'
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_persona_time ON messages(persona, timestamp_ms)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS messages")
        onCreate(db)
    }

    fun getMessages(persona: Persona, limit: Int = 200): List<ChatMessage> {
        val list = mutableListOf<ChatMessage>()
        readableDatabase.rawQuery(
            "SELECT id, persona, role, text, image_url, local_image_b64, timestamp_ms, is_error, source " +
                "FROM messages WHERE persona = ? ORDER BY timestamp_ms ASC LIMIT ?",
            arrayOf(persona.id, limit.toString())
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    ChatMessage(
                        id = c.getString(0),
                        persona = c.getString(1),
                        role = c.getString(2),
                        text = c.getString(3),
                        imageUrl = c.getString(4),
                        localImageB64 = c.getString(5),
                        timestampMs = c.getLong(6),
                        isError = c.getInt(7) == 1,
                        source = c.getString(8)
                    )
                )
            }
        }
        return list
    }

    fun insertMessage(msg: ChatMessage) {
        val cv = ContentValues().apply {
            put("id", msg.id)
            put("persona", msg.persona)
            put("role", msg.role)
            put("text", msg.text)
            put("image_url", msg.imageUrl)
            put("local_image_b64", msg.localImageB64)
            put("timestamp_ms", msg.timestampMs)
            put("is_error", if (msg.isError) 1 else 0)
            put("source", msg.source)
        }
        writableDatabase.insertWithOnConflict("messages", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun deleteMessage(id: String) {
        writableDatabase.delete("messages", "id = ?", arrayOf(id))
    }

    fun mergeHonchoMessages(persona: Persona, remote: List<ChatMessage>): Int {
        if (remote.isEmpty()) return 0
        val existing = getMessages(persona, 400)
        val existingKeys = existing.map { "${it.role}:${it.text.trim().take(100)}" }.toHashSet()
        var added = 0
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (m in remote) {
                val key = "${m.role}:${m.text.trim().take(100)}"
                if (m.text.isNotBlank() && key !in existingKeys) {
                    val cv = ContentValues().apply {
                        put("id", m.id)
                        put("persona", persona.id)
                        put("role", m.role)
                        put("text", m.text)
                        put("image_url", m.imageUrl)
                        put("local_image_b64", m.localImageB64)
                        put("timestamp_ms", m.timestampMs)
                        put("is_error", 0)
                        put("source", "honcho")
                    }
                    db.insertWithOnConflict("messages", null, cv, SQLiteDatabase.CONFLICT_IGNORE)
                    existingKeys.add(key)
                    added++
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return added
    }

    fun clearPersona(persona: Persona) {
        writableDatabase.delete("messages", "persona = ?", arrayOf(persona.id))
    }
}
