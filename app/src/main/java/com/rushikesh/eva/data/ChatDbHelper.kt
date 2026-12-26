package com.rushikesh.eva.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.rushikesh.eva.config.Persona
import java.util.UUID

data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val persona: String,
    val role: String,
    val text: String,
    val imageUrl: String? = null,
    val localImageB64: String? = null,
    val timestampMs: Long = System.currentTimeMillis(),
    val isError: Boolean = false,
    val source: String = "local",
    val sessionId: String = ""
)

data class ChatSession(
    val id: String,
    val persona: String,
    val title: String,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val isPinned: Boolean = false,
    val draftText: String = "",
    val messageCount: Int = 0,
    val lastPreview: String = ""
)

class ChatDbHelper(context: Context) : SQLiteOpenHelper(context, "eva_chat.db", null, 2) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS sessions (
                id TEXT PRIMARY KEY,
                persona TEXT NOT NULL,
                title TEXT NOT NULL,
                created_at_ms INTEGER NOT NULL,
                updated_at_ms INTEGER NOT NULL,
                is_pinned INTEGER NOT NULL DEFAULT 0,
                draft_text TEXT NOT NULL DEFAULT ''
            )
            """.trimIndent()
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS idx_sessions_persona ON sessions(persona, is_pinned DESC, updated_at_ms DESC)"
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS messages (
                id TEXT PRIMARY KEY,
                persona TEXT NOT NULL,
                role TEXT NOT NULL,
                text TEXT NOT NULL,
                image_url TEXT,
                local_image_b64 TEXT,
                timestamp_ms INTEGER NOT NULL,
                is_error INTEGER NOT NULL DEFAULT 0,
                source TEXT NOT NULL DEFAULT 'local',
                session_id TEXT NOT NULL DEFAULT 'legacy_eva'
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_persona_time ON messages(persona, timestamp_ms)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_session_time ON messages(session_id, timestamp_ms)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS sessions (
                    id TEXT PRIMARY KEY,
                    persona TEXT NOT NULL,
                    title TEXT NOT NULL,
                    created_at_ms INTEGER NOT NULL,
                    updated_at_ms INTEGER NOT NULL,
                    is_pinned INTEGER NOT NULL DEFAULT 0,
                    draft_text TEXT NOT NULL DEFAULT ''
                )
                """.trimIndent()
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS idx_sessions_persona ON sessions(persona, is_pinned DESC, updated_at_ms DESC)"
            )
            val hasSessionCol = db.rawQuery("PRAGMA table_info(messages)", null).use { c ->
                var found = false
                while (c.moveToNext()) {
                    if (c.getString(1) == "session_id") { found = true; break }
                }
                found
            }
            if (!hasSessionCol) {
                db.execSQL("ALTER TABLE messages ADD COLUMN session_id TEXT NOT NULL DEFAULT 'legacy_eva'")
            }
            db.execSQL(
                "UPDATE messages SET session_id = CASE WHEN persona = 'guru' THEN 'legacy_guru' ELSE 'legacy_eva' END"
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_session_time ON messages(session_id, timestamp_ms)")

            db.rawQuery(
                "SELECT persona, MIN(timestamp_ms), MAX(timestamp_ms) FROM messages GROUP BY persona",
                null
            ).use { c ->
                while (c.moveToNext()) {
                    val p = c.getString(0) ?: "eva"
                    val sid = if (p == "guru") "legacy_guru" else "legacy_eva"
                    val title = if (p == "guru") "Guru History" else "Eva History"
                    val cv = ContentValues().apply {
                        put("id", sid)
                        put("persona", p)
                        put("title", title)
                        put("created_at_ms", c.getLong(1))
                        put("updated_at_ms", c.getLong(2))
                        put("is_pinned", 0)
                        put("draft_text", "")
                    }
                    db.insertWithOnConflict("sessions", null, cv, SQLiteDatabase.CONFLICT_IGNORE)
                }
            }
        }
    }

    fun defaultSessionId(persona: Persona): String =
        if (persona == Persona.GURU) "legacy_guru" else "legacy_eva"

    private fun ensureSession(db: SQLiteDatabase, sessionId: String, persona: Persona, title: String = "New Chat", ts: Long = System.currentTimeMillis()) {
        val cv = ContentValues().apply {
            put("id", sessionId)
            put("persona", persona.id)
            put("title", title)
            put("created_at_ms", ts)
            put("updated_at_ms", ts)
            put("is_pinned", 0)
            put("draft_text", "")
        }
        db.insertWithOnConflict("sessions", null, cv, SQLiteDatabase.CONFLICT_IGNORE)
    }

    fun createSession(persona: Persona, title: String = "New Chat"): ChatSession {
        val now = System.currentTimeMillis()
        val id = "${persona.id}_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        val cv = ContentValues().apply {
            put("id", id)
            put("persona", persona.id)
            put("title", title.ifBlank { "New Chat" })
            put("created_at_ms", now)
            put("updated_at_ms", now)
            put("is_pinned", 0)
            put("draft_text", "")
        }
        writableDatabase.insert("sessions", null, cv)
        return ChatSession(id = id, persona = persona.id, title = title.ifBlank { "New Chat" }, createdAtMs = now, updatedAtMs = now)
    }

    fun getOrCreateLatestSession(persona: Persona): ChatSession {
        return getSessions(persona).firstOrNull() ?: createSession(persona, "New Chat")
    }

    fun getSessions(persona: Persona, query: String = ""): List<ChatSession> {
        val q = query.trim()
        val args = mutableListOf(persona.id)
        val filterSql = if (q.isNotEmpty()) {
            val like = "%$q%"
            args.add(like)
            args.add(like)
            "AND (s.title LIKE ? OR EXISTS (SELECT 1 FROM messages m WHERE m.session_id = s.id AND m.text LIKE ?))"
        } else ""

        val sql = """
            SELECT s.id, s.persona, s.title, s.created_at_ms, s.updated_at_ms, s.is_pinned, s.draft_text,
                   (SELECT COUNT(*) FROM messages m WHERE m.session_id = s.id AND m.is_error = 0) AS msg_cnt,
                   COALESCE((SELECT m.text FROM messages m WHERE m.session_id = s.id AND m.is_error = 0 ORDER BY m.timestamp_ms DESC LIMIT 1), '') AS preview
            FROM sessions s
            WHERE s.persona = ? $filterSql
            ORDER BY s.is_pinned DESC, s.updated_at_ms DESC
        """.trimIndent()

        val out = mutableListOf<ChatSession>()
        readableDatabase.rawQuery(sql, args.toTypedArray()).use { c ->
            while (c.moveToNext()) {
                out.add(
                    ChatSession(
                        id = c.getString(0),
                        persona = c.getString(1),
                        title = c.getString(2),
                        createdAtMs = c.getLong(3),
                        updatedAtMs = c.getLong(4),
                        isPinned = c.getInt(5) != 0,
                        draftText = c.getString(6).orEmpty(),
                        messageCount = c.getInt(7),
                        lastPreview = c.getString(8).orEmpty().replace("\n", " ").take(80)
                    )
                )
            }
        }
        return out
    }

    fun renameSession(sessionId: String, title: String) {
        val clean = title.trim().take(60)
        if (clean.isEmpty()) return
        val cv = ContentValues().apply { put("title", clean) }
        writableDatabase.update("sessions", cv, "id = ?", arrayOf(sessionId))
    }

    fun togglePinSession(sessionId: String, pinned: Boolean) {
        val cv = ContentValues().apply { put("is_pinned", if (pinned) 1 else 0) }
        writableDatabase.update("sessions", cv, "id = ?", arrayOf(sessionId))
    }

    fun saveSessionDraft(sessionId: String, draft: String) {
        val cv = ContentValues().apply { put("draft_text", draft) }
        writableDatabase.update("sessions", cv, "id = ?", arrayOf(sessionId))
    }

    fun deleteSession(sessionId: String) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("messages", "session_id = ?", arrayOf(sessionId))
            db.delete("sessions", "id = ?", arrayOf(sessionId))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun getMessagesForSession(sessionId: String, limit: Int = 300): List<ChatMessage> {
        val sql = """
            SELECT id, persona, role, text, image_url, local_image_b64, timestamp_ms, is_error, source, session_id
            FROM messages WHERE session_id = ? ORDER BY timestamp_ms DESC LIMIT ?
        """.trimIndent()
        val list = mutableListOf<ChatMessage>()
        readableDatabase.rawQuery(sql, arrayOf(sessionId, limit.toString())).use { c ->
            while (c.moveToNext()) list.add(readMessage(c))
        }
        return list.reversed()
    }

    fun getMessages(persona: Persona, limit: Int = 200): List<ChatMessage> {
        val sql = """
            SELECT id, persona, role, text, image_url, local_image_b64, timestamp_ms, is_error, source, session_id
            FROM messages WHERE persona = ? ORDER BY timestamp_ms DESC LIMIT ?
        """.trimIndent()
        val list = mutableListOf<ChatMessage>()
        readableDatabase.rawQuery(sql, arrayOf(persona.id, limit.toString())).use { c ->
            while (c.moveToNext()) list.add(readMessage(c))
        }
        return list.reversed()
    }

    fun insertMessage(msg: ChatMessage) {
        val db = writableDatabase
        val persona = Persona.fromId(msg.persona)
        val sid = msg.sessionId.ifBlank { defaultSessionId(persona) }
        ensureSession(db, sid, persona, ts = msg.timestampMs)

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
            put("session_id", sid)
        }
        db.insertWithOnConflict("messages", null, cv, SQLiteDatabase.CONFLICT_REPLACE)

        if (!msg.isError) {
            db.execSQL(
                "UPDATE sessions SET updated_at_ms = MAX(updated_at_ms, ?) WHERE id = ?",
                arrayOf(msg.timestampMs, sid)
            )
            if (msg.role == "user" && msg.text.isNotBlank()) {
                val autoTitle = msg.text.replace(Regex("\\s+"), " ").trim().take(38)
                db.execSQL(
                    "UPDATE sessions SET title = ? WHERE id = ? AND title = 'New Chat'",
                    arrayOf(autoTitle, sid)
                )
            }
        }
    }

    fun deleteMessage(id: String) {
        writableDatabase.delete("messages", "id = ?", arrayOf(id))
    }

    fun deleteMessagesFrom(sessionId: String, fromMessageId: String): Boolean {
        val db = writableDatabase
        var ts = -1L
        var rowId = -1L
        db.rawQuery(
            "SELECT timestamp_ms, rowid FROM messages WHERE id = ? AND session_id = ?",
            arrayOf(fromMessageId, sessionId)
        ).use { c ->
            if (c.moveToFirst()) {
                ts = c.getLong(0)
                rowId = c.getLong(1)
            }
        }
        if (ts < 0L) return false
        db.delete(
            "messages",
            "session_id = ? AND (timestamp_ms > ? OR (timestamp_ms = ? AND rowid >= ?))",
            arrayOf(sessionId, ts.toString(), ts.toString(), rowId.toString())
        )
        return true
    }

    fun getGeneratedImages(persona: Persona, limit: Int = 100): List<ChatMessage> {
        val sql = """
            SELECT id, persona, role, text, image_url, local_image_b64, timestamp_ms, is_error, source, session_id
            FROM messages
            WHERE persona = ? AND image_url IS NOT NULL AND image_url != ''
            ORDER BY timestamp_ms DESC LIMIT ?
        """.trimIndent()
        val out = mutableListOf<ChatMessage>()
        readableDatabase.rawQuery(sql, arrayOf(persona.id, limit.toString())).use { c ->
            while (c.moveToNext()) out.add(readMessage(c))
        }
        return out
    }

    fun mergeHonchoMessages(persona: Persona, remote: List<ChatMessage>, sessionId: String? = null): Int {
        if (remote.isEmpty()) return 0
        val db = writableDatabase
        val sid = sessionId?.ifBlank { null } ?: defaultSessionId(persona)
        ensureSession(db, sid, persona, title = if (persona.toString().equals("guru", ignoreCase = true)) "Guru History" else "Eva History", ts = remote.first().timestampMs)
        var added = 0
        db.beginTransaction()
        try {
            remote.forEach { msg ->
                val cv = ContentValues().apply {
                    put("id", msg.id)
                    put("persona", persona.id)
                    put("role", msg.role)
                    put("text", msg.text)
                    put("image_url", msg.imageUrl)
                    put("local_image_b64", msg.localImageB64)
                    put("timestamp_ms", msg.timestampMs)
                    put("is_error", if (msg.isError) 1 else 0)
                    put("source", "honcho")
                    put("session_id", sid)
                }
                if (db.insertWithOnConflict("messages", null, cv, SQLiteDatabase.CONFLICT_IGNORE) != -1L) {
                    added++
                }
            }
            if (added > 0) {
                db.execSQL(
                    "UPDATE sessions SET updated_at_ms = MAX(updated_at_ms, ?) WHERE id = ?",
                    arrayOf(remote.maxOf { it.timestampMs }, sid)
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return added
    }

    fun clearSession(sessionId: String) {
        writableDatabase.delete("messages", "session_id = ?", arrayOf(sessionId))
    }

    fun clearPersona(persona: Persona) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("messages", "persona = ?", arrayOf(persona.id))
            db.delete("sessions", "persona = ?", arrayOf(persona.id))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun readMessage(c: Cursor): ChatMessage = ChatMessage(
        id = c.getString(0),
        persona = c.getString(1),
        role = c.getString(2),
        text = c.getString(3),
        imageUrl = if (c.isNull(4)) null else c.getString(4),
        localImageB64 = if (c.isNull(5)) null else c.getString(5),
        timestampMs = c.getLong(6),
        isError = c.getInt(7) != 0,
        source = c.getString(8),
        sessionId = if (c.isNull(9)) "" else c.getString(9)
    )
}
