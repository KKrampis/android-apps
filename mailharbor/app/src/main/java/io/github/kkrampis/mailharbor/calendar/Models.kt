package io.github.kkrampis.mailharbor.calendar

import io.github.kkrampis.mailharbor.mail.objects
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

sealed interface EventTime {
    val date: LocalDate

    data class Day(override val date: LocalDate) : EventTime
    data class At(val time: ZonedDateTime) : EventTime {
        override val date: LocalDate get() = time.toLocalDate()
    }

    fun toJson(): JSONObject = when (this) {
        // The unused form is nulled so that changing an event between all-day and timed works with PATCH.
        is Day -> JSONObject().put("date", date.toString()).put("dateTime", JSONObject.NULL).put("timeZone", JSONObject.NULL)
        is At -> JSONObject().put("dateTime", time.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)).put("timeZone", time.zone.id).put("date", JSONObject.NULL)
    }

    companion object {
        fun parse(o: JSONObject?, zone: ZoneId): EventTime? {
            if (o == null) return null
            val at = if (o.isNull("dateTime")) "" else o.optString("dateTime")
            if (at.isNotEmpty()) return At(OffsetDateTime.parse(at).atZoneSameInstant(zone))
            val day = if (o.isNull("date")) "" else o.optString("date")
            return if (day.isEmpty()) null else Day(LocalDate.parse(day))
        }
    }
}

data class Guest(val email: String, val name: String, val status: String, val self: Boolean, val organizer: Boolean) {
    val display get() = name.ifBlank { email }
}

data class CalendarInfo(val id: String, val name: String, val color: String?, val primary: Boolean, val canWrite: Boolean, val shownInGoogle: Boolean) {
    companion object {
        fun parse(o: JSONObject) = CalendarInfo(
            id = o.getString("id"),
            name = o.optString("summaryOverride").ifEmpty { o.optString("summary") },
            color = o.optString("backgroundColor").ifEmpty { null },
            primary = o.optBoolean("primary"),
            canWrite = o.optString("accessRole") in setOf("owner", "writer"),
            shownInGoogle = o.optBoolean("selected") || o.optBoolean("primary"),
        )
    }
}

data class Event(
    val id: String,
    val calendarId: String,
    val title: String,
    val start: EventTime,
    val end: EventTime,
    val location: String,
    val description: String,
    val guests: List<Guest>,
    val meetLink: String?,
    val webLink: String?,
    val recurring: Boolean,
    val uid: String,
    val color: String? = null,
    val canEdit: Boolean = true,
) {
    val allDay get() = start is EventTime.Day
    val myStatus: String? get() = guests.firstOrNull { it.self }?.status

    /** The days this event touches. Google's all-day end date is the day after the last one. */
    fun covers(day: LocalDate): Boolean {
        val last = when (end) {
            is EventTime.Day -> end.date.minusDays(1)
            is EventTime.At -> if (end.time.toLocalTime() == LocalTime.MIDNIGHT && end.date > start.date) end.date.minusDays(1) else end.date
        }
        return day >= start.date && day <= maxOf(last, start.date)
    }

    companion object {
        fun parse(o: JSONObject, calendar: CalendarInfo?, zone: ZoneId = ZoneId.systemDefault()): Event? {
            if (o.optString("status") == "cancelled") return null
            val start = EventTime.parse(o.optJSONObject("start"), zone) ?: return null
            val end = EventTime.parse(o.optJSONObject("end"), zone) ?: start
            val video = o.optJSONObject("conferenceData")?.optJSONArray("entryPoints").objects()
                .firstOrNull { it.optString("entryPointType") == "video" }?.optString("uri")
            return Event(
                id = o.getString("id"),
                calendarId = calendar?.id ?: "primary",
                title = o.optString("summary").ifEmpty { "(no title)" },
                start = start,
                end = end,
                location = o.optString("location"),
                description = o.optString("description"),
                guests = o.optJSONArray("attendees").objects().map {
                    Guest(it.optString("email"), it.optString("displayName"), it.optString("responseStatus"), it.optBoolean("self"), it.optBoolean("organizer"))
                },
                meetLink = o.optString("hangoutLink").ifEmpty { video?.ifEmpty { null } },
                webLink = o.optString("htmlLink").ifEmpty { null },
                recurring = o.has("recurringEventId") || o.has("recurrence"),
                uid = o.optString("iCalUID"),
                color = calendar?.color,
                canEdit = calendar?.canWrite != false,
            )
        }
    }
}

enum class Repeat(val title: String, val rule: String?) {
    NONE("Does not repeat", null),
    DAILY("Every day", "RRULE:FREQ=DAILY"),
    WEEKDAYS("Every weekday", "RRULE:FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR"),
    WEEKLY("Every week", "RRULE:FREQ=WEEKLY"),
    MONTHLY("Every month", "RRULE:FREQ=MONTHLY"),
    YEARLY("Every year", "RRULE:FREQ=YEARLY"),
}

/** What the event editor holds. For all-day events [endDate] is the last day, as people think of it. */
data class EventDraft(
    val eventId: String? = null,
    val calendarId: String = "primary",
    val title: String = "",
    val allDay: Boolean = false,
    val startDate: LocalDate = LocalDate.now(),
    val startTime: LocalTime = LocalTime.of(9, 0),
    val endDate: LocalDate = startDate,
    val endTime: LocalTime = LocalTime.of(10, 0),
    val location: String = "",
    val description: String = "",
    val guests: List<String> = emptyList(),
    val repeat: Repeat = Repeat.NONE,
    /** Existing guests as Google sent them, so their answers survive an edit. */
    val originalGuests: List<Guest> = emptyList(),
) {
    fun problem(): String? = when {
        endDate < startDate -> "The event ends before it starts."
        !allDay && endDate == startDate && endTime < startTime -> "The event ends before it starts."
        else -> null
    }

    fun toJson(zone: ZoneId = ZoneId.systemDefault()): JSONObject {
        val o = JSONObject().put("summary", title.trim()).put("location", location.trim()).put("description", description)
        o.put("start", (if (allDay) EventTime.Day(startDate) else EventTime.At(startDate.atTime(startTime).atZone(zone))).toJson())
        o.put("end", (if (allDay) EventTime.Day(endDate.plusDays(1)) else EventTime.At(endDate.atTime(endTime).atZone(zone))).toJson())
        if (guests.isNotEmpty() || originalGuests.isNotEmpty()) {
            o.put("attendees", JSONArray(guests.map { email ->
                val known = originalGuests.firstOrNull { it.email.equals(email, true) }
                JSONObject().put("email", email).also { g ->
                    if (known != null && known.status.isNotEmpty()) g.put("responseStatus", known.status)
                    if (known != null && known.name.isNotEmpty()) g.put("displayName", known.name)
                }
            }))
        }
        if (eventId == null) repeat.rule?.let { o.put("recurrence", JSONArray(listOf(it))) }
        return o
    }

    companion object {
        /** An empty event on a day: at 9 in the morning, or from the next full hour when the day is today. */
        fun on(day: LocalDate, now: LocalDateTime = LocalDateTime.now()): EventDraft {
            val s = if (day == now.toLocalDate()) now.plusHours(1).truncatedTo(ChronoUnit.HOURS) else day.atTime(9, 0)
            val e = s.plusHours(1)
            return EventDraft(startDate = s.toLocalDate(), startTime = s.toLocalTime(), endDate = e.toLocalDate(), endTime = e.toLocalTime())
        }

        fun from(e: Event): EventDraft {
            val s = e.start
            val t = e.end
            return EventDraft(
                eventId = e.id,
                calendarId = e.calendarId,
                title = if (e.title == "(no title)") "" else e.title,
                allDay = e.allDay,
                startDate = s.date,
                startTime = (s as? EventTime.At)?.time?.toLocalTime() ?: LocalTime.of(9, 0),
                endDate = if (t is EventTime.Day) maxOf(t.date.minusDays(1), s.date) else t.date,
                endTime = (t as? EventTime.At)?.time?.toLocalTime() ?: LocalTime.of(10, 0),
                location = e.location,
                description = e.description,
                guests = e.guests.map { it.email },
                originalGuests = e.guests,
            )
        }

        fun from(i: Invite) = EventDraft(
            title = i.title,
            allDay = i.whenAt is EventTime.Day,
            startDate = i.whenAt.date,
            startTime = (i.whenAt as? EventTime.At)?.time?.toLocalTime() ?: LocalTime.of(9, 0),
            endDate = if (i.until is EventTime.Day) maxOf(i.until.date.minusDays(1), i.whenAt.date) else i.until.date,
            endTime = (i.until as? EventTime.At)?.time?.toLocalTime() ?: LocalTime.of(10, 0),
            location = i.location,
            description = i.description,
        )
    }
}
