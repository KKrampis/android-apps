package io.github.kkrampis.claudevault.data

import android.content.Context
import io.github.kkrampis.claudevault.model.Archive
import io.github.kkrampis.claudevault.model.Backend
import io.github.kkrampis.claudevault.model.Chat
import io.github.kkrampis.claudevault.model.Turn
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Persists conversations as JSON in the app's private files directory. */
class ChatStore(context: Context) {
    private val file = File(context.filesDir, "chats.json")

    fun load(): Archive {
        if (!file.exists()) return Archive()
        return try {
            val json = JSONObject(file.readText())
            val chats = json.optJSONArray("chats") ?: return Archive()
            Archive(chats = (0 until chats.length()).map { parseChat(chats.getJSONObject(it)) })
        } catch (e: Exception) { Archive() }
    }

    fun save(archive: Archive) {
        val json = JSONObject()
        json.put("chats", JSONArray().also { arr ->
            archive.chats.forEach { arr.put(serializeChat(it)) }
        })
        file.writeText(json.toString())
    }

    private fun parseChat(o: JSONObject): Chat {
        val turnsArr = o.optJSONArray("turns") ?: JSONArray()
        return Chat(
            id = o.getString("id"),
            title = o.optString("title"),
            turns = (0 until turnsArr.length()).map { parseTurn(turnsArr.getJSONObject(it)) },
            starred = o.optBoolean("starred", false),
            createdAt = o.optString("createdAt"),
            updatedAt = o.optString("updatedAt"),
        )
    }

    private fun parseTurn(o: JSONObject) = Turn(
        question = o.optString("question"),
        answer = o.optString("answer"),
        backend = Backend.from(o.optString("backend")),
        model = o.optString("model"),
        at = o.optString("at"),
    )

    private fun serializeChat(c: Chat) = JSONObject().apply {
        put("id", c.id)
        put("title", c.title)
        put("turns", JSONArray().also { arr -> c.turns.forEach { arr.put(serializeTurn(it)) } })
        put("starred", c.starred)
        put("createdAt", c.createdAt)
        put("updatedAt", c.updatedAt)
    }

    private fun serializeTurn(t: Turn) = JSONObject().apply {
        put("question", t.question)
        put("answer", t.answer)
        put("backend", t.backend.id)
        put("model", t.model)
        put("at", t.at)
    }
}
