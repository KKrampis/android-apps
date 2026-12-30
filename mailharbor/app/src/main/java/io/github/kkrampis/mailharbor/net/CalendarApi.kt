package io.github.kkrampis.mailharbor.net

import io.github.kkrampis.mailharbor.calendar.CalendarInfo
import io.github.kkrampis.mailharbor.calendar.Event
import io.github.kkrampis.mailharbor.calendar.EventDraft
import io.github.kkrampis.mailharbor.mail.objects
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** The Google Calendar API calls the app uses. */
class CalendarApi(private val api: GoogleApi) {
    private val base = "https://www.googleapis.com/calendar/v3"
    private fun events(calendarId: String) = "$base/calendars/${Http.encode(calendarId)}/events"

    suspend fun calendars(): List<CalendarInfo> =
        api.call("GET", "$base/users/me/calendarList?maxResults=250").optJSONArray("items").objects().map(CalendarInfo::parse)

    /** Events from [from] up to and including [to], with repeating events written out one by one. */
    suspend fun events(calendar: CalendarInfo, from: LocalDate, to: LocalDate, zone: ZoneId = ZoneId.systemDefault()): List<Event> {
        val out = mutableListOf<Event>()
        var token: String? = null
        do {
            val o = api.call(
                "GET",
                Http.url(
                    events(calendar.id),
                    "timeMin" to from.atStartOfDay(zone).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME),
                    "timeMax" to to.plusDays(1).atStartOfDay(zone).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME),
                    "singleEvents" to "true", "orderBy" to "startTime", "maxResults" to "500", "pageToken" to token,
                ),
            )
            out += o.optJSONArray("items").objects().mapNotNull { Event.parse(it, calendar, zone) }
            token = o.optString("nextPageToken").ifEmpty { null }
        } while (token != null)
        return out
    }

    suspend fun save(draft: EventDraft): Event {
        val notify = if (draft.guests.isNotEmpty() || draft.originalGuests.isNotEmpty()) "all" else "none"
        val url = events(draft.calendarId) + (draft.eventId?.let { "/$it" } ?: "") + "?sendUpdates=$notify"
        val o = api.call(if (draft.eventId == null) "POST" else "PATCH", url, draft.toJson())
        return Event.parse(o, null) ?: error("Google returned an event without a time")
    }

    suspend fun quickAdd(text: String): Event {
        val o = api.call("POST", Http.url(events("primary") + "/quickAdd", "text" to text))
        return Event.parse(o, null) ?: error("Google returned an event without a time")
    }

    suspend fun delete(e: Event) { api.call("DELETE", events(e.calendarId) + "/${e.id}?sendUpdates=${if (e.guests.isEmpty()) "none" else "all"}") }

    /** The event an invitation email is about, once Google has put it on the calendar. */
    suspend fun byUid(uid: String): Event? =
        api.call("GET", Http.url(events("primary"), "iCalUID" to uid)).optJSONArray("items").objects().firstNotNullOfOrNull { Event.parse(it, null) }

    /** Answers an invitation: accepted, tentative or declined. The organizer is told. */
    suspend fun respond(e: Event, status: String): Event {
        val url = events(e.calendarId) + "/${e.id}"
        val current = api.call("GET", url)
        val guests = current.optJSONArray("attendees") ?: JSONArray()
        guests.objects().filter { it.optBoolean("self") }.forEach { it.put("responseStatus", status) }
        val o = api.call("PATCH", "$url?sendUpdates=all", JSONObject().put("attendees", guests))
        return Event.parse(o, null)?.copy(calendarId = e.calendarId, color = e.color, canEdit = e.canEdit) ?: e
    }
}
