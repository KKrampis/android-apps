package io.github.kkrampis.mailharbor

import io.github.kkrampis.mailharbor.calendar.Event
import io.github.kkrampis.mailharbor.calendar.EventDraft
import io.github.kkrampis.mailharbor.calendar.EventTime
import io.github.kkrampis.mailharbor.calendar.Ics
import io.github.kkrampis.mailharbor.ui.CalendarViewModel
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId

class CalendarTest {
    private val ny = ZoneId.of("America/New_York")

    @Test fun invitation() {
        val i = Ics.parse(
            "BEGIN:VCALENDAR\r\nMETHOD:REQUEST\r\nBEGIN:VTIMEZONE\r\nTZID:Europe/Athens\r\nBEGIN:STANDARD\r\nDTSTART:19701025T040000\r\nEND:STANDARD\r\nEND:VTIMEZONE\r\n" +
                "BEGIN:VEVENT\r\nUID:abc@x\r\nSUMMARY:Lunch\\, then a\r\n  walk\r\nORGANIZER;CN=\"Ann: X\":mailto:ann@x.org\r\nDTSTART;TZID=Europe/Athens:20270108T190000\r\nDTEND;TZID=Europe/Athens:20270108T200000\r\n" +
                "BEGIN:VALARM\r\nDESCRIPTION:alarm\r\nEND:VALARM\r\nDESCRIPTION:Line 1\\nLine 2\r\nEND:VEVENT\r\nEND:VCALENDAR", ny,
        )!!
        assertEquals("REQUEST", i.method)
        assertEquals("Lunch, then a walk", i.title)
        assertEquals("Ann: X", i.organizer)
        assertEquals("Line 1\nLine 2", i.description)
        assertEquals("times are shown in the phone's zone", LocalTime.of(12, 0), (i.whenAt as EventTime.At).time.toLocalTime())
        assertNull(Ics.parse("not a calendar"))
    }

    @Test fun allDayInvitation() {
        val i = Ics.parse("BEGIN:VEVENT\nUID:1\nDTSTART;VALUE=DATE:20270108\nEND:VEVENT", ny)!!
        assertEquals(EventTime.Day(LocalDate.of(2027, 1, 8)), i.whenAt)
        val d = EventDraft.from(i)
        assertTrue(d.allDay)
        assertEquals(d.startDate, d.endDate)
    }

    @Test fun allDayEventsKeepTheirDays() {
        val e = Event.parse(JSONObject("""{"id":"1","summary":"Trip","start":{"date":"2027-01-08"},"end":{"date":"2027-01-11"}}"""), null, ny)!!
        assertTrue(e.covers(LocalDate.of(2027, 1, 10)))
        assertFalse(e.covers(LocalDate.of(2027, 1, 11)))
        val d = EventDraft.from(e)
        assertEquals(LocalDate.of(2027, 1, 10), d.endDate)
        val o = d.toJson(ny)
        assertEquals("2027-01-11", o.getJSONObject("end").getString("date"))
        assertTrue(o.getJSONObject("end").isNull("dateTime"))
    }

    @Test fun timedEventsAcrossMidnight() {
        val e = Event.parse(JSONObject("""{"id":"1","start":{"dateTime":"2027-01-08T22:00:00-05:00"},"end":{"dateTime":"2027-01-09T00:00:00-05:00"}}"""), null, ny)!!
        assertTrue(e.covers(LocalDate.of(2027, 1, 8)))
        assertFalse("ending at midnight does not touch the next day", e.covers(LocalDate.of(2027, 1, 9)))
        assertNull(Event.parse(JSONObject("""{"id":"1","status":"cancelled"}"""), null, ny))
    }

    @Test fun editingKeepsGuestAnswers() {
        val e = Event.parse(JSONObject("""{"id":"1","start":{"dateTime":"2027-01-08T10:00:00-05:00"},"end":{"dateTime":"2027-01-08T11:00:00-05:00"},"attendees":[{"email":"a@x.org","responseStatus":"accepted"}]}"""), null, ny)!!
        val o = EventDraft.from(e).copy(guests = listOf("a@x.org", "b@x.org")).toJson(ny)
        assertEquals("accepted", o.getJSONArray("attendees").getJSONObject(0).getString("responseStatus"))
        assertFalse(o.getJSONArray("attendees").getJSONObject(1).has("responseStatus"))
        assertEquals("2027-01-08T10:00:00-05:00", o.getJSONObject("start").getString("dateTime"))
        assertNotNull(EventDraft(startDate = LocalDate.of(2027, 1, 8), endDate = LocalDate.of(2027, 1, 7)).problem())
    }

    @Test fun newEventsStartAtTheNextHour() {
        val late = java.time.LocalDateTime.of(2026, 12, 31, 22, 40)
        val d = EventDraft.on(late.toLocalDate(), late)
        assertEquals(LocalTime.of(23, 0), d.startTime)
        assertEquals("the end moves to the next day", LocalDate.of(2027, 1, 1), d.endDate)
        assertNull(d.problem())
        assertEquals(LocalTime.of(9, 0), EventDraft.on(LocalDate.of(2027, 2, 1), late).startTime)
    }

    @Test fun monthGridIsWholeWeeks() {
        assertEquals(LocalDate.of(2026, 12, 28) to LocalDate.of(2027, 1, 31), CalendarViewModel.grid(YearMonth.of(2027, 1), DayOfWeek.MONDAY))
        assertEquals(LocalDate.of(2026, 12, 27) to LocalDate.of(2027, 2, 6), CalendarViewModel.grid(YearMonth.of(2027, 1), DayOfWeek.SUNDAY))
    }
}
