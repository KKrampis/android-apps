package io.github.kkrampis.mailharbor.net

import io.github.kkrampis.mailharbor.mail.GmailParser
import io.github.kkrampis.mailharbor.mail.Label
import io.github.kkrampis.mailharbor.mail.MailRule
import io.github.kkrampis.mailharbor.mail.MailThread
import io.github.kkrampis.mailharbor.mail.Message
import io.github.kkrampis.mailharbor.mail.ThreadSummary
import io.github.kkrampis.mailharbor.mail.objects
import org.json.JSONArray
import org.json.JSONObject

class ThreadRef(val id: String, val historyId: String)
class Page(val refs: List<ThreadRef>, val next: String?)
class Draft(val id: String, val message: Message)

/** The Gmail API calls the app uses. */
class GmailApi(private val api: GoogleApi) {
    private val base = "https://gmail.googleapis.com/gmail/v1/users/me"

    suspend fun email(): String = api.call("GET", "$base/profile").getString("emailAddress")

    suspend fun labels(): List<Label> = api.call("GET", "$base/labels").optJSONArray("labels").objects().map {
        Label(it.getString("id"), it.getString("name"), it.optString("type") == "user", it.optJSONObject("color")?.optString("backgroundColor"))
    }

    suspend fun createLabel(name: String): Label {
        val o = api.call("POST", "$base/labels", JSONObject().put("name", name).put("labelListVisibility", "labelShow").put("messageListVisibility", "show"))
        return Label(o.getString("id"), o.optString("name", name), true, null)
    }

    suspend fun threads(query: String, labelIds: List<String>, max: Int, pageToken: String? = null): Page {
        val params = mutableListOf<Pair<String, String?>>("maxResults" to "$max", "q" to query.ifBlank { null }, "pageToken" to pageToken)
        labelIds.forEach { params += "labelIds" to it }
        // Gmail leaves Spam and Trash out of lists unless asked, even when their label is given.
        if (labelIds.any { it == "SPAM" || it == "TRASH" }) params += "includeSpamTrash" to "true"
        val o = api.call("GET", Http.url("$base/threads", *params.toTypedArray()))
        return Page(
            o.optJSONArray("threads").objects().map { ThreadRef(it.getString("id"), it.optString("historyId")) },
            o.optString("nextPageToken").ifEmpty { null },
        )
    }

    suspend fun summary(id: String): ThreadSummary {
        val headers = listOf("From", "Subject", "List-Unsubscribe", "List-Unsubscribe-Post").map { "metadataHeaders" to it }
        return GmailParser.summary(api.call("GET", Http.url("$base/threads/$id", "format" to "metadata", *headers.toTypedArray())))
    }

    suspend fun threadJson(id: String): JSONObject = api.call("GET", "$base/threads/$id?format=full")
    suspend fun thread(id: String): MailThread = GmailParser.thread(threadJson(id))

    suspend fun modify(threadId: String, add: Collection<String>, remove: Collection<String>) {
        api.call("POST", "$base/threads/$threadId/modify", JSONObject().put("addLabelIds", JSONArray(add)).put("removeLabelIds", JSONArray(remove)))
    }

    suspend fun trash(threadId: String) { api.call("POST", "$base/threads/$threadId/trash") }
    suspend fun untrash(threadId: String) { api.call("POST", "$base/threads/$threadId/untrash") }

    /** Ids of every email matching a search, up to [max]. */
    suspend fun messageIds(query: String, max: Int): List<String> {
        val out = mutableListOf<String>()
        var token: String? = null
        do {
            val o = api.call("GET", Http.url("$base/messages", "q" to query, "maxResults" to "${minOf(500, max - out.size)}", "pageToken" to token))
            out += o.optJSONArray("messages").objects().map { it.getString("id") }
            token = o.optString("nextPageToken").ifEmpty { null }
        } while (token != null && out.size < max)
        return out
    }

    suspend fun batchModify(ids: List<String>, add: Collection<String>, remove: Collection<String>) {
        for (part in ids.chunked(1000)) {
            api.call("POST", "$base/messages/batchModify", JSONObject().put("ids", JSONArray(part)).put("addLabelIds", JSONArray(add)).put("removeLabelIds", JSONArray(remove)))
        }
    }

    suspend fun attachment(messageId: String, id: String): ByteArray =
        GmailParser.decode(api.call("GET", "$base/messages/$messageId/attachments/$id").getString("data"))

    /** Saves a draft through the upload address, which takes attachments up to Gmail's own limit. */
    suspend fun saveDraft(draftId: String?, mime: ByteArray, threadId: String?): String {
        val boundary = "mailharbor_upload"
        val meta = JSONObject().put("message", JSONObject().also { if (threadId != null) it.put("threadId", threadId) })
        val head = "--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$meta\r\n--$boundary\r\nContent-Type: message/rfc822\r\n\r\n"
        val body = head.toByteArray() + mime + "\r\n--$boundary--\r\n".toByteArray()
        val url = "https://gmail.googleapis.com/upload/gmail/v1/users/me/drafts" + (draftId?.let { "/$it" } ?: "") + "?uploadType=multipart"
        return api.raw(if (draftId == null) "POST" else "PUT", url, body, "multipart/related; boundary=$boundary").getString("id")
    }

    suspend fun sendDraft(id: String) { api.call("POST", "$base/drafts/send", JSONObject().put("id", id)) }
    suspend fun deleteDraft(id: String) { api.call("DELETE", "$base/drafts/$id") }

    /** The draft that holds a message, or null when there is none. */
    suspend fun draftForMessage(messageId: String): String? {
        var token: String? = null
        do {
            val o = api.call("GET", Http.url("$base/drafts", "maxResults" to "500", "pageToken" to token))
            o.optJSONArray("drafts").objects().firstOrNull { it.optJSONObject("message")?.optString("id") == messageId }?.let { return it.getString("id") }
            token = o.optString("nextPageToken").ifEmpty { null }
        } while (token != null)
        return null
    }

    suspend fun draft(id: String): Draft = Draft(id, GmailParser.message(api.call("GET", "$base/drafts/$id?format=full").getJSONObject("message")))

    suspend fun rules(): List<MailRule> = api.call("GET", "$base/settings/filters").optJSONArray("filter").objects().map(MailRule::parse)
    suspend fun createRule(rule: MailRule): MailRule = MailRule.parse(api.call("POST", "$base/settings/filters", rule.toJson()))
    suspend fun deleteRule(id: String) { api.call("DELETE", "$base/settings/filters/$id") }
}
