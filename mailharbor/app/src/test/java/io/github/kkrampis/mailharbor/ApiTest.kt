package io.github.kkrampis.mailharbor

import io.github.kkrampis.mailharbor.calendar.EventDraft
import io.github.kkrampis.mailharbor.data.Mail
import io.github.kkrampis.mailharbor.mail.Address
import io.github.kkrampis.mailharbor.mail.Labels
import io.github.kkrampis.mailharbor.mail.MailRule
import io.github.kkrampis.mailharbor.mail.Mailbox
import io.github.kkrampis.mailharbor.mail.MimeBuilder
import io.github.kkrampis.mailharbor.mail.Outgoing
import io.github.kkrampis.mailharbor.mail.OutgoingFile
import io.github.kkrampis.mailharbor.mail.ThreadSummary
import io.github.kkrampis.mailharbor.net.ApiException
import io.github.kkrampis.mailharbor.net.CalendarApi
import io.github.kkrampis.mailharbor.net.DemoTransport
import io.github.kkrampis.mailharbor.net.GmailApi
import io.github.kkrampis.mailharbor.net.GoogleApi
import io.github.kkrampis.mailharbor.net.HttpResult
import io.github.kkrampis.mailharbor.net.Transport
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.time.LocalDate

/** Runs the app's real Gmail and Calendar code against the demo mailbox. */
class ApiTest {
    private val urls = mutableListOf<String>()
    private val demo = DemoTransport()
    private val api = GoogleApi(Transport { m, u, b, t -> urls += "$m $u"; demo.send(m, u, b, t) })
    private val gmail = GmailApi(api)
    private val calendar = CalendarApi(api)
    private val cache = HashMap<String, ThreadSummary>()
    private val mail = Mail(gmail, cache::get) { cache[it.id] = it }

    @Test fun everyTabShowsItsOwnMail() = runTest {
        val tabs = Mailbox.TABS.associateWith { mail.list(it).rows }
        assertTrue(tabs.values.all { it.isNotEmpty() })
        assertEquals("no conversation is in two tabs", tabs.values.sumOf { it.size }, tabs.values.flatten().map { it.id }.toSet().size)
        for ((tab, rows) in tabs) assertTrue(rows.all { tab.stillShows(it.labels) })
        assertEquals(mail.list(Mailbox.ALL_INBOX).rows.size, tabs.values.sumOf { it.size })
        assertTrue(mail.list(Mailbox.PRIMARY, "is:unread").rows.all { it.unread })
        assertEquals(1, mail.list(Mailbox.SPAM).rows.size)
    }

    @Test fun unchangedConversationsComeFromTheCache() = runTest {
        mail.list(Mailbox.PRIMARY)
        urls.clear()
        mail.list(Mailbox.PRIMARY)
        assertEquals("only the list itself is asked for", 1, urls.size)
    }

    @Test fun pagesFollowOn() = runTest {
        val first = mail.list(Mailbox.ALL_INBOX, max = 5)
        val second = mail.list(Mailbox.ALL_INBOX, max = 5, pageToken = first.next)
        assertEquals(10, (first.rows + second.rows).map { it.id }.toSet().size)
    }

    @Test fun movingArchivingAndTrashing() = runTest {
        val t = mail.list(Mailbox.PROMOTIONS).rows.first()
        gmail.modify(t.id, listOf(Labels.PERSONAL), Labels.CATEGORIES - Labels.PERSONAL)
        assertTrue(mail.list(Mailbox.PRIMARY).rows.any { it.id == t.id })
        gmail.trash(t.id)
        assertTrue(mail.list(Mailbox.TRASH).rows.any { it.id == t.id })
        assertTrue(mail.list(Mailbox.PRIMARY).rows.none { it.id == t.id })
        gmail.untrash(t.id)
        assertTrue(mail.list(Mailbox.TRASH).rows.isEmpty())
    }

    @Test fun draftIsSavedChangedAndSentOnce() = runTest {
        fun mime(s: String) = MimeBuilder.build(Outgoing(listOf(Address("Bo", "bo@example.com")), subject = s, body = "Hello", files = listOf(OutgoingFile("a.txt", "text/plain", "file text".toByteArray()))))
        val id = gmail.saveDraft(null, mime("One"), null)
        assertEquals(id, gmail.saveDraft(id, mime("Two"), null))
        val row = mail.list(Mailbox.DRAFTS).rows.single()
        assertEquals("Two", row.subject)
        val m = gmail.draft(id).message
        assertEquals(id, gmail.draftForMessage(m.id))
        assertEquals("Hello", m.text)
        assertEquals("file text", String(gmail.attachment(m.id, m.attachments.single().attachmentId!!)))
        gmail.sendDraft(id)
        assertTrue(mail.list(Mailbox.DRAFTS).rows.isEmpty())
        assertEquals("Two", mail.list(Mailbox.SENT).rows.first().subject)
        try { gmail.sendDraft(id); fail("sent twice") } catch (e: ApiException) { assertEquals(404, e.code) }
    }

    @Test fun rulesAreKeptOnGoogle() = runTest {
        val made = gmail.createRule(MailRule(null, from = "news@trailhead.example", addLabels = listOf(Labels.UPDATES)))
        assertEquals(listOf(made), gmail.rules())
        assertEquals(3, gmail.messageIds(made.asQuery(), 100).size)
        gmail.deleteRule(made.id!!)
        assertTrue(gmail.rules().isEmpty())
    }

    @Test fun answeringAnInvitationAndKeepingEvents() = runTest {
        val e = calendar.byUid("sample-ride@example.com")!!
        assertEquals("needsAction", e.myStatus)
        assertEquals("accepted", calendar.respond(e, "accepted").myStatus)
        assertEquals("the other guest keeps their answer", "accepted", calendar.byUid(e.uid)!!.guests.first { !it.self }.status)
        assertNull(calendar.byUid("nothing"))

        val mine = calendar.calendars().first { it.primary }
        val day = LocalDate.now().plusDays(20)
        calendar.save(EventDraft(calendarId = mine.id, title = "New", startDate = day))
        val made = calendar.events(mine, day, day).single()
        calendar.save(EventDraft.from(made).copy(title = "Renamed", allDay = true))
        val renamed = calendar.events(mine, day, day).single()
        assertTrue(renamed.title == "Renamed" && renamed.allDay)
        calendar.delete(renamed)
        assertTrue(calendar.events(mine, day, day).isEmpty())
    }

    private fun answering(vararg results: HttpResult): Pair<GoogleApi, () -> Int> {
        var n = 0
        return GoogleApi(Transport { _, _, _, _ -> results[minOf(n++, results.size - 1)] }, pause = {}) to { n }
    }

    @Test fun retriesOnlyWhatIsSafe() = runTest {
        val slow = HttpResult(429, """{"error":{"code":429,"message":"slow"}}""")
        val broken = HttpResult(503, "")
        val (a, na) = answering(slow, slow, HttpResult(200, "{}"))
        a.call("POST", "x"); assertEquals(3, na())
        val (b, nb) = answering(broken, HttpResult(200, "{}"))
        b.call("GET", "x"); assertEquals(2, nb())
        val (c, nc) = answering(broken, HttpResult(200, "{}"))
        try { c.call("POST", "x"); fail() } catch (e: ApiException) { assertEquals(1, nc()) }
    }

    @Test fun setupMistakesAreExplained() {
        val off = GoogleApi.parseError(HttpResult(403, """{"error":{"code":403,"message":"Gmail API has not been used in project 1 before or it is disabled.","errors":[{"reason":"accessNotConfigured"}]}}"""))
        assertTrue(off.message!!.startsWith("The Gmail API is not turned on"))
        val scope = GoogleApi.parseError(HttpResult(403, """{"error":{"code":403,"message":"Request had insufficient authentication scopes.","details":[{"reason":"ACCESS_TOKEN_SCOPE_INSUFFICIENT"}]}}"""))
        assertTrue(scope.message!!.contains("tick every box"))
        assertFalse(GoogleApi.parseError(HttpResult(500, "<html>")).message!!.contains("html"))
    }
}
