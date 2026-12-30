package io.github.kkrampis.mailharbor.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import io.github.kkrampis.mailharbor.mail.Address
import io.github.kkrampis.mailharbor.mail.ThreadSummary

/**
 * What the phone remembers, so lists open at once and opened mail can be read offline.
 * Rows carry Gmail's history id: a conversation that has not changed is never downloaded again.
 */
class Cache(context: Context) : SQLiteOpenHelper(context, "mail.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE summary(id TEXT PRIMARY KEY, history TEXT, json TEXT NOT NULL)")
        db.execSQL("CREATE TABLE list(view TEXT PRIMARY KEY, ids TEXT NOT NULL)")
        db.execSQL("CREATE TABLE detail(id TEXT PRIMARY KEY, json TEXT NOT NULL, saved INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE contact(email TEXT PRIMARY KEY, name TEXT NOT NULL, n INTEGER NOT NULL)")
    }

    override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) = Unit

    @Synchronized
    fun summary(id: String): ThreadSummary? = readableDatabase.rawQuery("SELECT json FROM summary WHERE id=?", arrayOf(id)).use {
        if (it.moveToFirst()) runCatching { ThreadSummary.fromJson(it.getString(0)) }.getOrNull() else null
    }

    @Synchronized
    fun put(s: ThreadSummary) {
        writableDatabase.insertWithOnConflict("summary", null, ContentValues().apply {
            put("id", s.id); put("history", s.historyId); put("json", s.toJson())
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    @Synchronized
    fun saveList(view: String, ids: List<String>) {
        writableDatabase.insertWithOnConflict("list", null, ContentValues().apply {
            put("view", view); put("ids", ids.joinToString(","))
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun list(view: String): List<ThreadSummary> {
        val ids = synchronized(this) {
            readableDatabase.rawQuery("SELECT ids FROM list WHERE view=?", arrayOf(view)).use { if (it.moveToFirst()) it.getString(0) else "" }
        }
        return ids.split(',').filter { it.isNotEmpty() }.mapNotNull(::summary)
    }

    @Synchronized
    fun saveDetail(id: String, json: String) {
        // A row this large could not be read back through Android's cursor window.
        if (json.length > 900_000) return
        writableDatabase.insertWithOnConflict("detail", null, ContentValues().apply {
            put("id", id); put("json", json); put("saved", System.currentTimeMillis())
        }, SQLiteDatabase.CONFLICT_REPLACE)
        writableDatabase.execSQL("DELETE FROM detail WHERE id NOT IN (SELECT id FROM detail ORDER BY saved DESC LIMIT 300)")
    }

    @Synchronized
    fun detail(id: String): String? = readableDatabase.rawQuery("SELECT json FROM detail WHERE id=?", arrayOf(id)).use {
        if (it.moveToFirst()) runCatching { it.getString(0) }.getOrNull() else null
    }

    @Synchronized
    fun seen(people: List<Address>) {
        val db = writableDatabase
        for (a in people) {
            val email = a.email.lowercase()
            if (!email.contains('@') || Regex("no-?reply|do-?not-?reply|notification|mailer|bounce").containsMatchIn(email)) continue
            db.execSQL("INSERT OR IGNORE INTO contact(email,name,n) VALUES(?,?,0)", arrayOf<Any>(email, a.name))
            db.execSQL("UPDATE contact SET n=n+1, name=CASE WHEN ?='' THEN name ELSE ? END WHERE email=?", arrayOf<Any>(a.name, a.name, email))
        }
    }

    @Synchronized
    fun contacts(start: String, limit: Int = 6): List<Address> {
        val like = "%" + start.trim().replace("%", "").replace("_", "\\_") + "%"
        return readableDatabase.rawQuery(
            "SELECT name,email FROM contact WHERE email LIKE ? ESCAPE '\\' OR name LIKE ? ESCAPE '\\' ORDER BY n DESC LIMIT $limit", arrayOf(like, like),
        ).use { c -> buildList { while (c.moveToNext()) add(Address(c.getString(0), c.getString(1))) } }
    }

    @Synchronized
    fun clear() {
        for (t in listOf("summary", "list", "detail", "contact")) writableDatabase.delete(t, null, null)
    }
}
