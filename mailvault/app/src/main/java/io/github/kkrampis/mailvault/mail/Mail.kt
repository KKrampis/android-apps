package io.github.kkrampis.mailvault.mail

import java.time.LocalDateTime
import java.time.ZoneOffset

data class Address(val name: String, val email: String) {
    /** The name when there is one, otherwise the address. */
    val display: String get() = name.ifBlank { email }

    override fun toString(): String = if (name.isBlank()) email else "$name <$email>"

    companion object {
        /** Parses a header like `"Doe, Jane" <jane@example.com>, bob@example.com (Bob)`. */
        fun parseList(header: String?): List<Address> {
            if (header.isNullOrBlank()) return emptyList()
            return splitOutsideQuotes(Rfc2047.decode(header), ',').mapNotNull { parse(it) }
        }

        fun parse(raw: String): Address? {
            val s = raw.trim()
            if (s.isEmpty()) return null
            val lt = s.lastIndexOf('<')
            val gt = s.lastIndexOf('>')
            if (lt >= 0 && gt > lt) {
                val email = s.substring(lt + 1, gt).trim()
                val name = s.substring(0, lt).trim().trim('"').replace("\\\"", "\"").trim()
                return Address(name, email)
            }
            val paren = Regex("""^(\S+@\S+)\s*\((.*)\)$""").find(s)
            if (paren != null) return Address(paren.groupValues[2].trim(), paren.groupValues[1])
            return Address("", s.trim('"'))
        }
    }
}

class Attachment(
    val index: Int,
    val name: String,
    val mimeType: String,
    val size: Int,
    val contentId: String?,
    val inline: Boolean,
    internal val part: MimePart,
) {
    fun bytes(): ByteArray = part.decodedBody()
}

/** An email, read from its raw bytes, with the parts a reader needs. */
class ParsedMail(val root: MimePart) {
    val subject: String = Rfc2047.decode(root.header("Subject").orEmpty()).trim()
    val from: List<Address> = Address.parseList(root.header("From"))
    val to: List<Address> = Address.parseList(root.headerAll("To").joinToString(","))
    val cc: List<Address> = Address.parseList(root.headerAll("Cc").joinToString(","))
    val bcc: List<Address> = Address.parseList(root.headerAll("Bcc").joinToString(","))
    val replyTo: List<Address> = Address.parseList(root.header("Reply-To"))
    val dateHeader: String? = root.header("Date")
    val messageId: String? = root.header("Message-ID")?.trim()

    /** Gmail labels from the Takeout export, like Inbox, Sent, Starred, Category Promotions. */
    val labels: List<String> = parseLabels(root.header("X-Gmail-Labels"))

    /** Gmail's conversation id: every message of one conversation shares it. */
    val threadId: String? = root.header("X-GM-THRID")?.trim()?.ifEmpty { null }

    var text: String? = null
        private set
    var html: String? = null
        private set
    val attachments = ArrayList<Attachment>()

    init {
        walk(root, insideAlternative = false)
    }

    private fun walk(part: MimePart, insideAlternative: Boolean) {
        val type = part.mimeType
        if (part.isMultipart) {
            part.children.forEach { walk(it, insideAlternative || type == "multipart/alternative") }
            return
        }
        if (type == "message/rfc822" && part.children.isNotEmpty()) {
            // A forwarded email: offer it as an attachment that opens as an .eml file.
            addAttachment(part, defaultName = "forwarded.eml")
            return
        }
        val isAttachment = part.disposition?.value.equals("attachment", ignoreCase = true) ||
            (part.fileName != null && !type.startsWith("text/"))
        if (!isAttachment && type == "text/plain") {
            if (text == null) text = part.text() else if (!insideAlternative) text += "\n\n" + part.text()
            return
        }
        if (!isAttachment && type == "text/html") {
            if (html == null) html = part.text() else if (!insideAlternative) html += "<hr>" + part.text()
            return
        }
        if (type == "text/calendar" && part.fileName == null) {
            addAttachment(part, defaultName = "invite.ics")
            return
        }
        addAttachment(part, defaultName = null)
    }

    private fun addAttachment(part: MimePart, defaultName: String?) {
        val name = part.fileName ?: defaultName ?: ("attachment-${attachments.size + 1}" + extensionFor(part.mimeType))
        val inline = part.disposition?.value.equals("inline", ignoreCase = true) || (part.disposition == null && part.contentId != null)
        attachments.add(Attachment(attachments.size, name, part.mimeType, estimateSize(part), part.contentId, inline, part))
    }

    private fun estimateSize(part: MimePart): Int {
        val raw = part.rawBodySize
        return if (part.header("Content-Transfer-Encoding")?.trim()?.lowercase() == "base64") raw * 3 / 4 else raw
    }

    /** Text for searching and previews: the plain text part, or the HTML part as text. */
    fun searchText(): String = text?.takeIf { it.isNotBlank() } ?: html?.let { Html.toText(it) }.orEmpty()

    /** Epoch milliseconds, from the Date header or else the mbox separator line; 0 when neither parses. */
    fun dateMillis(separator: String? = null): Long =
        Dates.parse(dateHeader) ?: separator?.let { Dates.parseSeparator(it) } ?: 0L

    companion object {
        fun parse(bytes: ByteArray) = ParsedMail(MimePart.parse(bytes))

        fun parseLabels(header: String?): List<String> {
            if (header.isNullOrBlank()) return emptyList()
            return splitOutsideQuotes(Rfc2047.decode(header), ',')
                .map { it.trim().trim('"').replace("\\\"", "\"") }
                .filter { it.isNotEmpty() }
                .distinct()
        }

        private fun extensionFor(type: String) = when (type) {
            "image/jpeg" -> ".jpg"
            "image/png" -> ".png"
            "image/gif" -> ".gif"
            "application/pdf" -> ".pdf"
            "text/plain" -> ".txt"
            "text/html" -> ".html"
            else -> ""
        }
    }
}

object Dates {
    private val MONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
    private val ZONES = mapOf(
        "UT" to 0, "UTC" to 0, "GMT" to 0, "Z" to 0,
        "EST" to -500, "EDT" to -400, "CST" to -600, "CDT" to -500,
        "MST" to -700, "MDT" to -600, "PST" to -800, "PDT" to -700,
        "CET" to 100, "CEST" to 200, "BST" to 100, "IST" to 530, "JST" to 900,
    )
    private val RFC822 = Regex(
        """(\d{1,2})\s+([A-Za-z]{3})[a-z]*\.?\s+(\d{2,4})\s+(\d{1,2}):(\d{2})(?::(\d{2}))?(?:\.\d+)?\s*([+-]\d{2}:?\d{2}|[A-Za-z]{1,5})?""",
    )
    // asctime, as in "From 123@xxx Fri Feb 18 10:20:30 +0000 2022" or "Fri Feb 18 10:20:30 2022".
    private val ASCTIME = Regex(
        """([A-Za-z]{3})\s+(\d{1,2})\s+(\d{1,2}):(\d{2})(?::(\d{2}))?\s+(?:([+-]\d{4})\s+)?(\d{4})""",
    )

    /** Parses an email Date header into epoch milliseconds, leniently. */
    fun parse(header: String?): Long? {
        if (header.isNullOrBlank()) return null
        val m = RFC822.find(header) ?: return null
        val day = m.groupValues[1].toInt()
        val month = MONTHS.indexOf(m.groupValues[2].lowercase()) + 1
        if (month == 0) return null
        var year = m.groupValues[3].toInt()
        if (year < 50) year += 2000 else if (year < 100) year += 1900
        val offset = zoneMinutes(m.groupValues[7])
        return build(year, month, day, m.groupValues[4].toInt(), m.groupValues[5].toInt(), m.groupValues[6].toIntOrNull() ?: 0, offset)
    }

    fun parseSeparator(line: String): Long? {
        val m = ASCTIME.find(line) ?: return null
        val month = MONTHS.indexOf(m.groupValues[1].lowercase()) + 1
        if (month == 0) return null
        return build(
            m.groupValues[7].toInt(), month, m.groupValues[2].toInt(),
            m.groupValues[3].toInt(), m.groupValues[4].toInt(), m.groupValues[5].toIntOrNull() ?: 0,
            zoneMinutes(m.groupValues[6]),
        )
    }

    private fun zoneMinutes(zone: String): Int {
        if (zone.isEmpty()) return 0
        if (zone[0] == '+' || zone[0] == '-') {
            val digits = zone.substring(1).replace(":", "")
            val h = digits.take(2).toIntOrNull() ?: 0
            val mm = digits.drop(2).toIntOrNull() ?: 0
            val total = h * 60 + mm
            return if (zone[0] == '-') -total else total
        }
        val hhmm = ZONES[zone.uppercase()] ?: 0
        return (hhmm / 100) * 60 + (hhmm % 100)
    }

    private fun build(year: Int, month: Int, day: Int, hour: Int, minute: Int, second: Int, offsetMinutes: Int): Long? = try {
        LocalDateTime.of(year, month, day, hour.coerceIn(0, 23), minute.coerceIn(0, 59), second.coerceIn(0, 59))
            .toInstant(ZoneOffset.ofTotalSeconds((offsetMinutes * 60).coerceIn(-18 * 3600, 18 * 3600)))
            .toEpochMilli()
    } catch (e: Exception) {
        null
    }
}

object Html {
    private val DROP = Regex("""(?is)<(head|style|script|title)\b.*?</\1\s*>""")
    private val COMMENT = Regex("""(?s)<!--.*?-->""")
    private val BREAK = Regex("""(?i)<\s*(br|/p|/div|/tr|/h[1-6]|/ul|/ol|/table|hr)\b[^>]*>""")
    private val ITEM = Regex("""(?i)<\s*li\b[^>]*>""")
    private val CELL = Regex("""(?i)</\s*t[dh]\s*>""")
    private val TAG = Regex("""<[^>]*>""")
    private val ENTITY = Regex("""&(#\d+|#[xX][0-9a-fA-F]+|[a-zA-Z]+);""")
    private val SPACES = Regex("""[ \t\u00A0\u200C\u200B\u034F]+""")
    private val BLANK_LINES = Regex("""\n\s*\n(\s*\n)+""")
    private val NAMED = mapOf(
        "nbsp" to " ", "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'",
        "rsquo" to "\u2019", "lsquo" to "\u2018", "rdquo" to "\u201D", "ldquo" to "\u201C",
        "ndash" to "\u2013", "mdash" to "\u2014", "hellip" to "\u2026", "copy" to "\u00A9",
        "reg" to "\u00AE", "trade" to "\u2122", "euro" to "\u20AC", "pound" to "\u00A3", "bull" to "\u2022",
        "zwnj" to "", "zwj" to "",
    )

    /** Turns an HTML email into readable plain text, for search and previews. */
    fun toText(html: String): String {
        var s = DROP.replace(html, " ")
        s = COMMENT.replace(s, " ")
        s = BREAK.replace(s, "\n")
        s = ITEM.replace(s, "\n• ")
        s = CELL.replace(s, " ")
        s = TAG.replace(s, "")
        s = decodeEntities(s)
        s = SPACES.replace(s, " ")
        s = s.lines().joinToString("\n") { it.trim() }
        s = BLANK_LINES.replace(s, "\n\n")
        return s.trim()
    }

    fun decodeEntities(s: String): String = ENTITY.replace(s) { m ->
        val e = m.groupValues[1]
        when {
            e.startsWith("#x") || e.startsWith("#X") -> e.substring(2).toIntOrNull(16)?.let { codePoint(it) } ?: m.value
            e.startsWith("#") -> e.substring(1).toIntOrNull()?.let { codePoint(it) } ?: m.value
            else -> NAMED[e.lowercase()] ?: m.value
        }
    }

    private fun codePoint(cp: Int): String = if (Character.isValidCodePoint(cp)) String(Character.toChars(cp)) else ""
}
