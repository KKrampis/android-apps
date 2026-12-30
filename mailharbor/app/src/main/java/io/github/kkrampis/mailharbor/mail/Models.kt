package io.github.kkrampis.mailharbor.mail

import org.json.JSONArray
import org.json.JSONObject

data class Address(val name: String, val email: String) {
    val display: String get() = name.ifBlank { email }
    override fun toString() = if (name.isBlank()) email else "$name <$email>"
}

/** One row of the message list: a whole conversation, as Gmail shows it. */
data class ThreadSummary(
    val id: String,
    val historyId: String,
    val subject: String,
    val senders: List<Address>,
    val snippet: String,
    val date: Long,
    val labels: Set<String>,
    val count: Int,
    val hasAttachment: Boolean,
    val unsubscribe: String?,
    val unsubscribePost: Boolean,
) {
    val unread get() = Labels.UNREAD in labels
    val starred get() = Labels.STARRED in labels
    val from: Address get() = senders.lastOrNull() ?: Address("", "")

    fun toJson(): String = JSONObject()
        .put("id", id).put("h", historyId).put("s", subject).put("sn", snippet).put("d", date)
        .put("l", JSONArray(labels.toList())).put("c", count).put("a", hasAttachment)
        .put("f", JSONArray(senders.map { JSONArray(listOf(it.name, it.email)) }))
        .put("u", unsubscribe ?: JSONObject.NULL).put("up", unsubscribePost)
        .toString()

    companion object {
        fun fromJson(text: String): ThreadSummary {
            val o = JSONObject(text)
            return ThreadSummary(
                id = o.getString("id"),
                historyId = o.getString("h"),
                subject = o.getString("s"),
                senders = o.getJSONArray("f").let { a -> (0 until a.length()).map { i -> a.getJSONArray(i).let { Address(it.getString(0), it.getString(1)) } } },
                snippet = o.getString("sn"),
                date = o.getLong("d"),
                labels = o.getJSONArray("l").strings().toSet(),
                count = o.getInt("c"),
                hasAttachment = o.getBoolean("a"),
                unsubscribe = if (o.isNull("u")) null else o.getString("u"),
                unsubscribePost = o.getBoolean("up"),
            )
        }
    }
}

data class Attachment(
    val messageId: String,
    val partId: String,
    val name: String,
    val mimeType: String,
    val size: Long,
    /** Set for attachments that Gmail serves separately; small ones carry [inlineData]. */
    val attachmentId: String?,
    val inlineData: String?,
    val contentId: String?,
    val isInline: Boolean,
)

data class Message(
    val id: String,
    val threadId: String,
    val subject: String,
    val from: Address,
    val replyTo: List<Address>,
    val to: List<Address>,
    val cc: List<Address>,
    val bcc: List<Address>,
    val date: Long,
    val labels: Set<String>,
    val snippet: String,
    val text: String?,
    val html: String?,
    val attachments: List<Attachment>,
    val messageIdHeader: String?,
    val references: String?,
    val listUnsubscribe: String?,
    val listUnsubscribePost: Boolean,
    /** The text/calendar part of an invitation, or the attachment that holds it. */
    val calendarText: String?,
) {
    val isDraft get() = Labels.DRAFT in labels
}

data class MailThread(val id: String, val messages: List<Message>) {
    val subject: String get() = messages.firstOrNull()?.subject.orEmpty()
    val labels: Set<String> get() = messages.flatMapTo(mutableSetOf()) { it.labels }
}

data class Label(val id: String, val name: String, val user: Boolean, val color: String?)

/** Gmail's fixed label ids. */
object Labels {
    const val INBOX = "INBOX"
    const val UNREAD = "UNREAD"
    const val STARRED = "STARRED"
    const val IMPORTANT = "IMPORTANT"
    const val SENT = "SENT"
    const val DRAFT = "DRAFT"
    const val SPAM = "SPAM"
    const val TRASH = "TRASH"
    const val PERSONAL = "CATEGORY_PERSONAL"
    const val PROMOTIONS = "CATEGORY_PROMOTIONS"
    const val SOCIAL = "CATEGORY_SOCIAL"
    const val UPDATES = "CATEGORY_UPDATES"
    const val FORUMS = "CATEGORY_FORUMS"
    val CATEGORIES = listOf(PERSONAL, PROMOTIONS, SOCIAL, UPDATES, FORUMS)

    fun title(id: String, labels: List<Label> = emptyList()): String = when (id) {
        INBOX -> "Inbox"
        UNREAD -> "Unread"
        STARRED -> "Starred"
        IMPORTANT -> "Important"
        SENT -> "Sent"
        DRAFT -> "Draft"
        SPAM -> "Spam"
        TRASH -> "Trash"
        PERSONAL -> "Primary"
        PROMOTIONS -> "Promotions"
        SOCIAL -> "Social"
        UPDATES -> "Updates"
        FORUMS -> "Forums"
        else -> labels.firstOrNull { it.id == id }?.name ?: id
    }
}

/** Something the list screen can show: a tab, a label or a search. */
data class Mailbox(val title: String, val query: String, val labelIds: List<String> = emptyList(), val category: String? = null) {
    val key: String get() = labelIds.joinToString(",") + "|" + query

    /** The label a conversation must keep to stay in this view, used to drop rows after an action. */
    fun stillShows(labels: Set<String>): Boolean {
        val trashed = Labels.TRASH in labels
        val spam = Labels.SPAM in labels
        return when {
            Labels.TRASH in labelIds -> trashed
            Labels.SPAM in labelIds -> spam
            trashed || spam -> false
            query.startsWith("in:inbox") && Labels.INBOX !in labels -> false
            category != null && category != Labels.PERSONAL && category !in labels -> false
            category == Labels.PERSONAL && labels.any { it in Labels.CATEGORIES && it != Labels.PERSONAL } -> false
            else -> labels.containsAll(labelIds)
        }
    }

    companion object {
        val PRIMARY = Mailbox("Primary", "in:inbox category:primary", category = Labels.PERSONAL)
        val PROMOTIONS = Mailbox("Promotions", "in:inbox category:promotions", category = Labels.PROMOTIONS)
        val SOCIAL = Mailbox("Social", "in:inbox category:social", category = Labels.SOCIAL)
        val UPDATES = Mailbox("Updates", "in:inbox category:updates", category = Labels.UPDATES)
        val FORUMS = Mailbox("Forums", "in:inbox category:forums", category = Labels.FORUMS)

        /** The same tabs as Gmail, in Gmail's order. */
        val TABS = listOf(PRIMARY, PROMOTIONS, SOCIAL, UPDATES, FORUMS)

        val ALL_INBOX = Mailbox("All inboxes", "in:inbox")
        val STARRED = Mailbox("Starred", "", listOf(Labels.STARRED))
        val IMPORTANT = Mailbox("Important", "", listOf(Labels.IMPORTANT))
        val SENT = Mailbox("Sent", "", listOf(Labels.SENT))
        val DRAFTS = Mailbox("Drafts", "", listOf(Labels.DRAFT))
        val ALL_MAIL = Mailbox("All mail", "-in:spam -in:trash")
        val SPAM = Mailbox("Spam", "", listOf(Labels.SPAM))
        val TRASH = Mailbox("Trash", "", listOf(Labels.TRASH))
        val FOLDERS = listOf(STARRED, IMPORTANT, SENT, DRAFTS, ALL_MAIL, SPAM, TRASH)

        fun label(l: Label) = Mailbox(l.name, "", listOf(l.id))
        fun search(q: String) = Mailbox("Search", q)
    }
}

/** The one-tap filters above the list. Each adds a Gmail search term to the current view. */
enum class QuickFilter(val title: String, val term: String) {
    UNREAD("Unread", "is:unread"),
    STARRED("Starred", "is:starred"),
    ATTACHMENT("Attachments", "has:attachment"),
    WEEK("Last 7 days", "newer_than:7d"),
    IMPORTANT("Important", "is:important"),
    TO_ME("To me", "to:me"),
}

/** A Gmail filter: mail matching the criteria gets the actions, on Google's side. */
data class MailRule(
    val id: String?,
    val from: String = "",
    val to: String = "",
    val subject: String = "",
    val query: String = "",
    val hasAttachment: Boolean = false,
    val addLabels: List<String> = emptyList(),
    val removeLabels: List<String> = emptyList(),
) {
    /** The search that finds the same mail, to apply the rule to what is already there. */
    fun asQuery(): String = listOfNotNull(
        from.takeIf { it.isNotBlank() }?.let { "from:(${it.trim()})" },
        to.takeIf { it.isNotBlank() }?.let { "to:(${it.trim()})" },
        subject.takeIf { it.isNotBlank() }?.let { "subject:(${it.trim()})" },
        query.trim().takeIf { it.isNotEmpty() },
        "has:attachment".takeIf { hasAttachment },
    ).joinToString(" ")

    fun toJson(): JSONObject {
        val c = JSONObject()
        if (from.isNotBlank()) c.put("from", from.trim())
        if (to.isNotBlank()) c.put("to", to.trim())
        if (subject.isNotBlank()) c.put("subject", subject.trim())
        if (query.isNotBlank()) c.put("query", query.trim())
        if (hasAttachment) c.put("hasAttachment", true)
        val a = JSONObject()
        if (addLabels.isNotEmpty()) a.put("addLabelIds", JSONArray(addLabels))
        if (removeLabels.isNotEmpty()) a.put("removeLabelIds", JSONArray(removeLabels))
        return JSONObject().put("criteria", c).put("action", a)
    }

    companion object {
        fun parse(o: JSONObject): MailRule {
            val c = o.optJSONObject("criteria") ?: JSONObject()
            val a = o.optJSONObject("action") ?: JSONObject()
            return MailRule(
                id = o.optString("id").ifEmpty { null },
                from = c.optString("from"),
                to = c.optString("to"),
                subject = c.optString("subject"),
                query = listOf(c.optString("query"), c.optString("negatedQuery").let { if (it.isEmpty()) "" else "-{$it}" })
                    .filter { it.isNotEmpty() }.joinToString(" "),
                hasAttachment = c.optBoolean("hasAttachment"),
                addLabels = a.optJSONArray("addLabelIds").strings(),
                removeLabels = a.optJSONArray("removeLabelIds").strings(),
            )
        }
    }
}

fun JSONArray?.strings(): List<String> = if (this == null) emptyList() else (0 until length()).map { getString(it) }
fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).map { getJSONObject(it) }
