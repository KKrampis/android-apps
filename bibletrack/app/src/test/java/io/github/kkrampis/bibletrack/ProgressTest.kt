package io.github.kkrampis.bibletrack

import io.github.kkrampis.bibletrack.data.Bible
import io.github.kkrampis.bibletrack.data.Progress
import io.github.kkrampis.bibletrack.data.Ref
import io.github.kkrampis.bibletrack.data.Section
import io.github.kkrampis.bibletrack.data.passageLabel
import io.github.kkrampis.bibletrack.ui.bookSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ProgressTest {
    private val gen = Bible.book("Gen")!!
    private val jude = Bible.book("Jude")!!

    @Test
    fun canonSizes() {
        val ot = Bible.books(Section.OLD)
        val nt = Bible.books(Section.NEW)
        assertEquals(39, ot.size)
        assertEquals(27, nt.size)
        assertEquals(17, Bible.books(Section.APOCRYPHA).size)
        // The KJV has 1,189 chapters and 31,102 verses.
        assertEquals(1189, (ot + nt).sumOf { it.chapters })
        assertEquals(31102, (ot + nt).sumOf { it.totalVerses })
        assertEquals(150, Bible.book("Ps")!!.chapters)
        assertEquals(176, Bible.book("Ps")!!.versesIn(119))
        assertEquals(Bible.books.size, Bible.books.map { it.id }.toSet().size)
    }

    @Test
    fun markRangesAndCount() {
        val p = Progress()
        assertEquals(31 + 25, p.setRange(gen, Ref(1, 1), Ref(2, 25), true))
        assertEquals(2, p.chaptersComplete(gen))
        assertTrue(p.isRead(gen, 2, 25))
        assertFalse(p.isRead(gen, 3, 1))
        assertEquals(Ref(3, 1), p.firstUnread(gen))
        p.setRange(gen, Ref(2, 10), Ref(2, 10), false)
        assertEquals(24, p.readInChapter(gen, 2))
        assertEquals(Ref(2, 10), p.firstUnread(gen))
        p.setBook(jude, true)
        assertTrue(p.isBookComplete(jude))
        assertNull(p.firstUnread(jude))
    }

    @Test
    fun logMergesContinuingReadings() {
        val p = Progress()
        val d = LocalDate.of(2026, 1, 5)
        p.addLog(d, gen, Ref(1, 1), Ref(1, 1))
        p.addLog(d, gen, Ref(1, 2), Ref(1, 2))
        p.addLog(d, gen, Ref(1, 3), Ref(1, 31))
        p.addLog(d, gen, Ref(2, 1), Ref(2, 25))
        assertEquals(1, p.log.size)
        assertEquals("Genesis 1–2", p.log[0].label())
        assertEquals(56, p.log[0].verseCount)
        p.addLog(d, gen, Ref(10, 1), Ref(10, 5))
        p.addLog(d.plusDays(1), gen, Ref(10, 6), Ref(10, 7))
        assertEquals(3, p.log.size)
    }

    @Test
    fun streak() {
        val p = Progress()
        val today = LocalDate.of(2026, 3, 10)
        assertEquals(0, p.streak(today))
        p.addLog(today.minusDays(2), gen, Ref(1, 1), Ref(1, 1))
        p.addLog(today.minusDays(1), jude, Ref(1, 1), Ref(1, 1))
        assertEquals(2, p.streak(today))
        p.addLog(today, gen, Ref(5, 1), Ref(5, 1))
        assertEquals(3, p.streak(today))
        assertEquals(0, p.streak(today.plusDays(2)))
    }

    @Test
    fun labels() {
        assertEquals("Genesis 3", passageLabel(gen, Ref(3, 1), Ref(3, 24)))
        assertEquals("Genesis 3:1–15", passageLabel(gen, Ref(3, 1), Ref(3, 15)))
        assertEquals("Genesis 3:4", passageLabel(gen, Ref(3, 4), Ref(3, 4)))
        assertEquals("Genesis 1:5–3:24", passageLabel(gen, Ref(1, 5), Ref(3, 24)))
        assertEquals("Jude", passageLabel(jude, Ref(1, 1), Ref(1, 25)))
        assertEquals("Jude 3–8", passageLabel(jude, Ref(1, 3), Ref(1, 8)))
    }

    @Test
    fun jsonRoundTrip() {
        val p = Progress()
        p.includeApocrypha = false
        p.setRange(gen, Ref(1, 1), Ref(4, 3), true)
        val tob = Bible.book("Tob")!!
        p.setChapter(tob, 3, true)
        p.addLog(LocalDate.of(2026, 2, 1), gen, Ref(1, 1), Ref(4, 3))
        p.lastBookId = "Gen"
        p.lastChapter = 4
        val q = Progress.fromJson(org.json.JSONObject(p.toJson().toString()))
        assertFalse(q.includeApocrypha)
        assertEquals(p.readInBook(gen), q.readInBook(gen))
        assertEquals(tob.versesIn(3), q.readInBook(tob))
        assertTrue(q.isRead(gen, 4, 3))
        assertFalse(q.isRead(gen, 4, 4))
        assertEquals(1, q.log.size)
        assertEquals("Genesis 1:1–4:3", q.log[0].label())
        assertEquals("Gen", q.lastBookId)
        assertEquals(4, q.lastChapter)
    }

    @Test
    fun bookSummaryHasPercentage() {
        // Opening a book used to crash: the "%" of the percentage was passed to String.format.
        assertEquals("0 of 50 chapters · 0 of 1,533 verses · 0%", bookSummary(0, 50, 0, 1533))
        assertEquals("50 of 50 chapters · 1,533 of 1,533 verses · 100%", bookSummary(50, 50, 1533, 1533))
        assertEquals("1 of 1 chapters · 12 of 25 verses · 48%", bookSummary(1, 1, 12, 25))
    }
}
