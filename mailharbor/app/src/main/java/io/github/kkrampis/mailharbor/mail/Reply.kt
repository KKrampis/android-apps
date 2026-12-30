package io.github.kkrampis.mailharbor.mail

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Works out who a reply goes to, its subject and the quoted original. */
object Reply {
    enum class Kind { REPLY, REPLY_ALL, FORWARD }

    fun prefixed(prefix: String, subject: String): String {
        val known = if (prefix == "Re") Regex("^re\\s*:.*", RegexOption.IGNORE_CASE) else Regex("^fwd?\\s*:.*", RegexOption.IGNORE_CASE)
        return if (known.matches(subject.trim())) subject.trim() else "$prefix: ${subject.trim()}"
    }

    fun compose(m: Message, kind: Kind, me: String, zone: ZoneId = ZoneId.systemDefault()): Outgoing {
        val mine = me.lowercase()
        val fromMe = m.from.email.lowercase() == mine
        val when_ = Instant.ofEpochMilli(m.date).atZone(zone).format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT))
        val original = m.text ?: m.html?.let(Html::toText) ?: ""
        val originalHtml = m.html?.let(Html::bodyOf) ?: Html.escape(original).replace("\n", "<br>")
        if (kind == Kind.FORWARD) {
            val lines = listOf(
                "From: ${m.from}", "Date: $when_", "Subject: ${m.subject}", "To: ${m.to.joinToString(", ")}",
            ) + (if (m.cc.isEmpty()) emptyList() else listOf("Cc: ${m.cc.joinToString(", ")}"))
            val intro = listOf("---------- Forwarded message ---------") + lines
            return Outgoing(
                to = emptyList(),
                subject = prefixed("Fwd", m.subject),
                quotedText = intro.joinToString("\n") + "\n\n" + original,
                quotedHtml = "<div>" + intro.joinToString("<br>") { Html.escape(it) } + "</div><br>" + originalHtml,
                references = listOfNotNull(m.references, m.messageIdHeader).joinToString(" ").ifEmpty { null },
            )
        }
        val answerTo = if (fromMe) m.to else m.replyTo.ifEmpty { listOf(m.from) }
        val to = if (kind == Kind.REPLY) answerTo else (answerTo + if (fromMe) emptyList() else m.to)
        val toClean = to.distinctBy { it.email.lowercase() }.filter { it.email.lowercase() != mine }.ifEmpty { answerTo }
        val cc = if (kind == Kind.REPLY_ALL) {
            m.cc.distinctBy { it.email.lowercase() }.filter { a -> a.email.lowercase() != mine && toClean.none { it.email.equals(a.email, true) } }
        } else emptyList()
        val intro = "On $when_, ${m.from} wrote:"
        return Outgoing(
            to = toClean,
            cc = cc,
            subject = prefixed("Re", m.subject),
            quotedText = intro + "\n" + original.trimEnd().lines().joinToString("\n") { if (it.startsWith(">")) ">$it" else "> $it" },
            quotedHtml = "<div>" + Html.escape(intro) + "</div><blockquote style=\"margin:0 0 0 .8ex;border-left:1px solid #ccc;padding-left:1ex\">$originalHtml</blockquote>",
            inReplyTo = m.messageIdHeader,
            references = m.references,
        )
    }
}
