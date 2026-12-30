package io.github.kkrampis.mailharbor.net

import io.github.kkrampis.mailharbor.mail.Addresses
import io.github.kkrampis.mailharbor.mail.strings
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLDecoder
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Base64

/**
 * A small pretend Google with sample mail and events, kept in memory. It answers the same requests as
 * the real one, so the whole app can be tried (and tested) without an account. Nothing leaves the phone.
 */
class DemoTransport(private val today: LocalDate = LocalDate.now(), private val zone: ZoneId = ZoneId.systemDefault()) : Transport {
    private class Mail(val id: String, val threadId: String, val date: Long, val labels: MutableSet<String>, val headers: MutableMap<String, String>, val text: String, val html: String?, val files: List<Triple<String, String, String>>, val ics: String?)

    private val lock = Mutex()
    private val mails = mutableListOf<Mail>()
    private val labels = mutableListOf<JSONObject>()
    private val drafts = linkedMapOf<String, String>()
    private val rules = mutableListOf<JSONObject>()
    private val events = mutableListOf<JSONObject>()
    private var counter = 100
    private var history = 1000

    init { seed() }

    override suspend fun send(method: String, url: String, body: ByteArray?, contentType: String): HttpResult = lock.withLock {
        val path = url.substringBefore('?').substringAfter("googleapis.com")
        val params = url.substringAfter('?', "").split('&').filter { '=' in it }.map { it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='), "UTF-8") }
        try {
            val out = when {
                path.startsWith("/upload/") -> upload(method, path, String(body!!))
                path.startsWith("/calendar/") -> calendar(method, path.removePrefix("/calendar/v3/"), params.toMap(), body.json())
                else -> gmail(method, path.removePrefix("/gmail/v1/users/me/"), params, body.json())
            }
            HttpResult(200, out.toString())
        } catch (e: NoSuchElementException) {
            HttpResult(404, """{"error":{"code":404,"message":"Not found"}}""")
        }
    }

    private fun ByteArray?.json() = if (this == null || isEmpty()) JSONObject() else JSONObject(String(this))
    private fun nextId() = "demo" + counter++

    // ---- Gmail ----

    private fun gmail(method: String, path: String, params: List<Pair<String, String>>, body: JSONObject): JSONObject {
        val p = path.split('/')
        fun param(n: String) = params.firstOrNull { it.first == n }?.second
        val ok = JSONObject()
        return when (p[0]) {
            "profile" -> JSONObject().put("emailAddress", ME)
            "labels" -> if (method == "POST") {
                JSONObject().put("id", "Label_" + counter++).put("name", body.getString("name")).put("type", "user").also { labels += it }
            } else JSONObject().put("labels", JSONArray(labels))
            "threads" -> when {
                p.size == 1 -> {
                    val wanted = params.filter { it.first == "labelIds" }.map { it.second }
                    val hits = mails.filter { m -> m.labels.containsAll(wanted) && matches(m, param("q").orEmpty()) && (wanted.any { it == "TRASH" || it == "SPAM" } || "TRASH" !in m.labels && "SPAM" !in m.labels) }
                        .sortedByDescending { it.date }.map { it.threadId }.distinct()
                    val from = param("pageToken")?.toInt() ?: 0
                    val max = param("maxResults")!!.toInt()
                    JSONObject().put("threads", JSONArray(hits.drop(from).take(max).map { JSONObject().put("id", it).put("historyId", "$history") }))
                        .also { if (hits.size > from + max) it.put("nextPageToken", "${from + max}") }
                }
                p.size == 2 -> threadJson(p[1])
                else -> {
                    val list = mails.filter { it.threadId == p[1] }.ifEmpty { throw NoSuchElementException() }
                    when (p[2]) {
                        "trash" -> list.forEach { it.labels += "TRASH"; it.labels -= "INBOX" }
                        "untrash" -> list.forEach { it.labels -= "TRASH" }
                        else -> list.forEach { change(it, body) }
                    }
                    history++
                    ok
                }
            }
            "messages" -> when {
                p.size == 1 -> JSONObject().put("messages", JSONArray(mails.filter { matches(it, param("q").orEmpty()) && "TRASH" !in it.labels }.map { JSONObject().put("id", it.id) }))
                p[1] == "batchModify" -> { val ids = body.getJSONArray("ids").strings(); mails.filter { it.id in ids }.forEach { change(it, body) }; history++; ok }
                p.getOrNull(2) == "attachments" -> JSONObject().put("data", url64(mails.first { it.id == p[1] }.files[p[3].removePrefix("file").toInt()].third.toByteArray()))
                else -> messageJson(mails.first { it.id == p[1] })
            }
            "drafts" -> when {
                p.size == 1 -> JSONObject().put("drafts", JSONArray(drafts.map { JSONObject().put("id", it.key).put("message", JSONObject().put("id", it.value)) }))
                p[1] == "send" -> {
                    val id = drafts.remove(body.getString("id")) ?: throw NoSuchElementException()
                    val m = mails.first { it.id == id }
                    m.labels -= "DRAFT"; m.labels += "SENT"
                    history++
                    ok
                }
                method == "DELETE" -> { val id = drafts.remove(p[1]) ?: throw NoSuchElementException(); mails.removeAll { it.id == id }; history++; ok }
                else -> JSONObject().put("id", p[1]).put("message", messageJson(mails.first { it.id == drafts[p[1]] }))
            }
            "settings" -> when (method) {
                "POST" -> JSONObject(body.toString()).put("id", "rule" + counter++).also { rules += it }
                "DELETE" -> { rules.removeAll { it.getString("id") == p[2] }; ok }
                else -> JSONObject().put("filter", JSONArray(rules))
            }
            else -> throw NoSuchElementException(path)
        }
    }

    private fun change(m: Mail, body: JSONObject) {
        m.labels += body.optJSONArray("addLabelIds").strings()
        m.labels -= body.optJSONArray("removeLabelIds").strings().toSet()
    }

    private fun upload(method: String, path: String, body: String): JSONObject {
        val parts = body.split("--mailharbor_upload")
        val meta = JSONObject(parts[1].substringAfter("\r\n\r\n").trim())
        val mime = parts[2].substringAfter("\r\n\r\n")
        val headers = mutableMapOf("From" to "Sample Person <$ME>")
        for (l in mime.substringBefore("\r\n\r\n").replace("\r\n ", " ").split("\r\n")) headers[l.substringBefore(':')] = l.substringAfter(": ")
        fun part(type: String) = Regex("Content-Type: $type; charset=UTF-8\r\nContent-Transfer-Encoding: base64\r\n\r\n(.*?)\r\n--", RegexOption.DOT_MATCHES_ALL).find(mime)
            ?.let { String(Base64.getMimeDecoder().decode(it.groupValues[1])) }
        val files = Regex("Content-Type: ([^;\r\n]+); name=\"([^\"]*)\"\r\nContent-Disposition: attachment[^\r]*\r\nContent-Transfer-Encoding: base64\r\n\r\n(.*?)\r\n--", RegexOption.DOT_MATCHES_ALL)
            .findAll(mime).map { Triple(it.groupValues[2], it.groupValues[1], String(Base64.getMimeDecoder().decode(it.groupValues[3]))) }.toList()
        val draftId = if (method == "PUT") path.substringAfterLast('/') else nextId()
        drafts[draftId]?.let { old -> mails.removeAll { it.id == old } }
        val id = nextId()
        mails += Mail(id, meta.getJSONObject("message").optString("threadId").ifEmpty { id }, System.currentTimeMillis(), mutableSetOf("DRAFT"), headers, part("text/plain").orEmpty(), part("text/html"), files, null)
        drafts[draftId] = id
        history++
        return JSONObject().put("id", draftId)
    }

    private fun matches(m: Mail, q: String): Boolean {
        val terms = Regex("""-?(?:\w+:)?(?:"[^"]*"|\([^)]*\)|\S+)""").findAll(q).map { it.value }
        return terms.all { t ->
            if (t.startsWith("-") && t.length > 1) !term(m, t.drop(1)) else term(m, t)
        }
    }

    private fun term(m: Mail, t: String): Boolean {
        val value = t.substringAfter(':').trim('"', '(', ')').lowercase()
        fun header(n: String) = value in m.headers[n].orEmpty().lowercase()
        return when (t.substringBefore(':', "").lowercase()) {
            "in" -> value.uppercase() in m.labels || value == "anywhere"
            "category" -> if (value == "primary") m.labels.none { it.startsWith("CATEGORY_") && it != "CATEGORY_PERSONAL" } else "CATEGORY_" + value.uppercase() in m.labels
            "is" -> value.uppercase() in m.labels
            "has" -> m.files.isNotEmpty()
            "from" -> header("From")
            "to" -> value == "me" && ME in m.headers["To"].orEmpty() || header("To")
            "subject" -> header("Subject")
            "newer_than" -> m.date > System.currentTimeMillis() - (value.dropLast(1).toLongOrNull() ?: 1) * 86_400_000L
            else -> listOf(m.headers["Subject"], m.headers["From"], m.text).any { it.orEmpty().lowercase().contains(t.trim('"', '(', ')').lowercase()) }
        }
    }

    private fun threadJson(id: String) = JSONObject().put("id", id).put("historyId", "$history")
        .put("messages", JSONArray(mails.filter { it.threadId == id }.sortedBy { it.date }.ifEmpty { throw NoSuchElementException() }.map(::messageJson)))

    private fun url64(b: ByteArray) = Base64.getUrlEncoder().encodeToString(b)

    private fun messageJson(m: Mail): JSONObject {
        fun part(type: String, text: String) = JSONObject().put("mimeType", type).put("filename", "").put("body", JSONObject().put("size", text.length).put("data", url64(text.toByteArray())))
        val bodies = JSONArray().put(part("text/plain", m.text))
        m.html?.let { bodies.put(part("text/html", it)) }
        m.ics?.let { bodies.put(part("text/calendar", it)) }
        val alt = JSONObject().put("mimeType", "multipart/alternative").put("filename", "").put("parts", bodies)
        val payload = if (m.files.isEmpty()) alt else JSONObject().put("mimeType", "multipart/mixed").put("filename", "").put("parts", JSONArray().put(alt).also { a ->
            m.files.forEachIndexed { i, f ->
                a.put(JSONObject().put("partId", "${i + 1}").put("mimeType", f.second).put("filename", f.first)
                    .put("headers", JSONArray().put(JSONObject().put("name", "Content-Disposition").put("value", "attachment")))
                    .put("body", JSONObject().put("size", f.third.length).put("attachmentId", "file$i")))
            }
        })
        payload.put("headers", JSONArray(m.headers.map { JSONObject().put("name", it.key).put("value", it.value) }))
        return JSONObject().put("id", m.id).put("threadId", m.threadId).put("labelIds", JSONArray(m.labels.toList()))
            .put("snippet", m.text.replace(Regex("\\s+"), " ").take(140)).put("internalDate", "${m.date}").put("payload", payload)
    }

    // ---- Calendar ----

    private fun calendar(method: String, path: String, params: Map<String, String>, body: JSONObject): JSONObject {
        if (path.startsWith("users/me/calendarList")) {
            return JSONObject().put("items", JSONArray(listOf(
                JSONObject().put("id", ME).put("summary", "Sample Person").put("backgroundColor", "#4285F4").put("primary", true).put("selected", true).put("accessRole", "owner"),
                JSONObject().put("id", "family@group").put("summary", "Family").put("backgroundColor", "#33B679").put("selected", true).put("accessRole", "writer"),
                JSONObject().put("id", "holidays@group").put("summary", "Holidays").put("backgroundColor", "#F4B400").put("selected", true).put("accessRole", "reader"),
            )))
        }
        val p = path.split('/')
        val cal = URLDecoder.decode(p[1], "UTF-8").let { if (it == "primary") ME else it }
        val one = p.getOrNull(3)?.takeIf { it != "quickAdd" }?.let { id -> events.first { it.getString("id") == id } }
        return when {
            p.getOrNull(3) == "quickAdd" -> {
                val start = today.plusDays(1).atTime(12, 0).atZone(zone)
                add(cal, params["text"].orEmpty(), start.format(ISO), start.plusHours(1).format(ISO))
            }
            one != null && method == "DELETE" -> { events.remove(one); JSONObject() }
            one != null && method == "PATCH" -> { body.keys().forEach { one.put(it, body.get(it)) }; one }
            one != null -> one
            method == "POST" -> JSONObject(body.toString()).put("id", nextId()).put("cal", cal).also { events += it }
            "iCalUID" in params -> JSONObject().put("items", JSONArray(events.filter { it.optString("iCalUID") == params["iCalUID"] }))
            else -> {
                val from = OffsetDateTime.parse(params["timeMin"]!!)
                val to = OffsetDateTime.parse(params["timeMax"]!!)
                JSONObject().put("items", JSONArray(events.filter { e -> e.getString("cal") == cal && at(e.getJSONObject("end")) > from && at(e.getJSONObject("start")) < to }))
            }
        }
    }

    private fun at(o: JSONObject): OffsetDateTime =
        if (o.has("dateTime") && !o.isNull("dateTime")) OffsetDateTime.parse(o.getString("dateTime")) else LocalDate.parse(o.getString("date")).atStartOfDay(zone).toOffsetDateTime()

    private fun add(cal: String, title: String, start: String, end: String, location: String = "", uid: String = ""): JSONObject {
        fun t(s: String) = JSONObject().put(if (s.length > 10) "dateTime" else "date", s)
        return JSONObject().put("id", nextId()).put("cal", cal).put("summary", title).put("start", t(start)).put("end", t(end)).put("location", location).put("iCalUID", uid).also { events += it }
    }

    // ---- Sample data ----

    private fun mail(
        hoursAgo: Double, from: String, subject: String, text: String, labels: String, html: String? = null, thread: String? = null,
        to: String = "Sample Person <$ME>", files: List<Triple<String, String, String>> = emptyList(), ics: String? = null, unsubscribe: Boolean = false,
    ): String {
        val id = nextId()
        val headers = mutableMapOf("From" to from, "To" to to, "Subject" to subject, "Message-ID" to "<$id@example.com>")
        if (unsubscribe) headers["List-Unsubscribe"] = "<mailto:leave@${Addresses.parse(from).first().email.substringAfter('@')}?subject=unsubscribe>"
        mails += Mail(id, thread ?: id, System.currentTimeMillis() - (hoursAgo * 3_600_000).toLong(), labels.split(' ').toMutableSet(), headers, text, html, files, ics)
        return thread ?: id
    }

    private fun seed() {
        for (l in listOf("INBOX", "SENT", "DRAFT", "SPAM", "TRASH", "STARRED", "UNREAD", "IMPORTANT")) labels += JSONObject().put("id", l).put("name", l).put("type", "system")
        labels += JSONObject().put("id", "Label_1").put("name", "Travel").put("type", "user").put("color", JSONObject().put("backgroundColor", "#16a765"))
        labels += JSONObject().put("id", "Label_2").put("name", "Receipts").put("type", "user").put("color", JSONObject().put("backgroundColor", "#ffad47"))

        val friday = today.with(TemporalAdjusters.next(DayOfWeek.FRIDAY))
        val stamp = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")
        val ride = "sample-ride@example.com"
        val rideStart = friday.atTime(18, 0)
        add(ME, "Sunset ride along the river", rideStart.atZone(zone).format(ISO), rideStart.plusHours(2).atZone(zone).format(ISO), "Pier 84", ride)
            .put("attendees", JSONArray(listOf(
                JSONObject().put("email", "maya@example.com").put("displayName", "Maya Lind").put("organizer", true).put("responseStatus", "accepted"),
                JSONObject().put("email", ME).put("self", true).put("responseStatus", "needsAction"),
            )))
        mail(0.4, "Maya Lind <maya@example.com>", "Invitation: Sunset ride along the river", "Want to join us on Friday? We meet at Pier 84 at six.", "INBOX UNREAD IMPORTANT CATEGORY_PERSONAL",
            ics = "BEGIN:VCALENDAR\r\nMETHOD:REQUEST\r\nBEGIN:VEVENT\r\nUID:$ride\r\nSUMMARY:Sunset ride along the river\r\nLOCATION:Pier 84\r\nORGANIZER;CN=Maya Lind:mailto:maya@example.com\r\nDTSTART:${rideStart.format(stamp)}\r\nDTEND:${rideStart.plusHours(2).format(stamp)}\r\nEND:VEVENT\r\nEND:VCALENDAR\r\n")
        val trip = mail(27.0, "Jonas Berg <jonas@example.com>", "Cabin weekend plans", "Hi! I found a cabin by the lake for the second weekend of the month. It sleeps six and has a wood stove.\n\nShall I book it?\n\nJonas", "INBOX STARRED CATEGORY_PERSONAL Label_1")
        mail(5.0, "Sample Person <$ME>", "Re: Cabin weekend plans", "Looks great, yes please. I can bring the food.", "SENT", thread = trip, to = "Jonas Berg <jonas@example.com>")
        mail(2.0, "Jonas Berg <jonas@example.com>", "Re: Cabin weekend plans", "Booked! The confirmation is attached. Check-in is after 3 pm: https://example.com/cabin", "INBOX UNREAD CATEGORY_PERSONAL Label_1", thread = trip,
            files = listOf(Triple("cabin-confirmation.txt", "text/plain", "Cabin by the lake, booked for six people.")))
        mail(49.0, "City Library <desk@library.example.org>", "Your hold is ready to pick up", "The book you asked for is waiting at the front desk until Saturday.", "INBOX CATEGORY_PERSONAL")
        mail(75.0, "Dr. Osei's office <front@clinic.example.org>", "Appointment reminder", "This is a reminder of your check-up next Tuesday at 9:30 am.", "INBOX CATEGORY_PERSONAL")

        fun promo(h: Double, from: String, subject: String, line: String, unread: Boolean = true) = mail(h, from, subject, line, "INBOX CATEGORY_PROMOTIONS" + if (unread) " UNREAD" else "", unsubscribe = true,
            html = "<html><body style=\"background:#f3f6fb\"><table width=\"100%\"><tr><td style=\"padding:24px;text-align:center\"><img src=\"https://example.com/banner.png\" width=\"600\"><h1 style=\"color:#1a3c5a\">$subject</h1><p>$line</p><p><a href=\"https://example.com/shop\" style=\"background:#1a73e8;color:#fff;padding:12px 24px;border-radius:20px;text-decoration:none\">See more</a></p></td></tr></table></body></html>")
        promo(1.5, "Trailhead Outfitters <news@trailhead.example>", "Winter sale: 40% off jackets", "Warm layers for cold mornings, this week only.")
        promo(8.0, "Bean & Leaf <hello@beanleaf.example>", "A new roast has landed", "Notes of cherry and cocoa, roasted on Monday.")
        promo(30.0, "Trailhead Outfitters <news@trailhead.example>", "Last chance for free shipping", "Order before midnight.")
        promo(54.0, "Trailhead Outfitters <news@trailhead.example>", "Boots worth walking in", "Our testers wore them for 300 miles.", false)
        promo(80.0, "Bean & Leaf <hello@beanleaf.example>", "Your points are about to expire", "Use them on any bag this month.", false)

        mail(3.0, "Photo Circle <notify@photocircle.example>", "Maya added 12 photos to Autumn walks", "See the new photos in the album you share.", "INBOX UNREAD CATEGORY_SOCIAL", unsubscribe = true)
        mail(26.0, "Neighbors <notify@neighbors.example>", "3 new posts near you", "Lost cat found, a street fair, and a piano looking for a home.", "INBOX CATEGORY_SOCIAL", unsubscribe = true)
        mail(1.0, "Metro Power <billing@metropower.example>", "Your December bill is ready", "Your bill is $48.20 and is due on January 15.", "INBOX UNREAD CATEGORY_UPDATES Label_2",
            files = listOf(Triple("bill-december.txt", "text/plain", "Amount due: $48.20")))
        mail(20.0, "Parcel Post <tracking@parcelpost.example>", "Your package is out for delivery", "It should arrive today between 2 and 5 pm.", "INBOX CATEGORY_UPDATES")
        mail(6.0, "Bike Builders list <list@bikebuilders.example>", "[wheels] Truing without a stand", "Has anyone tried using the brake pads as a guide? It worked well for me.", "INBOX UNREAD CATEGORY_FORUMS", unsubscribe = true)
        mail(40.0, "Open Maps talk <talk@openmaps.example>", "Tagging shared paths", "Proposal: use one tag for paths open to both walkers and riders.", "INBOX CATEGORY_FORUMS", unsubscribe = true)
        mail(12.0, "Prize Desk <win@prize.example>", "You have been selected!!!", "Claim your reward now.", "SPAM UNREAD")

        fun timed(cal: String, title: String, day: LocalDate, h: Int, m: Int, minutes: Long, place: String = "") {
            val s = day.atTime(LocalTime.of(h, m)).atZone(zone)
            add(cal, title, s.format(ISO), s.plusMinutes(minutes).format(ISO), place)
        }
        timed(ME, "Team check-in", today, 10, 0, 30)
        timed(ME, "Lunch with Priya", today, 12, 30, 60, "Corner Cafe")
        timed("family@group", "Swimming lesson", today.plusDays(1), 16, 0, 45, "Town pool")
        timed(ME, "Dentist", today.plusDays(3), 9, 30, 45)
        add("family@group", "Cabin weekend", today.plusDays(9).toString(), today.plusDays(12).toString(), "Lake cabin")
        add("holidays@group", "Public holiday", today.plusDays(6).toString(), today.plusDays(7).toString())
    }

    companion object {
        const val ME = "sample@example.com"
        private val ISO = DateTimeFormatter.ISO_OFFSET_DATE_TIME
    }
}
