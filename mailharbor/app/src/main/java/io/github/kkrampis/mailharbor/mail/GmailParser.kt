package io.github.kkrampis.mailharbor.mail

import org.json.JSONObject
import java.nio.charset.Charset
import java.util.Base64

/** Turns Gmail API JSON into the app's models. */
object GmailParser {
    fun decode(data: String): ByteArray = Base64.getUrlDecoder().decode(data.trim().trimEnd('='))

    private fun headers(payload: JSONObject?): Map<String, String> {
        val out = HashMap<String, String>()
        for (h in payload?.optJSONArray("headers").objects()) out.putIfAbsent(h.getString("name").lowercase(), h.optString("value"))
        return out
    }

    fun summary(thread: JSONObject): ThreadSummary {
        val msgs = thread.optJSONArray("messages").objects()
        val labels = msgs.flatMapTo(linkedSetOf()) { it.optJSONArray("labelIds").strings() }
        val shown = msgs.filter { Labels.TRASH !in it.optJSONArray("labelIds").strings() }.ifEmpty { msgs }
        val last = shown.lastOrNull()
        val lastHeaders = headers(last?.optJSONObject("payload"))
        // A conversation only counts as trashed or spam when all of it is.
        for (whole in listOf(Labels.TRASH, Labels.SPAM)) {
            if (!msgs.all { whole in it.optJSONArray("labelIds").strings() }) labels.remove(whole)
        }
        val people = shown.flatMap { m ->
            val h = headers(m.optJSONObject("payload"))
            if (Labels.DRAFT in m.optJSONArray("labelIds").strings()) emptyList() else Addresses.parse(h["from"])
        }
        // Newest sender last, each person once.
        val senders = people.asReversed().distinctBy { it.email.lowercase() }.asReversed()
        return ThreadSummary(
            id = thread.getString("id"),
            historyId = thread.optString("historyId"),
            subject = Addresses.decodeWords(headers(shown.firstOrNull()?.optJSONObject("payload"))["subject"].orEmpty()),
            senders = senders.ifEmpty { Addresses.parse(lastHeaders["from"]) },
            snippet = Html.unescape(last?.optString("snippet").orEmpty()).replace(Regex("[\\u034F\\u200B-\\u200F\\uFEFF\\u00AD]"), "").trim(),
            date = last?.optString("internalDate")?.toLongOrNull() ?: 0,
            labels = labels,
            count = shown.size,
            // With format=metadata the parts are left out, but the top type gives attachments away.
            hasAttachment = shown.any { it.optJSONObject("payload")?.optString("mimeType") == "multipart/mixed" },
            unsubscribe = lastHeaders["list-unsubscribe"]?.takeIf { it.isNotBlank() },
            unsubscribePost = lastHeaders["list-unsubscribe-post"]?.contains("One-Click", true) == true,
        )
    }

    fun thread(o: JSONObject): MailThread = MailThread(o.getString("id"), o.optJSONArray("messages").objects().map(::message))

    fun message(m: JSONObject): Message {
        val payload = m.optJSONObject("payload") ?: JSONObject()
        val h = headers(payload)
        val id = m.getString("id")
        val body = Body()
        walk(id, payload, body)
        return Message(
            id = id,
            threadId = m.optString("threadId"),
            subject = Addresses.decodeWords(h["subject"].orEmpty()),
            from = Addresses.parse(h["from"]).firstOrNull() ?: Address("", ""),
            replyTo = Addresses.parse(h["reply-to"]),
            to = Addresses.parse(h["to"]),
            cc = Addresses.parse(h["cc"]),
            bcc = Addresses.parse(h["bcc"]),
            date = m.optString("internalDate").toLongOrNull() ?: 0,
            labels = m.optJSONArray("labelIds").strings().toSet(),
            snippet = Html.unescape(m.optString("snippet")),
            text = body.text.takeIf { it.isNotEmpty() }?.toString(),
            html = body.html.takeIf { it.isNotEmpty() }?.toString(),
            attachments = body.attachments,
            messageIdHeader = h["message-id"],
            references = h["references"],
            listUnsubscribe = h["list-unsubscribe"]?.takeIf { it.isNotBlank() },
            listUnsubscribePost = h["list-unsubscribe-post"]?.contains("One-Click", true) == true,
            calendarText = body.calendar,
        )
    }

    private class Body {
        val text = StringBuilder()
        val html = StringBuilder()
        val attachments = mutableListOf<Attachment>()
        var calendar: String? = null
    }

    private fun walk(messageId: String, part: JSONObject, out: Body) {
        val type = part.optString("mimeType").lowercase()
        val children = part.optJSONArray("parts").objects()
        val h = headers(part)
        val name = Addresses.decodeWords(part.optString("filename"))
        val body = part.optJSONObject("body")
        val data = body?.optString("data").orEmpty()
        val attachmentId = body?.optString("attachmentId").orEmpty().ifEmpty { null }
        val disposition = h["content-disposition"].orEmpty().lowercase()
        if (children.isNotEmpty() && type != "message/rfc822") {
            children.forEach { walk(messageId, it, out) }
            return
        }
        val isBody = name.isEmpty() && !disposition.startsWith("attachment") && attachmentId == null
        when {
            type == "text/calendar" && data.isNotEmpty() && out.calendar == null -> {
                out.calendar = text(data, h["content-type"])
                if (name.isEmpty()) return
            }
            isBody && type == "text/html" -> { out.html.append(text(data, h["content-type"])); return }
            isBody && type == "text/plain" -> {
                if (out.text.isNotEmpty()) out.text.append("\n")
                out.text.append(text(data, h["content-type"]))
                return
            }
        }
        if (data.isEmpty() && attachmentId == null) return
        val cid = h["content-id"]?.trim()?.trim('<', '>')
        out.attachments += Attachment(
            messageId = messageId,
            partId = part.optString("partId"),
            name = name.ifEmpty { defaultName(type) },
            mimeType = type.ifEmpty { "application/octet-stream" },
            size = body?.optLong("size") ?: 0,
            attachmentId = attachmentId,
            inlineData = data.ifEmpty { null },
            contentId = cid,
            isInline = cid != null && !disposition.startsWith("attachment"),
        )
    }

    private fun defaultName(type: String) = when {
        type == "text/calendar" -> "invite.ics"
        type == "message/rfc822" -> "forwarded.eml"
        type.startsWith("image/") -> "image." + type.substringAfter('/').substringBefore('+')
        else -> "attachment"
    }

    private fun text(data: String, contentType: String?): String {
        if (data.isEmpty()) return ""
        val bytes = decode(data)
        val name = contentType?.let { Regex("""charset\s*=\s*"?([^\s;"]+)""", RegexOption.IGNORE_CASE).find(it)?.groupValues?.get(1) }
        // Gmail usually hands text over as UTF-8 whatever the header says, so trust valid UTF-8 first.
        runCatching {
            return Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString()
        }
        val charset = name?.let { runCatching { Charset.forName(it) }.getOrNull() } ?: Charsets.ISO_8859_1
        return String(bytes, charset)
    }
}
