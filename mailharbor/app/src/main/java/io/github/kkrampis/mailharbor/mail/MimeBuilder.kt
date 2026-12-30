package io.github.kkrampis.mailharbor.mail

import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.UUID

class OutgoingFile(val name: String, val mimeType: String, val bytes: ByteArray)

data class Outgoing(
    val to: List<Address>,
    val cc: List<Address> = emptyList(),
    val bcc: List<Address> = emptyList(),
    val subject: String = "",
    val body: String = "",
    /** The original email, for replies and forwards, already introduced by a line such as "On … wrote:". */
    val quotedText: String? = null,
    val quotedHtml: String? = null,
    val inReplyTo: String? = null,
    val references: String? = null,
    val files: List<OutgoingFile> = emptyList(),
)

/** Writes an email as RFC 5322 text: plain and HTML versions, plus attachments. Pure ASCII output. */
object MimeBuilder {
    fun build(m: Outgoing, boundary: () -> String = { "mh_" + UUID.randomUUID().toString().replace("-", "") }): ByteArray {
        val out = ByteArrayOutputStream()
        fun line(s: String = "") = out.write((s + "\r\n").toByteArray(Charsets.US_ASCII))
        fun addresses(name: String, list: List<Address>) {
            if (list.isNotEmpty()) line("$name: " + list.joinToString(",\r\n ") { address(it) })
        }
        addresses("To", m.to)
        addresses("Cc", m.cc)
        addresses("Bcc", m.bcc)
        line("Subject: " + encodeHeader(oneLine(m.subject)))
        m.inReplyTo?.let { line("In-Reply-To: " + ascii(it)) }
        val refs = listOfNotNull(m.references, m.inReplyTo).joinToString(" ").split(Regex("\\s+")).filter { it.isNotEmpty() }.distinct()
        if (refs.isNotEmpty()) line("References: " + refs.joinToString("\r\n ") { ascii(it) })
        line("MIME-Version: 1.0")

        val alt = boundary()
        val mixed = if (m.files.isEmpty()) null else boundary()
        if (mixed != null) {
            line("Content-Type: multipart/mixed; boundary=\"$mixed\"")
            line()
            line("--$mixed")
        }
        line("Content-Type: multipart/alternative; boundary=\"$alt\"")
        line()
        val text = m.body + (m.quotedText?.let { "\n\n$it" } ?: "")
        val html = "<div dir=\"auto\">" + Html.escape(m.body).replace("\n", "<br>\n") + "</div>" + (m.quotedHtml?.let { "<br>\n$it" } ?: "")
        for ((type, content) in listOf("text/plain" to text, "text/html" to html)) {
            line("--$alt")
            line("Content-Type: $type; charset=UTF-8")
            line("Content-Transfer-Encoding: base64")
            line()
            out.write(BASE64.encode(content.toByteArray()))
            line()
        }
        line("--$alt--")
        if (mixed != null) {
            for (f in m.files) {
                val name = encodeHeader(oneLine(f.name).replace("\"", "'"))
                line("--$mixed")
                line("Content-Type: ${ascii(oneLine(f.mimeType))}; name=\"$name\"")
                line("Content-Disposition: attachment; filename=\"$name\"")
                line("Content-Transfer-Encoding: base64")
                line()
                out.write(BASE64.encode(f.bytes))
                line()
            }
            line("--$mixed--")
        }
        return out.toByteArray()
    }

    private val BASE64 = Base64.getMimeEncoder(76, "\r\n".toByteArray())

    /** Line breaks in a header would let text turn into extra headers, so they never pass. */
    private fun oneLine(s: String) = s.replace(Regex("[\\r\\n\\u0000]+"), " ").trim()
    private fun ascii(s: String) = oneLine(s).filter { it.code in 32..126 }

    private fun address(a: Address): String {
        val email = ascii(a.email)
        val name = oneLine(a.name)
        return when {
            name.isEmpty() -> email
            name.all { it.code in 32..126 } -> "\"" + name.replace("\\", "\\\\").replace("\"", "\\\"") + "\" <$email>"
            else -> encodeHeader(name) + " <$email>"
        }
    }

    /** RFC 2047, split so that no encoded word passes 75 characters or cuts a character in half. */
    fun encodeHeader(s: String): String {
        if (s.all { it.code in 32..126 }) return s
        val words = mutableListOf<String>()
        val cur = StringBuilder()
        var size = 0
        var i = 0
        while (i < s.length) {
            val cp = s.codePointAt(i)
            val ch = String(Character.toChars(cp))
            val n = ch.toByteArray().size
            if (size + n > 42) { words += cur.toString(); cur.clear(); size = 0 }
            cur.append(ch); size += n
            i += ch.length
        }
        if (cur.isNotEmpty()) words += cur.toString()
        return words.joinToString("\r\n ") { "=?UTF-8?B?" + Base64.getEncoder().encodeToString(it.toByteArray()) + "?=" }
    }
}
