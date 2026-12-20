package io.github.kkrampis.bibletrack

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import io.github.kkrampis.bibletrack.data.Bible
import io.github.kkrampis.bibletrack.ui.BibleTrackTheme
import io.github.kkrampis.bibletrack.ui.BookScreen
import io.github.kkrampis.bibletrack.ui.ChapterScreen
import io.github.kkrampis.bibletrack.ui.HistoryScreen
import io.github.kkrampis.bibletrack.ui.HomeScreen
import io.github.kkrampis.bibletrack.ui.ReadingViewModel

/** Screens, kept as a back stack of short strings so it survives rotation. */
private sealed interface Screen {
    data object Home : Screen
    data object History : Screen
    data class BookView(val bookId: String) : Screen
    data class Chapter(val bookId: String, val chapter: Int) : Screen

    fun encode(): String = when (this) {
        Home -> "h"
        History -> "l"
        is BookView -> "b:$bookId"
        is Chapter -> "c:$bookId:$chapter"
    }

    companion object {
        fun decode(s: String): Screen {
            val parts = s.split(':')
            return when (parts[0]) {
                "l" -> History
                "b" -> BookView(parts[1])
                "c" -> Chapter(parts[1], parts[2].toInt())
                else -> Home
            }
        }
    }
}

class MainActivity : ComponentActivity() {
    private val vm: ReadingViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            BibleTrackTheme {
                val stack = rememberSaveable(
                    saver = listSaver(save = { list -> list.map { it.encode() } }, restore = { saved -> mutableStateListOf(*saved.map(Screen::decode).toTypedArray()) }),
                ) { mutableStateListOf<Screen>(Screen.Home) }
                val back = { if (stack.size > 1) stack.removeAt(stack.lastIndex) }
                BackHandler(enabled = stack.size > 1) { back() }

                val message = vm.message
                LaunchedEffect(message) {
                    if (message != null) {
                        Toast.makeText(this@MainActivity, message, Toast.LENGTH_SHORT).show()
                        vm.message = null
                    }
                }

                when (val screen = stack.last()) {
                    Screen.Home -> HomeScreen(
                        vm,
                        openBook = { stack.add(Screen.BookView(it.id)) },
                        openChapter = { b, c -> stack.add(Screen.BookView(b.id)); stack.add(Screen.Chapter(b.id, c)) },
                        openHistory = { stack.add(Screen.History) },
                    )
                    Screen.History -> HistoryScreen(vm, onBack = { back() })
                    is Screen.BookView -> {
                        val book = Bible.book(screen.bookId)
                        if (book == null) back() else BookScreen(vm, book, onBack = { back() }, openChapter = { stack.add(Screen.Chapter(book.id, it)) })
                    }
                    is Screen.Chapter -> {
                        val book = Bible.book(screen.bookId)
                        if (book == null || screen.chapter !in 1..book.chapters) back()
                        else ChapterScreen(
                            vm, book, screen.chapter,
                            onBack = { back() },
                            goTo = { b, c ->
                                // Replace the chapter (and the book under it, when moving to another book).
                                stack.removeAt(stack.lastIndex)
                                if (b.id != book.id && stack.lastOrNull() == Screen.BookView(book.id)) {
                                    stack.removeAt(stack.lastIndex)
                                    stack.add(Screen.BookView(b.id))
                                }
                                stack.add(Screen.Chapter(b.id, c))
                            },
                        )
                    }
                }
            }
        }
    }
}
