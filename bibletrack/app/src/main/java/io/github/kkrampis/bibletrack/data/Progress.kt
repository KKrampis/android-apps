package io.github.kkrampis.bibletrack.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Base64
import java.util.BitSet

/** A place in a book: chapter and verse, both counted from 1. */
data class Ref(val chapter: Int, val verse: Int) : Comparable<Ref> {
    override fun compareTo(other: Ref) = compareValuesBy(this, other, Ref::chapter, Ref::verse)
}

/** One reading in the log: a passage of one book, read on [date]. */
data class LogEntry(
    val id: Long,
    val date: LocalDate,
    val bookId: String,
    val from: Ref,
    val to: Ref,
) {
    val book: Book? get() = Bible.book(bookId)

    /** Number of verses in the passage. */
    val verseCount: Int
        get() = book?.let { it.index(to.chapter, to.verse) - it.index(from.chapter, from.verse) + 1 } ?: 0

    /** "Genesis 3", "Genesis 1–3", "Genesis 3:1–15" or "Genesis 1:1–3:24". */
    fun label(): String {
        val b = book ?: return bookId
        return passageLabel(b, from, to)
    }
}

fun passageLabel(b: Book, from: Ref, to: Ref): String {
    val wholeChapters = from.verse == 1 && to.verse == b.versesIn(to.chapter)
    val name = "${b.name} "
    if (b.chapters == 1) {
        return if (wholeChapters) b.name else if (from.verse == to.verse) "${b.name} ${from.verse}" else "${b.name} ${from.verse}–${to.verse}"
    }
    return when {
        wholeChapters && from.chapter == to.chapter -> "$name${from.chapter}"
        wholeChapters -> "$name${from.chapter}–${to.chapter}"
        from.chapter == to.chapter && from.verse == to.verse -> "$name${from.chapter}:${from.verse}"
        from.chapter == to.chapter -> "$name${from.chapter}:${from.verse}–${to.verse}"
        else -> "$name${from.chapter}:${from.verse}–${to.chapter}:${to.verse}"
    }
}

/**
 * Which verses have been read, and the reading log. Plain Kotlin with no Android types,
 * so it can be unit tested; the view model saves it to a JSON file.
 */
class Progress {
    private val read = HashMap<String, BitSet>()
    val log = ArrayList<LogEntry>()
    var includeApocrypha: Boolean = true
    var lastBookId: String? = null
    var lastChapter: Int = 1
    private var nextLogId = 1L

    private fun bits(book: Book) = read.getOrPut(book.id) { BitSet(book.totalVerses) }

    fun isRead(book: Book, chapter: Int, verse: Int): Boolean =
        read[book.id]?.get(book.index(chapter, verse)) == true

    fun readInBook(book: Book): Int = read[book.id]?.cardinality() ?: 0

    fun readInChapter(book: Book, chapter: Int): Int {
        val b = read[book.id] ?: return 0
        val start = book.offsets[chapter - 1]
        return b.get(start, start + book.versesIn(chapter)).cardinality()
    }

    fun chaptersComplete(book: Book): Int = (1..book.chapters).count { readInChapter(book, it) == book.versesIn(it) }

    fun isBookComplete(book: Book) = readInBook(book) == book.totalVerses

    /** Marks or clears every verse from [from] to [to], inclusive. Returns how many verses changed. */
    fun setRange(book: Book, from: Ref, to: Ref, value: Boolean): Int {
        val a = book.index(from.chapter, from.verse)
        val b = book.index(to.chapter, to.verse)
        val bits = bits(book)
        val before = bits.cardinality()
        if (value) bits.set(a, b + 1) else bits.clear(a, b + 1)
        return kotlin.math.abs(bits.cardinality() - before)
    }

    fun setChapter(book: Book, chapter: Int, value: Boolean) =
        setRange(book, Ref(chapter, 1), Ref(chapter, book.versesIn(chapter)), value)

    fun setBook(book: Book, value: Boolean) =
        setRange(book, Ref(1, 1), Ref(book.chapters, book.versesIn(book.chapters)), value)

    fun clearAll() {
        read.clear()
        log.clear()
        lastBookId = null
        lastChapter = 1
    }

    /** The first verse of [book] not yet read, or null when the whole book is read. */
    fun firstUnread(book: Book): Ref? {
        val i = (read[book.id] ?: BitSet()).nextClearBit(0)
        if (i >= book.totalVerses) return null
        val ch = book.offsets.indexOfLast { it <= i }
        return Ref(ch + 1, i - book.offsets[ch] + 1)
    }

    /**
     * Adds a reading to the log. A reading that carries straight on from the last one of the same
     * book on the same day (or overlaps it, within one chapter) is merged into it, so tapping verses
     * one by one makes one entry.
     */
    fun addLog(date: LocalDate, book: Book, from: Ref, to: Ref) {
        val last = log.lastOrNull()
        if (last != null && last.date == date && last.bookId == book.id) {
            val lastEnd = book.index(last.to.chapter, last.to.verse)
            val lastStart = book.index(last.from.chapter, last.from.verse)
            val start = book.index(from.chapter, from.verse)
            val end = book.index(to.chapter, to.verse)
            if (start <= lastEnd + 1 && end >= lastStart - 1) {
                log[log.lastIndex] = last.copy(from = minOf(last.from, from), to = maxOf(last.to, to))
                return
            }
        }
        log.add(LogEntry(nextLogId++, date, book.id, from, to))
    }

    fun removeLog(id: Long) { log.removeAll { it.id == id } }

    /** Total verses and verses read, over the books shown. */
    fun totals(books: List<Book>): Pair<Int, Int> =
        books.sumOf { readInBook(it) } to books.sumOf { it.totalVerses }

    /** Days in a row, ending today or yesterday, with at least one reading in the log. */
    fun streak(today: LocalDate): Int {
        val days = log.map { it.date }.toHashSet()
        var day = if (today in days) today else today.minusDays(1)
        var n = 0
        while (day in days) { n++; day = day.minusDays(1) }
        return n
    }

    fun toJson(): JSONObject {
        val o = JSONObject()
        o.put("version", 1)
        o.put("includeApocrypha", includeApocrypha)
        lastBookId?.let { o.put("last", JSONObject().put("book", it).put("chapter", lastChapter)) }
        val r = JSONObject()
        val enc = Base64.getEncoder()
        for ((id, bits) in read) if (!bits.isEmpty) r.put(id, enc.encodeToString(bits.toByteArray()))
        o.put("read", r)
        val l = JSONArray()
        for (e in log) {
            l.put(
                JSONObject()
                    .put("date", e.date.toString())
                    .put("book", e.bookId)
                    .put("from", "${e.from.chapter}:${e.from.verse}")
                    .put("to", "${e.to.chapter}:${e.to.verse}"),
            )
        }
        o.put("log", l)
        return o
    }

    companion object {
        fun fromJson(o: JSONObject): Progress {
            val p = Progress()
            p.includeApocrypha = o.optBoolean("includeApocrypha", true)
            o.optJSONObject("last")?.let {
                p.lastBookId = it.optString("book").takeIf { id -> Bible.book(id) != null }
                p.lastChapter = it.optInt("chapter", 1)
            }
            val dec = Base64.getDecoder()
            o.optJSONObject("read")?.let { r ->
                for (id in r.keys()) {
                    val book = Bible.book(id) ?: continue
                    val bits = BitSet.valueOf(dec.decode(r.getString(id)))
                    // Drop anything past the end of the book, in case versification ever changes.
                    if (bits.length() > book.totalVerses) bits.clear(book.totalVerses, bits.length())
                    p.read[id] = bits
                }
            }
            o.optJSONArray("log")?.let { l ->
                for (i in 0 until l.length()) {
                    val e = l.getJSONObject(i)
                    val book = Bible.book(e.optString("book")) ?: continue
                    val from = parseRef(e.optString("from")) ?: continue
                    val to = parseRef(e.optString("to")) ?: continue
                    if (!valid(book, from) || !valid(book, to) || to < from) continue
                    val date = runCatching { LocalDate.parse(e.getString("date")) }.getOrNull() ?: continue
                    p.log.add(LogEntry(p.nextLogId++, date, book.id, from, to))
                }
            }
            return p
        }

        private fun parseRef(s: String): Ref? {
            val parts = s.split(':')
            if (parts.size != 2) return null
            val c = parts[0].toIntOrNull() ?: return null
            val v = parts[1].toIntOrNull() ?: return null
            return Ref(c, v)
        }

        fun valid(book: Book, r: Ref) = r.chapter in 1..book.chapters && r.verse in 1..book.versesIn(r.chapter)

        fun today(): LocalDate = LocalDate.ofInstant(Instant.now(), ZoneId.systemDefault())
    }
}
