package io.github.kkrampis.bibletrack.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.kkrampis.bibletrack.data.Bible
import io.github.kkrampis.bibletrack.data.Book
import io.github.kkrampis.bibletrack.data.Progress
import io.github.kkrampis.bibletrack.data.Ref
import io.github.kkrampis.bibletrack.data.passageLabel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Enter a passage read, such as Genesis 1:1 to 3:24, on any day. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LogReadingDialog(vm: ReadingViewModel, onDismiss: () -> Unit) {
    val p = vm.progress
    val books = vm.books
    val startBook = p.lastBookId?.let { Bible.book(it) }?.takeIf { it in books && !p.isBookComplete(it) }
        ?: books.firstOrNull { !p.isBookComplete(it) } ?: books.first()

    var bookId by rememberSaveable { mutableStateOf(startBook.id) }
    val book = Bible.book(bookId) ?: startBook
    val start = p.firstUnread(book) ?: Ref(1, 1)
    var fromCh by rememberSaveable(bookId) { mutableStateOf(start.chapter.toString()) }
    var fromV by rememberSaveable(bookId) { mutableStateOf(start.verse.toString()) }
    var toCh by rememberSaveable(bookId) { mutableStateOf(start.chapter.toString()) }
    var toV by rememberSaveable(bookId) { mutableStateOf(book.versesIn(start.chapter).toString()) }
    var dateEpochDay by rememberSaveable { mutableStateOf(Progress.today().toEpochDay()) }
    var pickDate by remember { mutableStateOf(false) }
    var bookMenu by remember { mutableStateOf(false) }

    val from = parse(book, fromCh, fromV)
    val to = parse(book, toCh, toV)
    val error = when {
        from == null -> "Start must be a chapter 1–${book.chapters} and a verse in it"
        to == null -> "End must be a chapter 1–${book.chapters} and a verse in it"
        to < from -> "End comes before the start"
        else -> null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Log a reading") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ExposedDropdownMenuBox(expanded = bookMenu, onExpandedChange = { bookMenu = it }) {
                    OutlinedTextField(
                        value = book.name,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Book") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = bookMenu) },
                        modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable),
                    )
                    ExposedDropdownMenu(
                        expanded = bookMenu,
                        onDismissRequest = { bookMenu = false },
                        modifier = Modifier.heightIn(max = 360.dp),
                    ) {
                        for (b in books) {
                            DropdownMenuItem(text = { Text(b.name) }, onClick = { bookId = b.id; bookMenu = false })
                        }
                    }
                }
                if (book.chapters == 1) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NumberField("From verse", fromV, { fromV = it }, Modifier.weight(1f))
                        NumberField("To verse", toV, { toV = it }, Modifier.weight(1f))
                    }
                } else {
                    Text("From", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NumberField("Chapter", fromCh, { fromCh = it }, Modifier.weight(1f))
                        NumberField("Verse", fromV, { fromV = it }, Modifier.weight(1f))
                    }
                    Text("To", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NumberField("Chapter", toCh, {
                            toCh = it
                            // Default the end verse to the end of the new chapter.
                            it.toIntOrNull()?.takeIf { c -> c in 1..book.chapters }?.let { c -> toV = book.versesIn(c).toString() }
                        }, Modifier.weight(1f))
                        NumberField("Verse", toV, { toV = it }, Modifier.weight(1f))
                    }
                }
                OutlinedButton(onClick = { pickDate = true }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.CalendarMonth, null)
                    Text(
                        "  " + LocalDate.ofEpochDay(dateEpochDay).let {
                            if (it == Progress.today()) "Today" else it.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
                        },
                    )
                }
                Text(
                    error ?: "${passageLabel(book, from!!, to!!)} · ${book.index(to.chapter, to.verse) - book.index(from.chapter, from.verse) + 1} verses",
                    color = if (error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = error == null,
                onClick = {
                    vm.logReading(book, from!!, to!!, LocalDate.ofEpochDay(dateEpochDay))
                    onDismiss()
                },
            ) { Text("Log") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )

    if (pickDate) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = LocalDate.ofEpochDay(dateEpochDay).atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { pickDate = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let {
                        dateEpochDay = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toEpochDay()
                    }
                    pickDate = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { pickDate = false }) { Text("Cancel") } },
        ) { DatePicker(state) }
    }
}

@Composable
private fun NumberField(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier) {
    OutlinedTextField(
        value = value,
        onValueChange = { s -> onChange(s.filter { it.isDigit() }.take(3)) },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = modifier,
    )
}

private fun parse(book: Book, ch: String, v: String): Ref? {
    val c = (if (book.chapters == 1) 1 else ch.toIntOrNull()) ?: return null
    val verse = v.toIntOrNull() ?: return null
    val r = Ref(c, verse)
    return if (Progress.valid(book, r)) r else null
}
