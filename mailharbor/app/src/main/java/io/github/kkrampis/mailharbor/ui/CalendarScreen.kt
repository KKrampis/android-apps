package io.github.kkrampis.mailharbor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.kkrampis.mailharbor.calendar.Event
import io.github.kkrampis.mailharbor.calendar.EventTime
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalendarTopBar(vm: MailViewModel, c: CalendarViewModel) {
    var menu by remember { mutableStateOf(false) }
    var quick by remember { mutableStateOf(false) }
    TopAppBar(
        title = { Text(c.month.format(DateTimeFormatter.ofPattern(if (c.month.year == LocalDate.now().year) "MMMM" else "MMMM yyyy"))) },
        actions = {
            IconButton({ c.show(c.month.minusMonths(1), vm) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous month") }
            IconButton({ c.show(c.month.plusMonths(1), vm) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next month") }
            IconButton({ c.show(YearMonth.now(), vm) }) { Icon(Icons.Default.Today, "Today") }
            IconButton({ quick = true }) { Icon(Icons.Default.Bolt, "Quick add") }
            Box {
                IconButton({ menu = true }) { Icon(Icons.Default.Checklist, "Choose calendars") }
                DropdownMenu(menu, { menu = false }) {
                    c.calendars.forEach { cal ->
                        DropdownMenuItem(
                            { Text(cal.name, maxLines = 1, overflow = TextOverflow.Ellipsis) }, { c.toggle(cal, vm) },
                            leadingIcon = { Checkbox(cal.id in c.visible, null, colors = CheckboxDefaults.colors(checkedColor = parseColor(cal.color, MaterialTheme.colorScheme.primary))) },
                        )
                    }
                    DropdownMenuItem({ Text("Refresh") }, { menu = false; c.load(vm, force = true) }, leadingIcon = { Icon(Icons.Default.Refresh, null) })
                }
            }
        },
    )
    if (quick) {
        var text by remember { mutableStateOf("") }
        AlertDialog(
            { quick = false },
            title = { Text("Quick add") },
            text = { OutlinedTextField(text, { text = it }, placeholder = { Text("Lunch with Maria Friday 1pm") }, supportingText = { Text("Google works out the date and time.") }) },
            confirmButton = { TextButton({ quick = false; c.quickAdd(text.trim(), vm) }, enabled = text.isNotBlank()) { Text("Add") } },
            dismissButton = { TextButton({ quick = false }) { Text("Cancel") } },
        )
    }
}

@Composable
fun CalendarPane(vm: MailViewModel, c: CalendarViewModel) {
    val today = LocalDate.now()
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
        item { Box(Modifier.fillMaxWidth().height(4.dp)) { if (c.loading) LinearProgressIndicator(Modifier.fillMaxWidth()) } }
        item { MonthGrid(vm, c, today) }
        c.error?.let { e ->
            item {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(e, Modifier.weight(1f), color = MaterialTheme.colorScheme.error)
                    TextButton({ c.load(vm, force = true) }) { Text("Retry") }
                }
            }
        }
        val list = c.on(c.day)
        item {
            Text(
                (if (c.day == today) "Today, " else "") + formatDay(c.day), Modifier.padding(start = 16.dp, top = 16.dp, bottom = 8.dp),
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
            )
        }
        if (list.isEmpty() && !c.loading && c.error == null) item { Text("Nothing planned.", Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(list, key = { it.calendarId + it.id }) { e -> EventRow(e) { vm.go(Screen.EventDetail(e)) } }
    }
}

@Composable
private fun MonthGrid(vm: MailViewModel, c: CalendarViewModel, today: LocalDate) {
    val first = CalendarViewModel.firstDayOfWeek()
    val (from, to) = CalendarViewModel.grid(c.month)
    Column(Modifier.padding(horizontal = 8.dp)) {
        Row {
            for (i in 0L..6L) Text(
                first.plus(i).getDisplayName(TextStyle.SHORT, Locale.getDefault()), Modifier.weight(1f), textAlign = TextAlign.Center,
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        var week = from
        while (week <= to) {
            Row {
                for (i in 0L..6L) {
                    val d = week.plusDays(i)
                    // Days outside the month are part of its download too.
                    val events = c.events[c.month].orEmpty().filter { it.covers(d) && it.calendarId in c.visible }
                    val chosen = d == c.day
                    Column(
                        Modifier.weight(1f).height(52.dp).padding(2.dp).clip(RoundedCornerShape(12.dp))
                            .background(if (chosen) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                            .then(if (d == today) Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(12.dp)) else Modifier)
                            .clickable { c.select(d, vm) }
                            .semantics { contentDescription = "${formatDay(d)}, ${events.size} events" },
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            "${d.dayOfMonth}", fontWeight = if (d == today) FontWeight.Bold else null,
                            color = if (YearMonth.from(d) == c.month) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline,
                        )
                        Row(Modifier.height(8.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                            events.map { it.color }.distinct().take(3).forEach { Box(Modifier.size(6.dp).background(parseColor(it, MaterialTheme.colorScheme.primary), CircleShape)) }
                        }
                    }
                }
            }
            week = week.plusWeeks(1)
        }
    }
}

@Composable
private fun EventRow(e: Event, open: () -> Unit) {
    val declined = e.myStatus == "declined"
    Row(Modifier.fillMaxWidth().clickable(onClick = open).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.width(76.dp)) {
            val s = e.start
            val t = e.end
            if (s is EventTime.At) {
                Text(formatTime(s.time.toLocalTime()), style = MaterialTheme.typography.labelLarge)
                if (t is EventTime.At) Text(formatTime(t.time.toLocalTime()), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else Text("All day", style = MaterialTheme.typography.labelLarge)
        }
        Box(Modifier.width(4.dp).height(40.dp).background(parseColor(e.color, MaterialTheme.colorScheme.primary), CircleShape))
        Column(Modifier.padding(start = 12.dp)) {
            Text(e.title, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (declined) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.onSurface)
            val under = listOfNotNull(e.location.ifBlank { null }, if (declined) "Declined" else if (e.myStatus == "needsAction") "Waiting for your answer" else null)
            if (under.isNotEmpty()) Text(under.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
