package io.github.kkrampis.mailvault.mail

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class MailParsingTest {

    private val takeout = """
        |From 1781234567890123456@xxx Fri Feb 18 10:20:30 +0000 2022
        |X-GM-THRID: 1781234567890123456
        |X-Gmail-Labels: Inbox,Important,"Trips, 2022",Category Personal
        |From: "Doe, Jane" <jane@example.com>
        |To: bob@example.com, =?UTF-8?B?w4lsb2RpZQ==?= <elodie@example.com>
        |Subject: =?UTF-8?Q?Caf=C3=A9_plans?=
        | for Friday
        |Date: Fri, 18 Feb 2022 11:20:30 +0100
        |Content-Type: multipart/mixed; boundary="mix"
        |
        |--mix
        |Content-Type: multipart/alternative; boundary=alt
        |
        |--alt
        |Content-Type: text/plain; charset=utf-8
        |Content-Transfer-Encoding: quoted-printable
        |
        |See you at the caf=C3=A9.=
        | Bring the map.
        |>From the station it is close.
        |--alt
        |Content-Type: text/html; charset=utf-8
        |
        |<html><head><style>p{}</style></head><body><p>See you &amp; bye</p></body></html>
        |--alt--
        |--mix
        |Content-Type: application/pdf; name="map.pdf"
        |Content-Disposition: attachment; filename*=UTF-8''r%C3%A9sum%C3%A9.pdf
        |Content-Transfer-Encoding: base64
        |
        |SGVsbG8gUERG
        |--mix--
        |
        |From 1781234567890999999@xxx Sat Feb 19 08:00:00 +0000 2022
        |X-Gmail-Labels: Sent
        |From: bob@example.com
        |Subject: Re: plans
        |Date: 19 Feb 22 08:00 GMT
        |
        |Sounds good.
        |
    """.trimMargin().replace("\n", "\r\n")

    @Test
    fun scansTwoMessagesAndKeepsOffsets() {
        val bytes = takeout.toByteArray()
        val found = ArrayList<MboxMessage>()
        MboxScanner(ByteArrayInputStream(bytes)).scan { found.add(it); true }
        assertEquals(2, found.size)
        // Reading back the raw range and unescaping gives the same bytes the scanner kept.
        for (m in found) {
            val raw = bytes.copyOfRange(m.offset.toInt(), (m.offset + m.length).toInt())
            assertTrue(MboxScanner.unescape(raw).contentEquals(m.bytes))
        }
        assertTrue(String(found[0].bytes).contains("\r\nFrom the station"))
    }

    @Test
    fun parsesTakeoutMessage() {
        val first = ArrayList<MboxMessage>().also { list -> MboxScanner(ByteArrayInputStream(takeout.toByteArray())).scan { list.add(it); true } }
        val mail = ParsedMail.parse(first[0].bytes)
        assertEquals("Café plans for Friday", mail.subject)
        assertEquals("Doe, Jane", mail.from.single().name)
        assertEquals("jane@example.com", mail.from.single().email)
        assertEquals(listOf("bob@example.com", "elodie@example.com"), mail.to.map { it.email })
        assertEquals("Élodie", mail.to[1].name)
        assertEquals(listOf("Inbox", "Important", "Trips, 2022", "Category Personal"), mail.labels)
        assertEquals("1781234567890123456", mail.threadId)
        assertEquals(1645179630000L, mail.dateMillis())
        assertTrue(mail.text!!.startsWith("See you at the café. Bring the map."))
        assertTrue(mail.html!!.contains("<p>See you"))
        assertEquals(1, mail.attachments.size)
        assertEquals("résumé.pdf", mail.attachments[0].name)
        assertEquals("Hello PDF", String(mail.attachments[0].bytes()))
    }

    @Test
    fun parsesSimpleMessageAndShortDate() {
        val list = ArrayList<MboxMessage>()
        MboxScanner(ByteArrayInputStream(takeout.toByteArray())).scan { list.add(it); true }
        val mail = ParsedMail.parse(list[1].bytes)
        assertEquals("Re: plans", mail.subject)
        assertEquals("Sounds good.", mail.text!!.trim())
        assertNull(mail.html)
        assertNull(mail.threadId)
        assertEquals(1645257600000L, mail.dateMillis())
    }

    @Test
    fun htmlToText() {
        val text = Html.toText("<html><head><title>x</title></head><body><p>Hi&nbsp;there</p><ul><li>one</li><li>two</li></ul>&#8364;5</body></html>")
        assertEquals("Hi there\n\n• one\n• two\n€5", text)
    }

    @Test
    fun separatorNeedsDateOrBlankLine() {
        val body = "Subject: a\n\nline\nFrom here on it is body\n".toByteArray()
        val list = ArrayList<MboxMessage>()
        MboxScanner(ByteArrayInputStream("From x@y Mon Jan  3 10:00:00 2022\n".toByteArray() + body)).scan { list.add(it); true }
        assertEquals(1, list.size)
        assertFalse(list[0].truncated)
    }

    @Test
    fun separatorDateFallback() {
        assertNotNull(Dates.parseSeparator("From 1@xxx Fri Feb 18 10:20:30 +0000 2022"))
        assertEquals(1645179630000L, Dates.parseSeparator("From 1@xxx Fri Feb 18 10:20:30 +0000 2022"))
    }
}
