package io.github.kkrampis.mailharbor.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.net.Uri
import android.text.format.DateFormat
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.kkrampis.mailharbor.calendar.Event
import io.github.kkrampis.mailharbor.calendar.EventDraft
import io.github.kkrampis.mailharbor.calendar.Repeat
import io.github.kkrampis.mailharbor.mail.Address
import io.github.kkrampis.mailharbor.mail.Addresses
import io.github.kkrampis.mailharbor.mail.Html
import io.github.kkrampis.mailharbor.mail.Outgoing
import java.time.LocalDate
import java.time.LocalTime

@Composable
fun EventDetailScreen(vm: MailViewModel, compose: ComposeViewModel, c: CalendarViewModel, start: Event) {
    var e by remember(start) { mutableStateOf(start) }
    var deleting by remember { mutableStateOf(false) }
    val context = LocalContext.current
    Scaffold(topBar = {
        BackBar("", { vm.back() }) {
            if (e.guests.any { !it.self }) IconButton({
                compose.start(Outgoing(e.guests.filter { !it.self }.map { Address(it.name, it.email) }, subject = e.title))
                vm.go(Screen.Compose)
            }) { Icon(Icons.Default.Mail, "Email the guests") }
            if (e.canEdit) {
                IconButton({ vm.back(); vm.go(Screen.EventEdit(EventDraft.from(e))) }) { Icon(Icons.Default.Edit, "Edit") }
                IconButton({ deleting = true }) { Icon(Icons.Default.Delete, "Delete") }
            }
        }
    }) { padding ->
        Column(Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(e.title, style = MaterialTheme.typography.headlineSmall)
            Line(Icons.Default.Schedule) { Text(formatRange(e.start, e.end) + if (e.recurring) "\nPart of a repeating event" else "") }
            c.calendars.firstOrNull { it.id == e.calendarId }?.let { Line(Icons.Default.CalendarMonth) { Text(it.name) } }
            e.meetLink?.let { link -> Line(Icons.Default.Videocam) { Button({ context.browse(link) }) { Text("Join video call") } } }
            if (e.location.isNotBlank()) Line(Icons.Default.Place) {
                Column {
                    Text(e.location)
                    TextButton({ context.browse(if (e.location.startsWith("http")) e.location else "geo:0,0?q=" + Uri.encode(e.location)) }, contentPadding = PaddingValues(0.dp)) { Text(if (e.location.startsWith("http")) "Open link" else "Open map") }
                }
            }
            if (e.myStatus != null && e.guests.size > 1) Column {
                Text("Going?", fontWeight = FontWeight.SemiBold)
                AnswerButtons(e.myStatus) { c.respond(e, it, vm) { changed -> e = changed } }
            }
            if (e.guests.isNotEmpty()) Line(Icons.Default.People) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    e.guests.forEach { g -> Text("${g.display}${if (g.organizer) " (organizer)" else ""}: ${CalendarViewModel.answer(g.status)}") }
                }
            }
            if (e.description.isNotBlank()) Line(Icons.Default.Notes) {
                val color = MaterialTheme.colorScheme.primary
                val text = remember(e.description) { linkify(if ('<' in e.description) Html.toText(e.description) else e.description, color) }
                SelectionContainer { Text(text) }
            }
            e.webLink?.let { TextButton({ context.browse(it) }) { Text("Open in Google Calendar") } }
        }
    }
    if (deleting) Confirm(
        "Delete this event?",
        (if (e.recurring) "Only this day of the repeating event is deleted. " else "") + if (e.guests.any { !it.self }) "The guests are told." else "It is removed from Google Calendar.",
        "Delete", { deleting = false },
    ) { c.delete(e, vm) { if (vm.screens.last() is Screen.EventDetail) vm.back() } }
}

@Composable
private fun Line(icon: ImageVector, content: @Composable () -> Unit) = Row {
    Icon(icon, null, Modifier.padding(end = 16.dp, top = 2.dp).size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    content()
}

@Composable
fun EventEditScreen(vm: MailViewModel, c: CalendarViewModel, start: EventDraft) {
    val writable = c.calendars.filter { it.canWrite }
    var d by remember(start) { mutableStateOf(start) }
    var guests by remember(start) { mutableStateOf(start.guests.joinToString(", ")) }
    LaunchedEffect(writable.size) { if (d.calendarId == "primary") writable.firstOrNull { it.primary }?.let { d = d.copy(calendarId = it.id) } }
    fun save() {
        val people = Addresses.parse(guests).map { it.email }
        people.firstOrNull { !Addresses.isValid(it) }?.let { vm.note("\"$it\" is not an email address."); return }
        c.save(d.copy(guests = people), vm) { if (vm.screens.last() is Screen.EventEdit) vm.back() }
    }
    Scaffold(topBar = {
        BackBar(if (d.eventId == null) "New event" else "Edit event", { vm.back() }) {
            TextButton({ save() }, enabled = !c.loading) { Text(if (c.loading) "Saving…" else "Save") }
        }
    }) { padding ->
        Column(Modifier.padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(d.title, { d = d.copy(title = it) }, Modifier.fillMaxWidth(), label = { Text("Title") }, singleLine = true)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("All day", Modifier.weight(1f))
                Switch(d.allDay, { d = d.copy(allDay = it) })
            }
            Moment("Starts", d.startDate, d.startTime, d.allDay, { day ->
                // Moving the start keeps the length.
                val shift = java.time.temporal.ChronoUnit.DAYS.between(d.startDate, day)
                d = d.copy(startDate = day, endDate = d.endDate.plusDays(shift))
            }) { t ->
                val length = java.time.Duration.between(d.startDate.atTime(d.startTime), d.endDate.atTime(d.endTime))
                val end = d.startDate.atTime(t).plus(length)
                d = d.copy(startTime = t, endDate = end.toLocalDate(), endTime = end.toLocalTime())
            }
            Moment("Ends", d.endDate, d.endTime, d.allDay, { d = d.copy(endDate = it) }) { d = d.copy(endTime = it) }
            d.problem()?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (d.eventId == null) Choice("Repeats", d.repeat.title, Repeat.entries.map { it.title }) { d = d.copy(repeat = Repeat.entries[it]) }
            if (d.eventId == null && writable.size > 1) {
                val chosen = writable.firstOrNull { it.id == d.calendarId } ?: writable.first()
                Choice("Calendar", chosen.name, writable.map { it.name }) { d = d.copy(calendarId = writable[it].id) }
            }
            OutlinedTextField(d.location, { d = d.copy(location = it) }, Modifier.fillMaxWidth(), label = { Text("Place") }, singleLine = true)
            OutlinedTextField(guests, { guests = it }, Modifier.fillMaxWidth(), label = { Text("Guests (emails, with commas)") }, supportingText = { Text("Guests get an invitation by email.") })
            OutlinedTextField(d.description, { d = d.copy(description = it) }, Modifier.fillMaxWidth(), label = { Text("Notes") }, minLines = 3)
        }
    }
}

@Composable
private fun Moment(name: String, date: LocalDate, time: LocalTime, allDay: Boolean, setDate: (LocalDate) -> Unit, setTime: (LocalTime) -> Unit) {
    val context = LocalContext.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(name, Modifier.weight(1f))
        OutlinedButton({ DatePickerDialog(context, { _, y, m, day -> setDate(LocalDate.of(y, m + 1, day)) }, date.year, date.monthValue - 1, date.dayOfMonth).show() }) { Text(formatDay(date)) }
        if (!allDay) OutlinedButton({ TimePickerDialog(context, { _, h, m -> setTime(LocalTime.of(h, m)) }, time.hour, time.minute, DateFormat.is24HourFormat(context)).show() }) { Text(formatTime(time)) }
    }
}
