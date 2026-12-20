package io.github.kkrampis.bibletrack.ui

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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.kkrampis.bibletrack.data.Bible
import io.github.kkrampis.bibletrack.data.Book

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChapterScreen(
    vm: ReadingViewModel,
    book: Book,
    chapter: Int,
    onBack: () -> Unit,
    goTo: (Book, Int) -> Unit,
) {
    @Suppress("UNUSED_VARIABLE") val rev = vm.revision
    val p = vm.progress
    val haptics = LocalHapticFeedback.current
    val total = book.versesIn(chapter)
    val read = p.readInChapter(book, chapter)
    val books = vm.books

    val prev: Pair<Book, Int>? = if (chapter > 1) book to chapter - 1 else Bible.previous(book, books)?.let { it to it.chapters }
    val next: Pair<Book, Int>? = if (chapter < book.chapters) book to chapter + 1 else Bible.next(book, books)?.let { it to 1 }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(if (book.chapters == 1) book.name else "${book.name} $chapter", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "$read of $total verses read",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
        bottomBar = {
            BottomAppBar {
                TextButton(onClick = { prev?.let { goTo(it.first, it.second) } }, enabled = prev != null) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, null)
                    Text(prev?.let { shortRef(it.first, it.second) } ?: "Previous", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { next?.let { goTo(it.first, it.second) } }, enabled = next != null) {
                    Text(next?.let { shortRef(it.first, it.second) } ?: "Next", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
                }
            }
        },
    ) { padding ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(52.dp),
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp,
                top = padding.calculateTopPadding(),
                bottom = padding.calculateBottomPadding() + 16.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(Modifier.padding(bottom = 8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                vm.setChapter(book, chapter, true)
                                // Finishing a chapter moves straight on to the next one.
                                next?.let { goTo(it.first, it.second) }
                            },
                            enabled = read < total,
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Default.DoneAll, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Chapter read")
                        }
                        OutlinedButton(onClick = { vm.setChapter(book, chapter, false) }, enabled = read > 0) {
                            Text("Clear")
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Tap a verse to mark it read or unread. Long-press a verse to mark everything up to it.",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items((1..total).toList(), key = { it }) { v ->
                VerseCell(
                    verse = v,
                    read = p.isRead(book, chapter, v),
                    onClick = { vm.toggleVerse(book, chapter, v) },
                    onLongClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        vm.readUpTo(book, chapter, v)
                    },
                )
            }
        }
    }
}

private fun shortRef(book: Book, chapter: Int) = if (book.chapters == 1) book.name else "${book.name} $chapter"
