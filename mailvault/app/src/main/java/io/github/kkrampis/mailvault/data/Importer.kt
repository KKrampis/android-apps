package io.github.kkrampis.mailvault.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import io.github.kkrampis.mailvault.mail.MboxScanner
import io.github.kkrampis.mailvault.mail.ParsedMail
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.util.zip.GZIPInputStream
import java.util.zip.ZipInputStream

data class ImportState(
    val fileName: String,
    val step: String,
    val messages: Int,
    /** 0..1, or null when the size is unknown. */
    val fraction: Float?,
    val running: Boolean,
    val error: String? = null,
)

/** Shared between the import service and the screens. */
object ImportProgress {
    private val _state = MutableStateFlow<ImportState?>(null)
    val state: StateFlow<ImportState?> = _state

    /** Goes up each time messages are added or removed, so lists reload. */
    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version

    @Volatile var cancelled = false

    internal fun set(s: ImportState?) { _state.value = s }
    fun clear() { if (_state.value?.running != true) _state.value = null }
    fun changed() { _version.value++ }
}

/**
 * Reads a Google Takeout Gmail export into the index.
 *
 * Takeout gives Gmail as one or more `.mbox` files ("All mail Including Spam and Trash.mbox"),
 * packed in a `.zip` or `.tgz` download. A bare `.mbox` is indexed where it is and read from there
 * later. From a `.zip` or `.tgz`, each `.mbox` is copied into the app's storage while it is indexed,
 * because emails can't be read back from the middle of a compressed archive quickly.
 */
class Importer(private val context: Context) {
    private val db = MailDb.get(context)
    private val resolver = context.contentResolver

    fun import(uri: Uri) {
        val name = displayName(uri)
        val size = fileSize(uri)
        ImportProgress.cancelled = false
        report(name, "Opening…", 0, 0f)
        try {
            when (detect(uri)) {
                Kind.Zip -> importZip(uri, name, size)
                Kind.Gzip -> importTgz(uri, name, size)
                Kind.Mbox -> importMbox(uri, name, size)
            }
        } catch (e: Exception) {
            ImportProgress.set(ImportState(name, "Import failed", 0, null, running = false, error = e.message ?: e.javaClass.simpleName))
            ImportProgress.changed()
        }
    }

    /** Indexes a source again from scratch, for one that was stopped partway. */
    fun reindex(source: Source) {
        ImportProgress.cancelled = false
        db.deleteSource(source.id)
        ImportProgress.changed()
        try {
            if (source.uri.startsWith("file://")) {
                val file = File(Uri.parse(source.uri).path!!)
                val id = db.addSource(source.uri, source.name, file.length())
                indexStream(id, source.name, FileInputStream(file), file.length()) { it }
            } else {
                importMbox(Uri.parse(source.uri), source.name, source.size)
            }
        } catch (e: Exception) {
            ImportProgress.set(ImportState(source.name, "Import failed", 0, null, running = false, error = e.message ?: e.javaClass.simpleName))
            ImportProgress.changed()
        }
    }

    private enum class Kind { Zip, Gzip, Mbox }

    private fun detect(uri: Uri): Kind {
        val head = ByteArray(4)
        val n = (resolver.openInputStream(uri) ?: throw IOException("Can't open the file")).use { readFully(it, head) }
        return when {
            n >= 4 && head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte() && head[2] == 3.toByte() && head[3] == 4.toByte() -> Kind.Zip
            n >= 2 && head[0] == 0x1f.toByte() && head[1] == 0x8b.toByte() -> Kind.Gzip
            else -> Kind.Mbox
        }
    }

    private fun importMbox(uri: Uri, name: String, size: Long) {
        try {
            resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (e: SecurityException) {
            // Not every provider grants lasting access; reading works for as long as it lasts.
        }
        val id = db.addSource(uri.toString(), name, size)
        val input = resolver.openInputStream(uri) ?: throw IOException("Can't open $name")
        indexStream(id, name, input, size) { it }
    }

    private fun importZip(uri: Uri, archiveName: String, archiveSize: Long) {
        val counting = CountingInputStream(BufferedInputStream(resolver.openInputStream(uri) ?: throw IOException("Can't open $archiveName"), 1 shl 16))
        var found = 0
        ZipInputStream(counting).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.isDirectory || !entry.name.endsWith(".mbox", ignoreCase = true)) continue
                found++
                extractAndIndex(entry.name, NonClosing(zip), archiveSize) { counting.count }
                if (ImportProgress.cancelled) break
            }
        }
        if (found == 0) noMbox(archiveName)
    }

    private fun importTgz(uri: Uri, archiveName: String, archiveSize: Long) {
        val counting = CountingInputStream(BufferedInputStream(resolver.openInputStream(uri) ?: throw IOException("Can't open $archiveName"), 1 shl 16))
        var found = 0
        val gz = GZIPInputStream(counting, 1 shl 16)
        gz.use {
            val tar = TarReader(gz)
            while (true) {
                val entry = tar.next() ?: break
                if (!entry.isFile || !entry.name.endsWith(".mbox", ignoreCase = true)) continue
                found++
                extractAndIndex(entry.name, entry.stream, archiveSize) { counting.count }
                if (ImportProgress.cancelled) break
            }
        }
        if (found == 0) noMbox(archiveName)
    }

    private fun noMbox(archiveName: String) {
        ImportProgress.set(
            ImportState(
                archiveName, "No .mbox file in this archive", 0, null, running = false,
                error = "This archive has no Gmail .mbox file. In Takeout, Gmail comes as Takeout/Mail/*.mbox; " +
                    "if your export was split into several archives, open the one that holds the Mail folder.",
            ),
        )
    }

    private fun extractAndIndex(entryName: String, data: InputStream, archiveSize: Long, archiveRead: () -> Long) {
        val name = entryName.substringAfterLast('/')
        val dir = File(context.getExternalFilesDir(null) ?: context.filesDir, "mbox").apply { mkdirs() }
        var file = File(dir, name.replace(Regex("""[^\w .()\-]"""), "_"))
        var n = 2
        while (file.exists()) file = File(dir, name.removeSuffix(".mbox") + " ($n).mbox").also { n++ }
        val id = db.addSource(Uri.fromFile(file).toString(), name, 0)
        val out = FileOutputStream(file)
        try {
            // Copy to the file and index in the same pass.
            indexStream(id, name, TeeInputStream(data, out), archiveSize) { archiveRead() }
        } finally {
            out.close()
        }
        db.writableDatabase.execSQL("UPDATE sources SET size = ? WHERE id = ?", arrayOf<Any>(file.length(), id))
    }

    /**
     * Scans one mbox stream and adds every message to the index.
     * [progressBytes] maps bytes read from the mbox to bytes read from the file the user picked.
     */
    private fun indexStream(sourceId: Long, name: String, input: InputStream, totalSize: Long, progressBytes: (Long) -> Long) {
        var count = 0
        var lastReport = 0L
        val batch = ArrayList<MailDb.NewMessage>(BATCH)
        input.use { stream ->
            val scanner = MboxScanner(stream)
            scanner.scan { m ->
                batch += toRow(m.offset, m.length, m.bytes, m.separator)
                count++
                if (batch.size >= BATCH) {
                    db.insertBatch(sourceId, batch)
                    batch.clear()
                }
                val now = System.currentTimeMillis()
                if (now - lastReport > 300) {
                    lastReport = now
                    val read = progressBytes(scanner.position)
                    report(name, "Indexing", count, if (totalSize > 0) (read.toFloat() / totalSize).coerceIn(0f, 1f) else null)
                }
                !ImportProgress.cancelled
            }
        }
        if (batch.isNotEmpty()) db.insertBatch(sourceId, batch)
        val complete = !ImportProgress.cancelled
        db.finishSource(sourceId, count, complete)
        ImportProgress.changed()
        ImportProgress.set(
            ImportState(name, if (complete) "Done" else "Stopped", count, if (complete) 1f else null, running = false),
        )
    }

    private fun toRow(offset: Long, length: Long, bytes: ByteArray, separator: String): MailDb.NewMessage = try {
        val mail = ParsedMail.parse(bytes)
        val body = mail.searchText()
        val from = mail.from.firstOrNull()
        MailDb.NewMessage(
            offset = offset, length = length, date = mail.dateMillis(separator),
            fromName = from?.name.orEmpty(), fromEmail = from?.email.orEmpty(),
            to = mail.to.joinToString(", ") { it.display },
            people = (mail.from + mail.to + mail.cc + mail.bcc).joinToString(" ") { "${it.name} ${it.email}" },
            subject = mail.subject, snippet = body.replace(Regex("""\s+"""), " ").take(SNIPPET),
            body = (body.take(MAX_BODY) + " " + mail.attachments.joinToString(" ") { it.name }),
            labels = mail.labels, threadId = mail.threadId, messageId = mail.messageId,
            hasAttachments = mail.attachments.any { !it.inline },
        )
    } catch (e: Exception) {
        // Keep the message even when it can't be parsed, so it still shows up and can be exported.
        MailDb.NewMessage(
            offset, length, 0, "", "", "", "", "(could not read this message)", "", "",
            emptyList(), null, null, false,
        )
    }

    private fun report(name: String, step: String, messages: Int, fraction: Float?) {
        ImportProgress.set(ImportState(name, step, messages, fraction, running = true))
    }

    private fun displayName(uri: Uri): String = try {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    } catch (e: Exception) {
        null
    } ?: uri.lastPathSegment?.substringAfterLast('/') ?: "mailbox.mbox"

    private fun fileSize(uri: Uri): Long = try {
        resolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else null
        }
    } catch (e: Exception) {
        null
    } ?: -1L

    companion object {
        private const val BATCH = 200
        private const val MAX_BODY = 20_000
        private const val SNIPPET = 200
    }
}

/** Reads emails back from the mbox files by offset. */
object MailReader {
    /** Biggest single email the reader will load (Gmail's own limit is about 25 MB of attachments). */
    private const val MAX_MESSAGE = 150L shl 20

    fun readRaw(context: Context, loc: MessageLocation): ByteArray {
        if (loc.length > MAX_MESSAGE) throw IOException("This email is too large to open (${loc.length shr 20} MB)")
        val buf = ByteArray(loc.length.toInt())
        if (loc.uri.startsWith("file://")) {
            RandomAccessFile(Uri.parse(loc.uri).path!!, "r").use { f ->
                f.seek(loc.offset)
                f.readFully(buf)
            }
        } else {
            val pfd = context.contentResolver.openFileDescriptor(Uri.parse(loc.uri), "r")
                ?: throw IOException("The mbox file can't be opened. Was it moved or deleted?")
            pfd.use {
                FileInputStream(it.fileDescriptor).use { input ->
                    val channel = input.channel
                    channel.position(loc.offset)
                    var read = 0
                    while (read < buf.size) {
                        val n = input.read(buf, read, buf.size - read)
                        if (n < 0) break
                        read += n
                    }
                    if (read < buf.size) throw IOException("The mbox file is shorter than when it was imported. Import it again.")
                }
            }
        }
        return MboxScanner.unescape(buf)
    }

    fun parse(context: Context, loc: MessageLocation): ParsedMail = ParsedMail.parse(readRaw(context, loc))
}

private fun readFully(input: InputStream, buf: ByteArray): Int {
    var n = 0
    while (n < buf.size) {
        val r = input.read(buf, n, buf.size - n)
        if (r < 0) break
        n += r
    }
    return n
}

private class CountingInputStream(input: InputStream) : FilterInputStream(input) {
    @Volatile var count = 0L
        private set

    override fun read(): Int = super.read().also { if (it >= 0) count++ }
    override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also { if (it > 0) count += it }
    override fun skip(n: Long): Long = super.skip(n).also { count += it }
}

/** Copies everything read to [out]. */
private class TeeInputStream(input: InputStream, private val out: OutputStream) : FilterInputStream(input) {
    override fun read(): Int = super.read().also { if (it >= 0) out.write(it) }
    override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also { if (it > 0) out.write(b, off, it) }
    override fun skip(n: Long): Long {
        val buf = ByteArray(8192)
        var left = n
        while (left > 0) {
            val r = read(buf, 0, minOf(buf.size.toLong(), left).toInt())
            if (r < 0) break
            left -= r
        }
        return n - left
    }
}

/** Keeps the scanner from closing the archive when one entry is done. */
private class NonClosing(input: InputStream) : FilterInputStream(input) {
    override fun close() = Unit
}

/** A small reader for .tar streams (ustar, GNU long names and pax paths). */
internal class TarReader(private val input: InputStream) {
    class Entry(val name: String, val isFile: Boolean, val stream: InputStream)

    private var current: BoundedStream? = null

    fun next(): Entry? {
        current?.drain()
        var longName: String? = null
        val header = ByteArray(512)
        while (true) {
            if (readFully(input, header) < 512) return null
            if (header.all { it == 0.toByte() }) return null
            val size = octal(header, 124, 12)
            val type = header[156].toInt().toChar()
            val padded = (size + 511) / 512 * 512
            when (type) {
                'L' -> {
                    longName = String(readBytes(size.toInt()), Charsets.UTF_8).trimEnd('\u0000')
                    skip(padded - size)
                    continue
                }
                'x' -> {
                    val pax = String(readBytes(size.toInt()), Charsets.UTF_8)
                    Regex("""\d+ path=([^\n]*)\n""").find(pax)?.let { longName = it.groupValues[1] }
                    skip(padded - size)
                    continue
                }
                'g' -> {
                    skip(padded)
                    continue
                }
            }
            val name = longName ?: run {
                val prefix = cString(header, 345, 155)
                val base = cString(header, 0, 100)
                if (prefix.isNotEmpty()) "$prefix/$base" else base
            }
            val stream = BoundedStream(input, size, padded - size)
            current = stream
            return Entry(name, type == '0' || type == '\u0000' || type == '7', stream)
        }
    }

    private fun readBytes(n: Int): ByteArray = ByteArray(n).also { readFully(input, it) }

    private fun skip(n: Long) {
        var left = n
        val buf = ByteArray(8192)
        while (left > 0) {
            val r = input.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
            if (r < 0) break
            left -= r
        }
    }

    private fun cString(b: ByteArray, off: Int, len: Int): String {
        var end = off
        while (end < off + len && b[end] != 0.toByte()) end++
        return String(b, off, end - off, Charsets.UTF_8)
    }

    private fun octal(b: ByteArray, off: Int, len: Int): Long {
        // Base-256 for sizes of 8 GB and more.
        if (b[off].toInt() and 0x80 != 0) {
            var v = 0L
            for (i in off + 1 until off + len) v = (v shl 8) or (b[i].toLong() and 0xff)
            return v
        }
        return cString(b, off, len).trim().ifEmpty { "0" }.toLong(8)
    }

    private class BoundedStream(private val input: InputStream, private var left: Long, private val padding: Long) : InputStream() {
        override fun read(): Int {
            if (left <= 0) return -1
            return input.read().also { if (it >= 0) left-- }
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (left <= 0) return -1
            val r = input.read(b, off, minOf(len.toLong(), left).toInt())
            if (r > 0) left -= r
            return r
        }

        override fun close() = Unit

        fun drain() {
            val buf = ByteArray(8192)
            while (read(buf, 0, buf.size) > 0) Unit
            var p = padding
            while (p > 0) {
                val r = input.read(buf, 0, minOf(buf.size.toLong(), p).toInt())
                if (r < 0) break
                p -= r
            }
        }
    }
}
