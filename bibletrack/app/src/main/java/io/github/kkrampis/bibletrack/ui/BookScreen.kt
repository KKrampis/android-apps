package io.github.kkrampis.bibletrack.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.kkrampis.bibletrack.data.Book

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun BookScreen(vm: ReadingViewModel, book: Book, onBack: () -> Unit, openChapter: (Int) -> Unit) {
    @Suppress("UNUSED_VARIABLE") val rev = vm.revision
    val p = vm.progress
    var menu by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    val read = p.readInBook(book)
    val fraction = read.toFloat() / book.totalVerses

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(book.name) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "More") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Mark the whole book read") }, onClick = {
                            menu = false
                            vm.setBook(book, true)
                        })
                        DropdownMenuItem(text = { Text("Clear this book…") }, onClick = {
                            menu = false
                            confirmClear = true
                        })
                    }
                },
            )
        },
    ) { padding ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(64.dp),
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp,
                top = padding.calculateTopPadding(),
                bottom = padding.calculateBottomPadding() + 16.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(Modifier.padding(bottom = 8.dp)) {
                    Text(
                        "${p.chaptersComplete(book)} of ${book.chapters} chapters · %,d of %,d verses · ${percent(fraction)}".format(read, book.totalVerses),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth().height(6.dp), drawStopIndicator = {})
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Tap a chapter to mark verses. Long-press to mark the whole chapter read, or clear it.",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items((1..book.chapters).toList(), key = { it }) { ch ->
                val readInCh = p.readInChapter(book, ch)
                val total = book.versesIn(ch)
                ProgressCell(
                    label = ch.toString(),
                    fraction = readInCh.toFloat() / total,
                    description = "Chapter $ch, $readInCh of $total verses read",
                    onClick = { openChapter(ch) },
                    onLongClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        vm.setChapter(book, ch, readInCh < total)
                    },
                )
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear ${book.name}?") },
            text = { Text("Every verse of ${book.name} will be marked unread. The reading log is kept.") },
            confirmButton = { TextButton(onClick = { confirmClear = false; vm.setBook(book, false) }) { Text("Clear") } },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
        )
    }
}

/**
 * A square that fills from the bottom as it is read: empty, partly filled, or solid when complete.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ProgressCell(label: String, fraction: Float, description: String, onClick: () -> Unit, onLongClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val done = fraction >= 1f
    Box(
        Modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(10.dp))
            .background(if (done) scheme.primary else scheme.surfaceContainerHighest)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        if (!done && fraction > 0f) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                Box(Modifier.fillMaxWidth().fillMaxHeight(fraction.coerceAtLeast(0.08f)).background(scheme.primaryContainer))
            }
        }
        Text(
            label,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = if (done) FontWeight.Bold else FontWeight.Normal,
            color = if (done) scheme.onPrimary else scheme.onSurface,
        )
    }
}

@Composable
fun VerseCell(verse: Int, read: Boolean, onClick: () -> Unit, onLongClick: () -> Unit) {
    ProgressCell(
        label = verse.toString(),
        fraction = if (read) 1f else 0f,
        description = "Verse $verse, ${if (read) "read" else "not read"}",
        onClick = onClick,
        onLongClick = onLongClick,
    )
}
