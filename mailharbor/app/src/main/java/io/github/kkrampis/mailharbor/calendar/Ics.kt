package io.github.kkrampis.mailharbor.calendar

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** The parts of an invitation (.ics) that the app shows. */
data class Invite(
    val method: String,
    val uid: String,
    val title: String,
    val location: String,
    val description: String,
    val whenAt: EventTime,
    val until: EventTime,
    val organizer: String,
    val recurring: Boolean,
)

object Ics {
    private class Line(val name: String, val params: Map<String, String>, val value: String)

    fun parse(text: String, zone: ZoneId = ZoneId.systemDefault()): Invite? {
        val lines = unfold(text).mapNotNull(::line)
        val method = lines.firstOrNull { it.name == "METHOD" }?.value?.uppercase().orEmpty()
        val begin = lines.indexOfFirst { it.name == "BEGIN" && it.value.equals("VEVENT", true) }
        if (begin < 0) return null
        val end = (begin until lines.size).firstOrNull { lines[it].name == "END" && lines[it].value.equals("VEVENT", true) } ?: lines.size
        // Alarms sit inside the event and have their own DESCRIPTION, so stop at the first one.
        val event = mutableListOf<Line>()
        var depth = 0
        for (l in lines.subList(begin + 1, end)) {
            if (l.name == "BEGIN") depth++ else if (l.name == "END") depth-- else if (depth == 0) event += l
        }
        fun get(name: String) = event.firstOrNull { it.name == name }
        val start = get("DTSTART")?.let { time(it, zone) } ?: return null
        val stop = get("DTEND")?.let { time(it, zone) } ?: when (start) {
            is EventTime.Day -> EventTime.Day(start.date.plusDays(1))
            is EventTime.At -> get("DURATION")?.value?.let { d ->
                runCatching { EventTime.At(start.time.plus(java.time.Duration.parse(d))) }.getOrNull()
            } ?: EventTime.At(start.time.plusHours(1))
        }
        return Invite(
            method = method,
            uid = get("UID")?.value.orEmpty(),
            title = unescape(get("SUMMARY")?.value.orEmpty()),
            location = unescape(get("LOCATION")?.value.orEmpty()),
            description = unescape(get("DESCRIPTION")?.value.orEmpty()),
            whenAt = start,
            until = stop,
            organizer = get("ORGANIZER")?.let { it.params["CN"] ?: it.value.removePrefix("mailto:").removePrefix("MAILTO:") }.orEmpty(),
            recurring = get("RRULE") != null,
        )
    }

    private fun unfold(text: String): List<String> {
        val out = mutableListOf<String>()
        for (l in text.split("\r\n", "\n", "\r")) {
            if ((l.startsWith(" ") || l.startsWith("\t")) && out.isNotEmpty()) out[out.size - 1] = out.last() + l.substring(1)
            else if (l.isNotEmpty()) out += l
        }
        return out
    }

    private fun line(s: String): Line? {
        var quoted = false
        val colon = s.indices.firstOrNull { i -> if (s[i] == '"') quoted = !quoted; s[i] == ':' && !quoted } ?: return null
        val parts = s.substring(0, colon).split(';')
        val params = parts.drop(1).filter { '=' in it }.associate { it.substringBefore('=').uppercase() to it.substringAfter('=').trim('"') }
        return Line(parts[0].uppercase(), params, s.substring(colon + 1))
    }

    private fun time(l: Line, zone: ZoneId): EventTime? = runCatching {
        val v = l.value.trim()
        if (l.params["VALUE"] == "DATE" || !v.contains('T')) {
            EventTime.Day(LocalDate.parse(v.take(8), DateTimeFormatter.BASIC_ISO_DATE))
        } else {
            val local = LocalDateTime.parse(v.take(15), DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss"))
            val from = if (v.endsWith("Z")) ZoneOffset.UTC else l.params["TZID"]?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: zone
            EventTime.At(local.atZone(from).withZoneSameInstant(zone))
        }
    }.getOrNull()

    private fun unescape(s: String) = Regex("""\\([nN,;\\])""").replace(s) { if (it.groupValues[1].equals("n", true)) "\n" else it.groupValues[1] }
}
