package io.github.kkrampis.mailvault.mail

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.Base64

/** A parsed MIME part: its headers, its body before transfer decoding, and any sub-parts. */
class MimePart(
    val headers: List<Pair<String, String>>,
    private val raw: ByteArray,
    private val bodyStart: Int,
    private val bodyEnd: Int,
    val children: List<MimePart>,
) {
    fun header(name: String): String? = headers.firstOrNull { it.first.equals(name, ignoreCase = true) }?.second
    fun headerAll(name: String): List<String> = headers.filter { it.first.equals(name, ignoreCase = true) }.map { it.second }

    val contentType: HeaderValue by lazy { HeaderValue.parse(header("Content-Type") ?: "text/plain") }
    val disposition: HeaderValue? by lazy { header("Content-Disposition")?.let { HeaderValue.parse(it) } }

    /** "text/plain", "multipart/mixed", … always lower case. */
    val mimeType: String get() = contentType.value.lowercase().ifEmpty { "text/plain" }
    val isMultipart get() = mimeType.startsWith("multipart/")
    val rawBodySize get() = bodyEnd - bodyStart

    /** The file name from Content-Disposition or Content-Type, if any. */
    val fileName: String? by lazy {
        (disposition?.param("filename") ?: contentType.param("name"))?.let { Rfc2047.decode(it) }?.trim()?.ifEmpty { null }
    }

    val contentId: String? get() = header("Content-ID")?.trim()?.removePrefix("<")?.removeSuffix(">")

    /** The body after base64 or quoted-printable decoding. */
    fun decodedBody(): ByteArray {
        val body = raw.copyOfRange(bodyStart, bodyEnd)
        return when (header("Content-Transfer-Encoding")?.trim()?.lowercase()) {
            "base64" -> decodeBase64(body)
            "quoted-printable" -> QuotedPrintable.decode(body)
            else -> body
        }
    }

    /** The body as text, using the charset from Content-Type. */
    fun text(): String = Charsets2.decode(decodedBody(), contentType.param("charset"))

    companion object {
        private const val MAX_DEPTH = 20

        fun parse(bytes: ByteArray): MimePart = parse(bytes, 0, bytes.size, 0)

        private fun parse(raw: ByteArray, start: Int, end: Int, depth: Int): MimePart {
            val split = findHeaderEnd(raw, start, end)
            val headers = parseHeaders(raw, start, split.first)
            val bodyStart = split.second
            val part = MimePart(headers, raw, bodyStart, end, emptyList())
            if (depth >= MAX_DEPTH) return part
            val type = part.mimeType
            val children = when {
                type.startsWith("multipart/") -> {
                    val boundary = part.contentType.param("boundary")
                    if (boundary.isNullOrEmpty()) emptyList()
                    else splitMultipart(raw, bodyStart, end, boundary).map { (s, e) -> parse(raw, s, e, depth + 1) }
                }
                type == "message/rfc822" && part.header("Content-Transfer-Encoding")?.trim()?.lowercase()
                    .let { it == null || it == "7bit" || it == "8bit" || it == "binary" } ->
                    listOf(parse(raw, bodyStart, end, depth + 1))
                else -> emptyList()
            }
            return if (children.isEmpty()) part else MimePart(headers, raw, bodyStart, end, children)
        }

        /** Returns (end of headers, start of body). */
        private fun findHeaderEnd(raw: ByteArray, start: Int, end: Int): Pair<Int, Int> {
            var i = start
            // A part that starts with a blank line has no headers.
            if (i < end && (raw[i] == '\n'.code.toByte())) return start to i + 1
            if (i + 1 < end && raw[i] == '\r'.code.toByte() && raw[i + 1] == '\n'.code.toByte()) return start to i + 2
            while (i < end) {
                if (raw[i] == '\n'.code.toByte()) {
                    val j = i + 1
                    if (j < end && raw[j] == '\n'.code.toByte()) return i + 1 to j + 1
                    if (j + 1 < end && raw[j] == '\r'.code.toByte() && raw[j + 1] == '\n'.code.toByte()) return i + 1 to j + 2
                }
                i++
            }
            return end to end
        }

        internal fun parseHeaders(raw: ByteArray, start: Int, end: Int): List<Pair<String, String>> {
            val text = Charsets2.decode(raw.copyOfRange(start, end), null)
            val result = ArrayList<Pair<String, String>>()
            var name: String? = null
            val value = StringBuilder()
            fun flush() {
                name?.let { result.add(it to value.toString().trim()) }
                name = null
                value.setLength(0)
            }
            for (line in text.split('\n')) {
                val l = line.removeSuffix("\r")
                if (l.isEmpty()) continue
                if ((l[0] == ' ' || l[0] == '\t') && name != null) {
                    value.append(' ').append(l.trim())
                    continue
                }
                val colon = l.indexOf(':')
                if (colon <= 0) continue
                flush()
                name = l.substring(0, colon).trim()
                value.append(l.substring(colon + 1))
            }
            flush()
            return result
        }

        private fun splitMultipart(raw: ByteArray, start: Int, end: Int, boundary: String): List<Pair<Int, Int>> {
            val delim = "--$boundary".toByteArray(Charsets.ISO_8859_1)
            val parts = ArrayList<Pair<Int, Int>>()
            var partStart = -1
            var i = start
            while (i < end) {
                // Each delimiter sits at the start of a line.
                var lineEnd = i
                while (lineEnd < end && raw[lineEnd] != '\n'.code.toByte()) lineEnd++
                val next = if (lineEnd < end) lineEnd + 1 else end
                if (matches(raw, i, lineEnd, delim)) {
                    val closing = lineEnd - i >= delim.size + 2 &&
                        raw[i + delim.size] == '-'.code.toByte() && raw[i + delim.size + 1] == '-'.code.toByte()
                    if (partStart >= 0) {
                        // The newline before the delimiter belongs to the delimiter.
                        var e = i
                        if (e > partStart && raw[e - 1] == '\n'.code.toByte()) e--
                        if (e > partStart && raw[e - 1] == '\r'.code.toByte()) e--
                        parts.add(partStart to e)
                    }
                    if (closing) return parts
                    partStart = next
                }
                i = next
            }
            if (partStart in 0 until end) parts.add(partStart to end)
            return parts
        }

        private fun matches(raw: ByteArray, s: Int, e: Int, delim: ByteArray): Boolean {
            if (e - s < delim.size) return false
            for (k in delim.indices) if (raw[s + k] != delim[k]) return false
            // Only whitespace or "--" may follow the boundary.
            var k = s + delim.size
            if (k + 1 < e && raw[k] == '-'.code.toByte() && raw[k + 1] == '-'.code.toByte()) k += 2
            while (k < e) {
                val b = raw[k]
                if (b != ' '.code.toByte() && b != '\t'.code.toByte() && b != '\r'.code.toByte()) return false
                k++
            }
            return true
        }

        private fun decodeBase64(body: ByteArray): ByteArray {
            // Keep only base64 characters, then pad, so slightly broken bodies still decode.
            val clean = ByteArrayOutputStream(body.size)
            for (b in body) {
                val c = b.toInt().toChar()
                if (c in 'A'..'Z' || c in 'a'..'z' || c in '0'..'9' || c == '+' || c == '/') clean.write(b.toInt())
            }
            var bytes = clean.toByteArray()
            val rem = bytes.size % 4
            if (rem == 1) bytes = bytes.copyOf(bytes.size - 1)
            return try {
                Base64.getDecoder().decode(String(bytes, Charsets.US_ASCII).let { s -> s + "=".repeat((4 - s.length % 4) % 4) })
            } catch (e: IllegalArgumentException) {
                ByteArray(0)
            }
        }
    }
}

/** A header like `text/html; charset="utf-8"`: its main value and its parameters. */
class HeaderValue(val value: String, private val params: Map<String, String>) {
    fun param(name: String): String? = params[name.lowercase()]

    companion object {
        fun parse(header: String): HeaderValue {
            val pieces = splitOutsideQuotes(header, ';')
            val value = pieces.firstOrNull()?.trim().orEmpty()
            val raw = LinkedHashMap<String, String>()
            for (p in pieces.drop(1)) {
                val eq = p.indexOf('=')
                if (eq <= 0) continue
                val k = p.substring(0, eq).trim().lowercase()
                var v = p.substring(eq + 1).trim()
                if (v.length >= 2 && v.startsWith('"') && v.endsWith('"')) v = v.substring(1, v.length - 1).replace("\\\"", "\"").replace("\\\\", "\\")
                raw[k] = v
            }
            return HeaderValue(value, combineRfc2231(raw))
        }

        /** Joins `name*0*=…; name*1*=…` continuations and decodes `name*=utf-8''…` values. */
        private fun combineRfc2231(raw: Map<String, String>): Map<String, String> {
            val out = LinkedHashMap<String, String>()
            val pieces = HashMap<String, MutableList<Triple<Int, Boolean, String>>>()
            for ((k, v) in raw) {
                val m = Regex("""^([^*]+)\*(?:(\d+)\*?)?$""").find(k)
                if (m == null || !k.contains('*')) {
                    out.putIfAbsent(k, v)
                    continue
                }
                val name = m.groupValues[1]
                val index = m.groupValues[2].toIntOrNull() ?: 0
                val encoded = k.endsWith("*")
                pieces.getOrPut(name) { mutableListOf() }.add(Triple(index, encoded, v))
            }
            for ((name, list) in pieces) {
                list.sortBy { it.first }
                var charset: String? = null
                val bytes = ByteArrayOutputStream()
                list.forEachIndexed { i, (_, encoded, v) ->
                    var value = v
                    if (encoded && i == 0) {
                        val parts = v.split('\'', limit = 3)
                        if (parts.size == 3) {
                            charset = parts[0].ifEmpty { null }
                            value = parts[2]
                        }
                    }
                    if (encoded) bytes.write(percentDecode(value)) else bytes.write(value.toByteArray(Charsets.UTF_8))
                }
                out[name] = Charsets2.decode(bytes.toByteArray(), charset ?: "utf-8")
            }
            return out
        }

        private fun percentDecode(s: String): ByteArray {
            val out = ByteArrayOutputStream()
            var i = 0
            while (i < s.length) {
                val c = s[i]
                if (c == '%' && i + 2 < s.length) {
                    val h = s.substring(i + 1, i + 3).toIntOrNull(16)
                    if (h != null) {
                        out.write(h)
                        i += 3
                        continue
                    }
                }
                out.write(c.toString().toByteArray(Charsets.UTF_8))
                i++
            }
            return out.toByteArray()
        }
    }
}

/** Splits on [sep] where it is not inside double quotes or angle brackets. */
internal fun splitOutsideQuotes(s: String, sep: Char): List<String> {
    val out = ArrayList<String>()
    val cur = StringBuilder()
    var quoted = false
    var angle = 0
    var escape = false
    for (c in s) {
        when {
            escape -> { cur.append(c); escape = false }
            c == '\\' && quoted -> { cur.append(c); escape = true }
            c == '"' -> { quoted = !quoted; cur.append(c) }
            c == '<' && !quoted -> { angle++; cur.append(c) }
            c == '>' && !quoted && angle > 0 -> { angle--; cur.append(c) }
            c == sep && !quoted && angle == 0 -> { out.add(cur.toString()); cur.setLength(0) }
            else -> cur.append(c)
        }
    }
    out.add(cur.toString())
    return out
}

object QuotedPrintable {
    fun decode(body: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(body.size)
        var i = 0
        while (i < body.size) {
            val b = body[i]
            if (b == '='.code.toByte()) {
                // Soft line break: "=" at the end of a line.
                var j = i + 1
                while (j < body.size && (body[j] == ' '.code.toByte() || body[j] == '\t'.code.toByte())) j++
                if (j < body.size && body[j] == '\r'.code.toByte() && j + 1 < body.size && body[j + 1] == '\n'.code.toByte()) { i = j + 2; continue }
                if (j < body.size && body[j] == '\n'.code.toByte()) { i = j + 1; continue }
                if (j >= body.size) { i = j; continue }
                if (i + 2 < body.size) {
                    val h = hex(body[i + 1]) * 16 + hex(body[i + 2])
                    if (hex(body[i + 1]) >= 0 && hex(body[i + 2]) >= 0) {
                        out.write(h)
                        i += 3
                        continue
                    }
                }
            }
            out.write(b.toInt())
            i++
        }
        return out.toByteArray()
    }

    private fun hex(b: Byte): Int = when (val c = b.toInt().toChar()) {
        in '0'..'9' -> c - '0'
        in 'A'..'F' -> c - 'A' + 10
        in 'a'..'f' -> c - 'a' + 10
        else -> -1
    }
}

object Charsets2 {
    /**
     * Decodes [bytes] in [charset]. Without a charset, or for plain ASCII, UTF-8 is tried first
     * (many senders write UTF-8 without saying so) and windows-1252 is used when that fails.
     */
    fun decode(bytes: ByteArray, charset: String?): String {
        val name = charset?.trim()?.trim('"')?.lowercase()
        if (name.isNullOrEmpty() || name == "us-ascii" || name == "ascii" || name == "utf-8" || name == "utf8") {
            return strictUtf8(bytes) ?: String(bytes, windows1252())
        }
        val cs = try {
            Charset.forName(
                when (name) {
                    "iso-8859-8-i" -> "iso-8859-8"
                    "ks_c_5601-1987" -> "euc-kr"
                    "gb2312" -> "gbk"
                    "unicode-1-1-utf-7", "utf-7" -> "utf-8"
                    else -> name
                },
            )
        } catch (e: Exception) {
            null
        }
        // Senders that say latin-1 often mean windows-1252.
        if (cs == Charsets.ISO_8859_1) return String(bytes, windows1252())
        return if (cs != null) String(bytes, cs) else strictUtf8(bytes) ?: String(bytes, windows1252())
    }

    private fun strictUtf8(bytes: ByteArray): String? = try {
        Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes)).toString()
    } catch (e: Exception) {
        null
    }

    private fun windows1252(): Charset = try { Charset.forName("windows-1252") } catch (e: Exception) { Charsets.ISO_8859_1 }
}

/** Decodes "encoded words" in headers, like `=?UTF-8?B?SGVsbG8=?=`. */
object Rfc2047 {
    private val WORD = Regex("""=\?([^?\s]+)\?([BbQq])\?([^?]*)\?=""")
    private val BETWEEN = Regex("""(\?=)\s+(=\?)""")

    fun decode(s: String): String {
        if (!s.contains("=?")) return s
        // Whitespace between two encoded words is not part of the text.
        val joined = BETWEEN.replace(s, "$1$2")
        return WORD.replace(joined) { m ->
            val charset = m.groupValues[1].substringBefore('*')
            val text = m.groupValues[3]
            val bytes = if (m.groupValues[2].equals("B", ignoreCase = true)) {
                try {
                    Base64.getDecoder().decode(text.trim().let { t -> t + "=".repeat((4 - t.length % 4) % 4) })
                } catch (e: IllegalArgumentException) {
                    return@replace m.value
                }
            } else {
                QuotedPrintable.decode(text.replace('_', ' ').toByteArray(Charsets.ISO_8859_1))
            }
            Charsets2.decode(bytes, charset)
        }
    }
}
