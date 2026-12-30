package io.github.kkrampis.mailharbor

import io.github.kkrampis.mailharbor.mail.Address
import io.github.kkrampis.mailharbor.mail.Addresses
import io.github.kkrampis.mailharbor.mail.GmailParser
import io.github.kkrampis.mailharbor.mail.Html
import io.github.kkrampis.mailharbor.mail.Labels
import io.github.kkrampis.mailharbor.mail.MailRule
import io.github.kkrampis.mailharbor.mail.Mailbox
import io.github.kkrampis.mailharbor.mail.MimeBuilder
import io.github.kkrampis.mailharbor.mail.Outgoing
import io.github.kkrampis.mailharbor.mail.OutgoingFile
import io.github.kkrampis.mailharbor.mail.Reply
import io.github.kkrampis.mailharbor.mail.ThreadSummary
import io.github.kkrampis.mailharbor.mail.Unsubscribe
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class MailTest {
    private fun b64(s: String, charset: java.nio.charset.Charset = Charsets.UTF_8) = Base64.getUrlEncoder().withoutPadding().encodeToString(s.toByteArray(charset))

    @Test fun addressesWithCommasQuotesAndEncodedNames() {
        val a = Addresses.parse("\"Lind, Maya\" <maya@example.com>, plain@example.com, =?UTF-8?B?zprPjs+Dz4TOsc+C?= <k@example.com>, =?iso-8859-1?Q?Andr=E9_B?= <a@example.com>")
        assertEquals(listOf("Lind, Maya", "", "Κώστας", "André B"), a.map { it.name })
        assertEquals(listOf("maya@example.com", "plain@example.com", "k@example.com", "a@example.com"), a.map { it.email })
        assertTrue(Addresses.parse("").isEmpty())
        assertEquals("costs \$5 \\ each", Addresses.decodeWords("=?utf-8?Q?costs_\$5_=5C_each?="))
        assertFalse(Addresses.isValid("nobody"))
    }

    @Test fun messageWithHtmlInlineImageAndAttachment() {
        val m = GmailParser.message(JSONObject("""
            {"id":"m1","threadId":"t1","labelIds":["INBOX","UNREAD"],"internalDate":"1700000000000","snippet":"Hi &amp; bye",
             "payload":{"mimeType":"multipart/mixed","headers":[{"name":"From","value":"A <a@x.org>"},{"name":"Subject","value":"Hey"}],"parts":[
               {"mimeType":"multipart/related","parts":[
                 {"mimeType":"multipart/alternative","parts":[
                   {"mimeType":"text/plain","filename":"","body":{"data":"${b64("plain ü")}"}},
                   {"mimeType":"text/html","filename":"","body":{"data":"${b64("<p>html</p>")}"}}]},
                 {"mimeType":"image/png","filename":"logo.png","headers":[{"name":"Content-ID","value":"<logo1>"},{"name":"Content-Disposition","value":"inline"}],"body":{"attachmentId":"x","size":10}}]},
               {"mimeType":"application/pdf","filename":"bill.pdf","headers":[{"name":"Content-Disposition","value":"attachment"}],"body":{"attachmentId":"y","size":20}}]}}
        """))
        assertEquals("plain ü", m.text)
        assertEquals("<p>html</p>", m.html)
        assertEquals("Hi & bye", m.snippet)
        assertEquals(listOf("logo.png" to true, "bill.pdf" to false), m.attachments.map { it.name to it.isInline })
        assertEquals("logo1", m.attachments[0].contentId)
    }

    @Test fun oldCharsetsAreRead() {
        val m = GmailParser.message(JSONObject("""{"id":"m","payload":{"mimeType":"text/plain","headers":[{"name":"Content-Type","value":"text/plain; charset=ISO-8859-7"}],"body":{"data":"${b64("Καλημέρα", charset("ISO-8859-7"))}"}}}"""))
        assertEquals("Καλημέρα", m.text)
    }

    @Test fun summarySurvivesTheCache() {
        val s = GmailParser.summary(JSONObject("""
            {"id":"t","historyId":"9","messages":[
              {"id":"1","labelIds":["INBOX"],"internalDate":"1","payload":{"mimeType":"multipart/mixed","headers":[{"name":"From","value":"A <a@x.org>"},{"name":"Subject","value":"S"}]}},
              {"id":"2","labelIds":["TRASH"],"internalDate":"2","payload":{"headers":[{"name":"From","value":"B <b@x.org>"}]}},
              {"id":"3","labelIds":["INBOX","UNREAD"],"internalDate":"3","snippet":"it&#39;s","payload":{"headers":[{"name":"From","value":"C <c@x.org>"},{"name":"List-Unsubscribe","value":"<https://x.org/u>"},{"name":"List-Unsubscribe-Post","value":"List-Unsubscribe=One-Click"}]}}]}
        """))
        assertEquals(2, s.count)
        assertEquals("S", s.subject)
        assertEquals("it's", s.snippet)
        assertEquals("C", s.from.name)
        assertTrue(s.unread && s.hasAttachment && s.unsubscribePost)
        assertFalse("one trashed reply does not trash the conversation", Labels.TRASH in s.labels)
        assertEquals(s, ThreadSummary.fromJson(s.toJson()))
    }

    @Test fun mimeIsAsciiAndReadsBack() {
        var n = 0
        val raw = String(MimeBuilder.build(
            Outgoing(
                to = listOf(Address("Κώστας", "k@example.com"), Address("Lind, \"M\"", "m@example.com")),
                subject = "Καλημέρα κόσμε, this is a long subject line that needs folding 🚲🚲🚲", body = "Hi <there>\nline 2", quotedText = "> old", quotedHtml = "<blockquote>old</blockquote>",
                inReplyTo = "<2@x>", references = "<1@x>", files = listOf(OutgoingFile("naïve \"file\".txt", "text/plain", "data".toByteArray())),
            ),
        ) { "b${n++}" }, Charsets.UTF_8)
        assertTrue(raw.all { it.code < 128 })
        assertTrue(raw.lines().all { it.length <= 200 })
        val headers = raw.substringBefore("\r\n\r\n").replace("\r\n ", " ").split("\r\n").associate { it.substringBefore(": ") to it.substringAfter(": ") }
        assertEquals("Καλημέρα κόσμε, this is a long subject line that needs folding 🚲🚲🚲", Addresses.decodeWords(headers["Subject"]!!))
        assertEquals(listOf("Κώστας", "Lind, \"M\""), Addresses.parse(headers["To"]).map { it.name })
        assertEquals("<1@x> <2@x>", headers["References"])
        val parts = Regex("base64\r\n\r\n(.*?)\r\n--", RegexOption.DOT_MATCHES_ALL).findAll(raw).map { String(Base64.getMimeDecoder().decode(it.groupValues[1])) }.toList()
        assertEquals("Hi <there>\nline 2\n\n> old", parts[0])
        assertTrue(parts[1].contains("Hi &lt;there&gt;<br>") && parts[1].endsWith("<blockquote>old</blockquote>"))
        assertEquals("data", parts[2])
    }

    @Test fun headersCannotBeInjected() {
        val raw = String(MimeBuilder.build(Outgoing(to = listOf(Address("x\r\nBcc: evil@example.com", "a@b.co\r\nBcc: evil@example.com")), subject = "a\r\nBcc: evil@example.com")))
        assertTrue(raw.lines().none { it.startsWith("Bcc") })
    }

    private fun message(from: String, to: String, cc: String = "", subject: String = "Plan", replyTo: String? = null) = GmailParser.message(JSONObject()
        .put("id", "m").put("threadId", "t").put("internalDate", "0")
        .put("payload", JSONObject().put("mimeType", "text/plain").put("body", JSONObject().put("data", b64("hello\n> older")))
            .put("headers", org.json.JSONArray(listOfNotNull("From" to from, "To" to to, "Cc" to cc, "Subject" to subject, "Message-ID" to "<9@x>", replyTo?.let { "Reply-To" to it }).map { JSONObject().put("name", it.first).put("value", it.second) }))))

    @Test fun replies() {
        val m = message("Ann <ann@x.org>", "me@x.org, Bob <bob@x.org>", "Cat <cat@x.org>, me@x.org")
        val one = Reply.compose(m, Reply.Kind.REPLY, "me@x.org")
        assertEquals(listOf("ann@x.org"), one.to.map { it.email })
        assertTrue(one.cc.isEmpty())
        assertEquals("Re: Plan", one.subject)
        assertEquals("<9@x>", one.inReplyTo)
        assertTrue(one.quotedText!!.endsWith("> hello\n>> older"))
        val all = Reply.compose(m, Reply.Kind.REPLY_ALL, "ME@x.org")
        assertEquals(listOf("ann@x.org", "bob@x.org"), all.to.map { it.email })
        assertEquals(listOf("cat@x.org"), all.cc.map { it.email })
        val mine = Reply.compose(message("me@x.org", "bob@x.org", subject = "RE: Plan"), Reply.Kind.REPLY, "me@x.org")
        assertEquals("answering my own mail goes to the other person", listOf("bob@x.org"), mine.to.map { it.email })
        assertEquals("RE: Plan", mine.subject)
        assertEquals(listOf("list@x.org"), Reply.compose(message("ann@x.org", "me@x.org", replyTo = "list@x.org"), Reply.Kind.REPLY, "me@x.org").to.map { it.email })
        val fwd = Reply.compose(m, Reply.Kind.FORWARD, "me@x.org")
        assertTrue(fwd.to.isEmpty() && fwd.inReplyTo == null && fwd.subject == "Fwd: Plan")
    }

    @Test fun unsubscribeChoices() {
        assertEquals(Unsubscribe.OneClick("https://x.org/u?a=1"), Unsubscribe.from("<mailto:u@x.org>, <https://x.org/u?a=1>", true))
        assertEquals(Unsubscribe.Mail("u@x.org", "stop it", "unsubscribe"), Unsubscribe.from("<mailto:u@x.org?subject=stop%20it>, <https://x.org/u>", false))
        assertEquals(Unsubscribe.Web("https://x.org/u"), Unsubscribe.from("<https://x.org/u>", false))
        assertNull(Unsubscribe.from("<javascript:alert(1)>", true))
        assertNull(Unsubscribe.from(null, true))
    }

    @Test fun htmlHelpers() {
        assertTrue(Html.hasRemoteContent("<IMG width=1 SRC = 'https://t.example/p.gif'>"))
        assertTrue(Html.hasRemoteContent("<td background=\"//t.example/p.gif\">"))
        assertTrue(Html.hasRemoteContent("<div style=\"background:url( 'http://t.example/a')\">"))
        assertFalse(Html.hasRemoteContent("<a href=\"https://example.com\">x</a><img src=\"cid:a\">"))
        assertEquals("Hello\nworld & co", Html.toText("<style>p{}</style><p>Hello</p>  <div>world &amp; co</div>"))
        assertFalse(Html.bodyOf("<html><head><title>t</title></head><body class=a><script>x()</script><b>hi</b></body></html>").contains("script"))
        val blocked = Html.page("<head><title>x</title></head><p>", images = false)
        assertTrue(blocked.contains("default-src 'none'") && !blocked.contains("https:"))
    }

    @Test fun rowsLeaveTheViewTheyNoLongerBelongTo() {
        val inbox = setOf(Labels.INBOX, Labels.PROMOTIONS)
        assertTrue(Mailbox.PROMOTIONS.stillShows(inbox))
        assertFalse(Mailbox.PROMOTIONS.stillShows(setOf(Labels.PROMOTIONS)))
        assertFalse(Mailbox.PROMOTIONS.stillShows(setOf(Labels.INBOX, Labels.PERSONAL)))
        assertFalse(Mailbox.PRIMARY.stillShows(inbox))
        assertTrue("mail without a category is Primary", Mailbox.PRIMARY.stillShows(setOf(Labels.INBOX)))
        assertFalse(Mailbox.STARRED.stillShows(inbox))
        assertFalse(Mailbox.ALL_MAIL.stillShows(setOf(Labels.TRASH)))
        assertTrue(Mailbox.TRASH.stillShows(setOf(Labels.TRASH)))
    }

    @Test fun rules() {
        val r = MailRule(null, from = "news@x.org", hasAttachment = true, addLabels = listOf(Labels.PROMOTIONS), removeLabels = listOf(Labels.INBOX))
        assertEquals("from:(news@x.org) has:attachment", r.asQuery())
        assertEquals(r.copy(id = "1"), MailRule.parse(r.toJson().put("id", "1")))
    }
}
