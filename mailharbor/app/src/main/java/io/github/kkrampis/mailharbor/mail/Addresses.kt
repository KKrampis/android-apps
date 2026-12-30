package io.github.kkrampis.mailharbor.mail

import java.nio.charset.Charset
import java.util.Base64

object Addresses {
    /** Splits a From/To/Cc header. Commas inside quotes or angle brackets do not separate addresses. */
    fun parse(header: String?): List<Address> {
        if (header.isNullOrBlank()) return emptyList()
        val parts = mutableListOf<String>()
        val cur = StringBuilder()
        var quoted = false
        var angle = false
        var escaped = false
        for (c in header) {
            when {
                escaped -> { cur.append(c); escaped = false; continue }
                c == '\\' && quoted -> { cur.append(c); escaped = true; continue }
                c == '"' -> quoted = !quoted
                c == '<' && !quoted -> angle = true
                c == '>' && !quoted -> angle = false
                (c == ',' || c == ';') && !quoted && !angle -> { parts += cur.toString(); cur.clear(); continue }
            }
            cur.append(c)
        }
        parts += cur.toString()
        return parts.mapNotNull { one(it) }
    }

    private fun one(raw: String): Address? {
        val s = raw.trim()
        if (s.isEmpty()) return null
        val open = s.lastIndexOf('<')
        val close = s.lastIndexOf('>')
        if (open >= 0 && close > open) {
            val email = s.substring(open + 1, close).trim()
            var name = s.substring(0, open).trim()
            if (name.length >= 2 && name.startsWith('"') && name.endsWith('"')) name = name.substring(1, name.length - 1)
            name = decodeWords(name.replace(Regex("""\\(.)"""), "$1")).trim()
            return if (email.isEmpty() && name.isEmpty()) null else Address(if (name.equals(email, true)) "" else name, email)
        }
        return Address("", s.trim('"'))
    }

    fun isValid(email: String) = Regex("""[^\s@<>,;"]+@[^\s@<>,;"]+\.[^\s@<>,;"]+""").matches(email.trim())

    private val WORD = Regex("""=\?([^?*]+)(?:\*[^?]*)?\?([bBqQ])\?([^?]*)\?=""")

    /** Decodes RFC 2047 words such as `=?UTF-8?B?…?=`. Text without them comes back unchanged. */
    fun decodeWords(s: String): String {
        if (!s.contains("=?")) return s
        val joined = s.replace(Regex("""\?=\s+=\?"""), "?==?")
        return WORD.replace(joined) { m ->
            runCatching {
                val charset = Charset.forName(m.groupValues[1])
                val body = m.groupValues[3]
                val bytes = if (m.groupValues[2].equals("b", true)) Base64.getMimeDecoder().decode(body) else {
                    val out = java.io.ByteArrayOutputStream()
                    var i = 0
                    while (i < body.length) {
                        val c = body[i]
                        if (c == '=' && i + 2 < body.length) {
                            out.write(body.substring(i + 1, i + 3).toInt(16)); i += 3
                        } else { out.write(if (c == '_') 32 else c.code); i++ }
                    }
                    out.toByteArray()
                }
                String(bytes, charset)
            }.getOrDefault(m.value)
        }
    }
}
