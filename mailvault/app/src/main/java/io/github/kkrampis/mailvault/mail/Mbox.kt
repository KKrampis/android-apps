package io.github.kkrampis.mailvault.mail

import java.io.ByteArrayOutputStream
import java.io.InputStream

/**
 * One message found in an mbox file.
 *
 * [offset] and [length] point at the raw message in the file (after its "From " separator line),
 * so it can be read again later without scanning the whole file. [bytes] holds the message with
 * mboxrd escaping removed, or only its first [MboxScanner.maxStored] bytes when [truncated].
 */
class MboxMessage(
    val offset: Long,
    val length: Long,
    val separator: String,
    val bytes: ByteArray,
    val truncated: Boolean,
)

/**
 * Streams an mbox file (the format of a Google Takeout Gmail export) one message at a time.
 *
 * Gmail writes each message after a line like `From 1781234567890123456@xxx Fri Feb 18 10:20:30 +0000 2022`
 * and escapes body lines that start with "From " as ">From ". A line counts as a separator when it starts
 * with "From " and either follows a blank line or carries an asctime-style date, so a stray "From " line
 * inside a body does not split a message.
 */
class MboxScanner(
    input: InputStream,
    private val maxStored: Int = 48 shl 20,
) {
    private val lines = LineReader(input)

    /** Bytes read so far, for progress. */
    val position: Long get() = lines.position

    /** Calls [onMessage] for each message in order; stop early by returning false. */
    fun scan(onMessage: (MboxMessage) -> Boolean) {
        var current: Builder? = null
        var prevBlank = true
        while (true) {
            val start = lines.position
            val line = lines.readLine() ?: break
            if (isSeparator(line, prevBlank)) {
                current?.let { if (!onMessage(it.finish(start))) return }
                current = Builder(lines.position, line.decodeLatin1().trimEnd(), maxStored)
                prevBlank = false
                continue
            }
            if (current == null) {
                // Text before the first separator: not an mbox, or a bare message. Treat it as one message.
                current = Builder(start, "", maxStored)
            }
            current.add(line)
            prevBlank = line.isBlankLine()
        }
        current?.let { onMessage(it.finish(lines.position)) }
    }

    private class Builder(val offset: Long, val separator: String, val maxStored: Int) {
        private val out = ByteArrayOutputStream(8192)
        var truncated = false

        fun add(line: Bytes) {
            if (truncated) return
            val skip = fromEscapeLength(line)
            val n = line.length - skip
            if (out.size() + n > maxStored) {
                truncated = true
                return
            }
            out.write(line.data, line.start + skip, n)
        }

        fun finish(end: Long) = MboxMessage(offset, end - offset, separator, out.toByteArray(), truncated)
    }

    companion object {
        private val ASCTIME = Regex("""^From \S+ +[A-Za-z]{3},? +[A-Za-z]{3} +\d{1,2} +\d{1,2}:\d{2}""")

        internal fun isSeparator(line: Bytes, prevBlank: Boolean): Boolean {
            if (!line.startsWith(FROM)) return false
            if (prevBlank) return true
            return ASCTIME.containsMatchIn(line.decodeLatin1())
        }

        /** Removes the mboxrd escaping from a raw message read back from the file. */
        fun unescape(raw: ByteArray): ByteArray {
            val out = ByteArrayOutputStream(raw.size)
            var i = 0
            while (i < raw.size) {
                var end = i
                while (end < raw.size && raw[end] != '\n'.code.toByte()) end++
                if (end < raw.size) end++ // include the newline
                val line = Bytes(raw, i, end - i)
                val skip = fromEscapeLength(line)
                out.write(raw, i + skip, end - i - skip)
                i = end
            }
            return out.toByteArray()
        }

        /** 1 for a line like ">From " or ">>From " (mboxrd escaping), else 0. */
        private fun fromEscapeLength(line: Bytes): Int {
            var i = 0
            while (i < line.length && line[i] == '>'.code.toByte()) i++
            if (i == 0) return 0
            return if (line.startsWith(FROM, i)) 1 else 0
        }

        private val FROM = "From ".toByteArray(Charsets.US_ASCII)
    }
}

/** A slice of a byte array; lines are returned this way to avoid copying. */
class Bytes(val data: ByteArray, val start: Int, val length: Int) {
    operator fun get(i: Int) = data[start + i]

    fun startsWith(prefix: ByteArray, at: Int = 0): Boolean {
        if (length - at < prefix.size) return false
        for (k in prefix.indices) if (data[start + at + k] != prefix[k]) return false
        return true
    }

    fun isBlankLine(): Boolean {
        for (k in 0 until length) {
            val b = data[start + k]
            if (b != '\r'.code.toByte() && b != '\n'.code.toByte() && b != ' '.code.toByte() && b != '\t'.code.toByte()) return false
        }
        return true
    }

    fun decodeLatin1() = String(data, start, length, Charsets.ISO_8859_1)
}

/** Reads lines (newline included) as raw bytes and keeps track of the byte position. */
internal class LineReader(private val input: InputStream) {
    private val buf = ByteArray(1 shl 16)
    private var pos = 0
    private var limit = 0
    private var line = ByteArray(1024)
    var position = 0L
        private set

    fun readLine(): Bytes? {
        var n = 0
        while (true) {
            if (pos >= limit) {
                limit = input.read(buf)
                pos = 0
                if (limit <= 0) {
                    limit = 0
                    return if (n == 0) null else Bytes(line, 0, n)
                }
            }
            var i = pos
            while (i < limit && buf[i] != '\n'.code.toByte()) i++
            val found = i < limit
            val end = if (found) i + 1 else limit
            val count = end - pos
            if (n + count > line.size) line = line.copyOf(maxOf(line.size * 2, n + count))
            System.arraycopy(buf, pos, line, n, count)
            n += count
            position += count
            pos = end
            if (found) return Bytes(line, 0, n)
        }
    }
}
