package io.github.kkrampis.mailharbor.ui

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import io.github.kkrampis.mailharbor.calendar.CalendarInfo
import io.github.kkrampis.mailharbor.calendar.Event
import io.github.kkrampis.mailharbor.calendar.EventDraft
import io.github.kkrampis.mailharbor.calendar.EventTime
import io.github.kkrampis.mailharbor.data.Graph
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZonedDateTime
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields
import java.util.Locale

class CalendarViewModel(app: Application) : AndroidViewModel(app) {
    private val graph = Graph.get(app)
    private val api = graph.calendar

    var month by mutableStateOf(YearMonth.now()); private set
    var day by mutableStateOf(LocalDate.now()); private set
    var calendars by mutableStateOf<List<CalendarInfo>>(emptyList()); private set
    var visible by mutableStateOf<Set<String>>(emptySet()); private set
    var events by mutableStateOf<Map<YearMonth, List<Event>>>(emptyMap()); private set
    var loading by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null); private set

    fun on(date: LocalDate): List<Event> = events[YearMonth.from(date)].orEmpty()
        .filter { it.covers(date) && it.calendarId in visible }.sortedWith(compareBy({ !it.allDay }, { (it.start as? EventTime.At)?.time?.toInstant() }))

    /** The next thing today, for the strip above the inbox. */
    fun nextToday(): Event? {
        val now = ZonedDateTime.now()
        return on(now.toLocalDate()).firstOrNull { e -> e.end is EventTime.At && e.end.time > now && e.myStatus != "declined" }
    }

    fun select(date: LocalDate, vm: MailViewModel) {
        day = date
        val m = YearMonth.from(date)
        if (m != month) { month = m; load(vm) }
    }

    fun show(m: YearMonth, vm: MailViewModel) {
        month = m
        day = if (m == YearMonth.now()) LocalDate.now() else m.atDay(1)
        load(vm)
    }

    fun load(vm: MailViewModel, force: Boolean = false) {
        val m = month
        if (!force && m in events) return
        loading = true
        error = null
        vm.attempt({ error = it; loading = false }) {
            if (calendars.isEmpty() || force) {
                calendars = withContext(Dispatchers.IO) { api.calendars() }.sortedWith(compareBy({ !it.primary }, { it.name.lowercase() }))
                visible = calendars.filter { (it.shownInGoogle || it.id in graph.settings.shownCalendars) && it.id !in graph.settings.hiddenCalendars }.map { it.id }.toSet()
            }
            val (from, to) = grid(m)
            val all = coroutineScope {
                calendars.filter { it.id in visible }.map { c -> async(Dispatchers.IO) { api.events(c, from, to) } }.awaitAll().flatten()
            }
            // After a change other months may be out of date too, so they are read again when shown.
            events = (if (force) emptyMap() else events) + (m to all)
            loading = false
        }
    }

    fun toggle(c: CalendarInfo, vm: MailViewModel) {
        val s = graph.settings
        if (c.id in visible) {
            visible = visible - c.id
            s.hiddenCalendars = s.hiddenCalendars + c.id
            s.shownCalendars = s.shownCalendars - c.id
        } else {
            visible = visible + c.id
            s.hiddenCalendars = s.hiddenCalendars - c.id
            s.shownCalendars = s.shownCalendars + c.id
            load(vm, force = true)
        }
    }

    fun save(d: EventDraft, vm: MailViewModel, done: () -> Unit) {
        d.problem()?.let { vm.note(it); return }
        loading = true
        vm.attempt({ loading = false; vm.note("Not saved. $it") }) {
            withContext(Dispatchers.IO) { api.save(d) }
            loading = false
            done()
            vm.note(if (d.eventId == null) "Event created" else "Event saved")
            day = d.startDate
            month = YearMonth.from(day)
            load(vm, force = true)
        }
    }

    fun quickAdd(text: String, vm: MailViewModel) = vm.attempt {
        val e = withContext(Dispatchers.IO) { api.quickAdd(text) }
        vm.note("Added ${e.title}")
        day = e.start.date
        month = YearMonth.from(day)
        load(vm, force = true)
    }

    fun delete(e: Event, vm: MailViewModel, done: () -> Unit) = vm.attempt {
        withContext(Dispatchers.IO) { api.delete(e) }
        done()
        vm.note("Event deleted")
        load(vm, force = true)
    }

    fun respond(e: Event, status: String, vm: MailViewModel, done: (Event) -> Unit) = vm.attempt {
        val changed = withContext(Dispatchers.IO) { api.respond(e, status) }
        done(changed)
        vm.note("Answer sent: " + answer(status))
        load(vm, force = true)
    }

    suspend fun byUid(uid: String): Event? = if (uid.isEmpty()) null else withContext(Dispatchers.IO) { api.byUid(uid) }

    fun clear() {
        events = emptyMap(); calendars = emptyList(); visible = emptySet(); error = null; loading = false
        month = YearMonth.now(); day = LocalDate.now()
    }

    companion object {
        fun firstDayOfWeek(): DayOfWeek = WeekFields.of(Locale.getDefault()).firstDayOfWeek

        /** First and last day of the month view, whole weeks included. */
        fun grid(m: YearMonth, first: DayOfWeek = firstDayOfWeek()): Pair<LocalDate, LocalDate> {
            val from = m.atDay(1).with(TemporalAdjusters.previousOrSame(first))
            val to = m.atEndOfMonth().with(TemporalAdjusters.nextOrSame(first.minus(1)))
            return from to to
        }

        fun answer(status: String?) = when (status) {
            "accepted" -> "Yes"
            "tentative" -> "Maybe"
            "declined" -> "No"
            else -> "Not answered"
        }
    }
}
