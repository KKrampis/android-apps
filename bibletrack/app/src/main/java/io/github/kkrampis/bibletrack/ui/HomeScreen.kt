package io.github.kkrampis.bibletrack.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.kkrampis.bibletrack.data.Bible
import io.github.kkrampis.bibletrack.data.Book
import io.github.kkrampis.bibletrack.data.Progress
import io.github.kkrampis.bibletrack.data.Section

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    vm: ReadingViewModel,
    openBook: (Book) -> Unit,
    openChapter: (Book, Int) -> Unit,
    openHistory: () -> Unit,
) {
    @Suppress("UNUSED_VARIABLE") val rev = vm.revision
    val p = vm.progress
    var menu by remember { mutableStateOf(false) }
    var confirmReset by remember { mutableStateOf(false) }
    var logOpen by rememberSaveable { mutableStateOf(false) }
    val collapsed = remember { mutableStateMapOf<Section, Boolean>() }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) vm.export(uri)
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.import(uri)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("BibleTrack") },
                actions = {
                    IconButton(onClick = openHistory) { Icon(Icons.Default.History, "Reading log") }
                    IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "More") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text("Include the Apocrypha") },
                            trailingIcon = { Checkbox(checked = p.includeApocrypha, onCheckedChange = null) },
                            onClick = { vm.setIncludeApocrypha(!p.includeApocrypha) },
                        )
                        DropdownMenuItem(text = { Text("Back up progress…") }, onClick = {
                            menu = false
                            exportLauncher.launch("bible-reading-${Progress.today()}.json")
                        })
                        DropdownMenuItem(text = { Text("Restore a backup…") }, onClick = {
                            menu = false
                            importLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
                        })
                        DropdownMenuItem(text = { Text("Clear all progress…") }, onClick = {
                            menu = false
                            confirmReset = true
                        })
                    }
                },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { logOpen = true },
                icon = { Icon(Icons.Default.Add, null) },
                text = { Text("Log reading") },
            )
        },
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(
                top = padding.calculateTopPadding(),
                bottom = padding.calculateBottomPadding() + 88.dp,
            ),
        ) {
            item { SummaryCard(vm, openChapter) }
            for (section in Section.entries) {
                if (section == Section.APOCRYPHA && !p.includeApocrypha) continue
                val books = Bible.books(section)
                val isCollapsed = collapsed[section] == true
                stickyHeader(key = section.name) {
                    SectionHeader(section, books, p, isCollapsed) { collapsed[section] = !isCollapsed }
                }
                if (!isCollapsed) {
                    items(books, key = { it.id }) { book -> BookRow(book, p) { openBook(book) } }
                }
            }
        }
    }

    if (logOpen) {
        LogReadingDialog(vm, onDismiss = { logOpen = false })
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("Clear all progress?") },
            text = { Text("Every verse marked as read and the whole reading log will be removed. Back up first if you might want them again.") },
            confirmButton = {
                TextButton(onClick = { confirmReset = false; vm.resetAll() }) { Text("Clear") }
            },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun SummaryCard(vm: ReadingViewModel, openChapter: (Book, Int) -> Unit) {
    val p = vm.progress
    val books = vm.books
    val (readVerses, totalVerses) = p.totals(books)
    val chaptersDone = books.sumOf { p.chaptersComplete(it) }
    val chaptersTotal = books.sumOf { it.chapters }
    val booksDone = books.count { p.isBookComplete(it) }
    val streak = p.streak(Progress.today())
    val fraction = if (totalVerses == 0) 0f else readVerses.toFloat() / totalVerses

    Card(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(percent(fraction), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text("of the whole Bible read", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 6.dp))
            }
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth().height(8.dp), drawStopIndicator = {})
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Stat("Verses", "%,d / %,d".format(readVerses, totalVerses))
                Stat("Chapters", "%,d / %,d".format(chaptersDone, chaptersTotal))
                Stat("Books", "$booksDone / ${books.size}")
                Stat("Streak", if (streak == 1) "1 day" else "$streak days")
            }
            val last = p.lastBookId?.let { Bible.book(it) }
            if (last != null && last in books) {
                Spacer(Modifier.height(12.dp))
                // Continue where the user left off: the chapter they were in, or the next one once it is finished.
                var book: Book = last
                var chapter = p.lastChapter.coerceIn(1, last.chapters)
                if (p.readInChapter(book, chapter) == book.versesIn(chapter)) {
                    if (chapter < book.chapters) chapter++ else Bible.next(book, books)?.let { book = it; chapter = 1 }
                }
                FilledTonalButton(onClick = { openChapter(book, chapter) }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.AutoMirrored.Filled.MenuBook, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Continue: ${book.name} $chapter")
                }
            }
        }
    }
}

@Composable
private fun Stat(label: String, value: String) {
    Column {
        Text(value, style = MaterialTheme.typography.titleSmall)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SectionHeader(section: Section, books: List<Book>, p: Progress, collapsed: Boolean, onToggle: () -> Unit) {
    val (read, total) = p.totals(books)
    Row(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .clickable(onClick = onToggle)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(section.title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            Text(
                "${books.count { p.isBookComplete(it) }} of ${books.size} books · ${percent(read.toFloat() / total)}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(if (collapsed) Icons.Default.ExpandMore else Icons.Default.ExpandLess, if (collapsed) "Show books" else "Hide books")
    }
}

@Composable
private fun BookRow(book: Book, p: Progress, onClick: () -> Unit) {
    val read = p.readInBook(book)
    val fraction = read.toFloat() / book.totalVerses
    val done = read == book.totalVerses
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(book.name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Text(
                    "${p.chaptersComplete(book)}/${book.chapters} ch · ${percent(fraction)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = { fraction },
                modifier = Modifier.fillMaxWidth().height(4.dp),
                color = if (done) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                drawStopIndicator = {},
            )
        }
        Spacer(Modifier.width(12.dp))
        Icon(
            Icons.Default.CheckCircle,
            contentDescription = if (done) "Finished" else null,
            tint = if (done) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.outlineVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}

fun percent(f: Float): String {
    if (f <= 0f) return "0%"
    if (f >= 1f) return "100%"
    val pct = f * 100
    return if (pct < 1f) "<1%" else if (pct > 99f) "99%" else "${pct.toInt()}%"
}

/**
 * "3 of 50 chapters · 1,234 of 1,533 verses · 80%". The percentage is added after formatting,
 * because a "%" inside a format string would be read as a format specifier and throw.
 */
fun bookSummary(chaptersDone: Int, chapters: Int, versesRead: Int, verses: Int): String =
    "$chaptersDone of $chapters chapters · " + "%,d of %,d verses".format(versesRead, verses) +
        " · " + percent(if (verses == 0) 0f else versesRead.toFloat() / verses)
