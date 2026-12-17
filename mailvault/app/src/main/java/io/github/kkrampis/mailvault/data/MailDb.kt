package io.github.kkrampis.mailvault.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import android.database.sqlite.SQLiteOpenHelper

/** One imported mbox file. */
data class Source(
    val id: Long,
    /** A content:// URI picked by the user, or a file:// path inside the app (extracted from a zip). */
    val uri: String,
    val name: String,
    val size: Long,
    val messages: Int,
    val complete: Boolean,
    val importedAt: Long,
)

/** A message as shown in a list. */
data class MessageRow(
    val id: Long,
    val sourceId: Long,
    val date: Long,
    val fromName: String,
    val fromEmail: String,
    val to: String,
    val subject: String,
    val snippet: String,
    val labels: List<String>,
    val threadId: String?,
    val hasAttachments: Boolean,
    val unread: Boolean,
    val starred: Boolean,
)

/** Where to read a message's raw bytes again. */
data class MessageLocation(val sourceId: Long, val uri: String, val offset: Long, val length: Long)

data class LabelCount(val name: String, val count: Int)

enum class Sort { Newest, Oldest }

data class Query(
    val text: String = "",
    val label: String? = null,
    val threadId: String? = null,
    val attachmentsOnly: Boolean = false,
    val sort: Sort = Sort.Newest,
)

/**
 * The index of every imported message: headers, a text snippet and a full-text index of the body.
 * The emails themselves stay in the mbox files and are read back by offset when opened.
 */
class MailDb private constructor(context: Context) : SQLiteOpenHelper(context, "mail.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE sources (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                uri TEXT NOT NULL, name TEXT NOT NULL, size INTEGER NOT NULL,
                messages INTEGER NOT NULL DEFAULT 0, complete INTEGER NOT NULL DEFAULT 0,
                imported_at INTEGER NOT NULL)""",
        )
        db.execSQL(
            """CREATE TABLE messages (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                source_id INTEGER NOT NULL, pos INTEGER NOT NULL, length INTEGER NOT NULL,
                date INTEGER NOT NULL, from_name TEXT NOT NULL, from_email TEXT NOT NULL,
                to_text TEXT NOT NULL, subject TEXT NOT NULL, snippet TEXT NOT NULL,
                labels TEXT NOT NULL, thread_id TEXT, message_id TEXT,
                has_attachments INTEGER NOT NULL)""",
        )
        db.execSQL("CREATE INDEX messages_date ON messages(date)")
        db.execSQL("CREATE INDEX messages_source ON messages(source_id)")
        db.execSQL("CREATE INDEX messages_thread ON messages(thread_id)")
        db.execSQL("CREATE TABLE message_labels (message_id INTEGER NOT NULL, label TEXT NOT NULL)")
        db.execSQL("CREATE INDEX message_labels_label ON message_labels(label, message_id)")
        db.execSQL("CREATE INDEX message_labels_message ON message_labels(message_id)")
        try {
            db.execSQL("CREATE VIRTUAL TABLE fts USING fts4(subject, people, body, tokenize=unicode61)")
        } catch (e: SQLiteException) {
            db.execSQL("CREATE VIRTUAL TABLE fts USING fts4(subject, people, body)")
        }
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    // ---- Sources ----

    fun sources(): List<Source> = readableDatabase.rawQuery("SELECT * FROM sources ORDER BY id", null).use { c ->
        buildList {
            while (c.moveToNext()) add(
                Source(
                    id = c.long("id"), uri = c.str("uri"), name = c.str("name"), size = c.long("size"),
                    messages = c.int("messages"), complete = c.int("complete") == 1, importedAt = c.long("imported_at"),
                ),
            )
        }
    }

    fun addSource(uri: String, name: String, size: Long): Long = writableDatabase.insertOrThrow(
        "sources", null,
        ContentValues().apply {
            put("uri", uri); put("name", name); put("size", size); put("imported_at", System.currentTimeMillis())
        },
    )

    fun finishSource(id: Long, messages: Int, complete: Boolean) {
        writableDatabase.update(
            "sources",
            ContentValues().apply { put("messages", messages); put("complete", if (complete) 1 else 0) },
            "id = ?", arrayOf(id.toString()),
        )
    }

    /** Removes a source and every message indexed from it. */
    fun deleteSource(id: Long) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val sid = arrayOf(id.toString())
            db.execSQL("DELETE FROM fts WHERE docid IN (SELECT id FROM messages WHERE source_id = ?)", sid)
            db.execSQL("DELETE FROM message_labels WHERE message_id IN (SELECT id FROM messages WHERE source_id = ?)", sid)
            db.delete("messages", "source_id = ?", sid)
            db.delete("sources", "id = ?", sid)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    // ---- Writing messages (in batches, inside a transaction the caller opens) ----

    class NewMessage(
        val offset: Long, val length: Long, val date: Long,
        val fromName: String, val fromEmail: String, val to: String, val people: String,
        val subject: String, val snippet: String, val body: String,
        val labels: List<String>, val threadId: String?, val messageId: String?, val hasAttachments: Boolean,
    )

    fun insertBatch(sourceId: Long, batch: List<NewMessage>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val msg = db.compileStatement(
                """INSERT INTO messages (source_id, pos, length, date, from_name, from_email, to_text, subject,
                   snippet, labels, thread_id, message_id, has_attachments) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)""",
            )
            val label = db.compileStatement("INSERT INTO message_labels (message_id, label) VALUES (?, ?)")
            val fts = db.compileStatement("INSERT INTO fts (docid, subject, people, body) VALUES (?, ?, ?, ?)")
            for (m in batch) {
                msg.clearBindings()
                msg.bindLong(1, sourceId); msg.bindLong(2, m.offset); msg.bindLong(3, m.length); msg.bindLong(4, m.date)
                msg.bindString(5, m.fromName); msg.bindString(6, m.fromEmail); msg.bindString(7, m.to)
                msg.bindString(8, m.subject); msg.bindString(9, m.snippet); msg.bindString(10, m.labels.joinToString("\u001F"))
                if (m.threadId != null) msg.bindString(11, m.threadId) else msg.bindNull(11)
                if (m.messageId != null) msg.bindString(12, m.messageId) else msg.bindNull(12)
                msg.bindLong(13, if (m.hasAttachments) 1 else 0)
                val id = msg.executeInsert()
                for (l in m.labels) {
                    label.clearBindings(); label.bindLong(1, id); label.bindString(2, l); label.executeInsert()
                }
                fts.clearBindings()
                fts.bindLong(1, id); fts.bindString(2, m.subject)
                fts.bindString(3, m.people)
                fts.bindString(4, m.body)
                fts.executeInsert()
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    // ---- Reading ----

    fun labels(): List<LabelCount> =
        readableDatabase.rawQuery("SELECT label, COUNT(*) FROM message_labels GROUP BY label ORDER BY COUNT(*) DESC", null).use { c ->
            buildList { while (c.moveToNext()) add(LabelCount(c.getString(0), c.getInt(1))) }
        }

    fun totalMessages(): Int = readableDatabase.rawQuery("SELECT COUNT(*) FROM messages", null).use { c ->
        if (c.moveToFirst()) c.getInt(0) else 0
    }

    fun count(q: Query): Int {
        val (where, args) = where(q)
        return readableDatabase.rawQuery("SELECT COUNT(*) FROM messages m $where", args).use { c ->
            if (c.moveToFirst()) c.getInt(0) else 0
        }
    }

    fun messages(q: Query, limit: Int, offset: Int): List<MessageRow> {
        val (where, args) = where(q)
        val order = if (q.sort == Sort.Newest) "DESC" else "ASC"
        return readableDatabase.rawQuery(
            "SELECT m.* FROM messages m $where ORDER BY m.date $order, m.id $order LIMIT $limit OFFSET $offset", args,
        ).use { c -> buildList { while (c.moveToNext()) add(row(c)) } }
    }

    fun message(id: Long): MessageRow? =
        readableDatabase.rawQuery("SELECT * FROM messages WHERE id = ?", arrayOf(id.toString())).use { c ->
            if (c.moveToFirst()) row(c) else null
        }

    fun location(id: Long): MessageLocation? = readableDatabase.rawQuery(
        "SELECT m.source_id, s.uri, m.pos, m.length FROM messages m JOIN sources s ON s.id = m.source_id WHERE m.id = ?",
        arrayOf(id.toString()),
    ).use { c -> if (c.moveToFirst()) MessageLocation(c.getLong(0), c.getString(1), c.getLong(2), c.getLong(3)) else null }

    fun threadSize(threadId: String): Int =
        readableDatabase.rawQuery("SELECT COUNT(*) FROM messages WHERE thread_id = ?", arrayOf(threadId)).use { c ->
            if (c.moveToFirst()) c.getInt(0) else 0
        }

    private fun where(q: Query): Pair<String, Array<String>> {
        val clauses = ArrayList<String>()
        val args = ArrayList<String>()
        q.label?.let {
            clauses += "m.id IN (SELECT message_id FROM message_labels WHERE label = ?)"
            args += it
        }
        q.threadId?.let {
            clauses += "m.thread_id = ?"
            args += it
        }
        if (q.attachmentsOnly) clauses += "m.has_attachments = 1"
        val match = SearchSyntax.toFts(q.text)
        if (match != null) {
            clauses += "m.id IN (SELECT docid FROM fts WHERE fts MATCH ?)"
            args += match
        }
        val where = if (clauses.isEmpty()) "" else "WHERE " + clauses.joinToString(" AND ")
        return where to args.toTypedArray()
    }

    private fun row(c: Cursor): MessageRow {
        val labels = c.str("labels").split('\u001F').filter { it.isNotEmpty() }
        return MessageRow(
            id = c.long("id"), sourceId = c.long("source_id"), date = c.long("date"),
            fromName = c.str("from_name"), fromEmail = c.str("from_email"), to = c.str("to_text"),
            subject = c.str("subject"), snippet = c.str("snippet"), labels = labels,
            threadId = c.getString(c.getColumnIndexOrThrow("thread_id")),
            hasAttachments = c.int("has_attachments") == 1,
            unread = labels.any { it.equals("Unread", ignoreCase = true) },
            starred = labels.any { it.equals("Starred", ignoreCase = true) },
        )
    }

    private fun Cursor.str(col: String): String = getString(getColumnIndexOrThrow(col)).orEmpty()
    private fun Cursor.long(col: String): Long = getLong(getColumnIndexOrThrow(col))
    private fun Cursor.int(col: String): Int = getInt(getColumnIndexOrThrow(col))

    companion object {
        @Volatile private var instance: MailDb? = null

        fun get(context: Context): MailDb = instance ?: synchronized(this) {
            instance ?: MailDb(context.applicationContext).also {
                it.setWriteAheadLoggingEnabled(true)
                instance = it
            }
        }
    }
}

/**
 * Turns what the user types into an SQLite FTS query. Every word must match, as a prefix.
 * `from:`, `to:` and `subject:` limit a word to that field, and "quoted words" match as a phrase.
 */
object SearchSyntax {
    fun toFts(input: String): String? {
        val terms = ArrayList<String>()
        val re = Regex("""(?:(from|to|subject|cc):)?("[^"]*"|\S+)""", RegexOption.IGNORE_CASE)
        for (m in re.findAll(input)) {
            val field = when (m.groupValues[1].lowercase()) {
                "from", "to", "cc" -> "people:"
                "subject" -> "subject:"
                else -> ""
            }
            val raw = m.groupValues[2]
            if (raw.startsWith("\"") && raw.endsWith("\"") && raw.length >= 2) {
                val words = clean(raw.substring(1, raw.length - 1))
                if (words.isNotEmpty()) terms += "$field\"${words.joinToString(" ")}\""
            } else {
                for (w in clean(raw)) terms += "$field$w*"
            }
        }
        return terms.takeIf { it.isNotEmpty() }?.joinToString(" ")
    }

    // FTS treats punctuation as separators; keep letters and digits only.
    private fun clean(s: String): List<String> = s.split(Regex("""[^\p{L}\p{N}]+""")).filter { it.isNotEmpty() }
}
