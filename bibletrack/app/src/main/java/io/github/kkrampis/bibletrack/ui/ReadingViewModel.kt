package io.github.kkrampis.bibletrack.ui

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.kkrampis.bibletrack.data.Bible
import io.github.kkrampis.bibletrack.data.Book
import io.github.kkrampis.bibletrack.data.Progress
import io.github.kkrampis.bibletrack.data.Ref
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.time.LocalDate

/**
 * Holds the reading progress and saves it to a JSON file in the app's private storage after
 * every change. Screens read [revision] so that they redraw when progress changes.
 */
class ReadingViewModel(app: Application) : AndroidViewModel(app) {
    private val file = File(app.filesDir, "progress.json")
    private val saveLock = Mutex()

    var progress: Progress = load()
        private set

    /** Bumped after every change; reading it subscribes a composable to changes. */
    var revision by mutableIntStateOf(0)
        private set

    var message by mutableStateOf<String?>(null)

    val books: List<Book>
        get() = if (progress.includeApocrypha) Bible.books else Bible.books.filter { it.section != io.github.kkrampis.bibletrack.data.Section.APOCRYPHA }

    private fun load(): Progress = try {
        if (file.exists()) Progress.fromJson(JSONObject(file.readText())) else Progress()
    } catch (e: Exception) {
        // Keep a copy of a file we could not read rather than overwrite it.
        file.copyTo(File(file.parentFile, "progress-unreadable-${System.currentTimeMillis()}.json"), overwrite = true)
        Progress()
    }

    private fun changed() {
        revision++
        val json = progress.toJson().toString()
        viewModelScope.launch(Dispatchers.IO) {
            saveLock.withLock {
                val tmp = File(file.parentFile, "progress.json.tmp")
                tmp.writeText(json)
                if (!tmp.renameTo(file)) { file.writeText(json); tmp.delete() }
            }
        }
    }

    private fun touch(book: Book, chapter: Int) {
        progress.lastBookId = book.id
        progress.lastChapter = chapter
    }

    fun toggleVerse(book: Book, chapter: Int, verse: Int) {
        val nowRead = !progress.isRead(book, chapter, verse)
        val r = Ref(chapter, verse)
        progress.setRange(book, r, r, nowRead)
        if (nowRead) progress.addLog(Progress.today(), book, r, r)
        touch(book, chapter)
        changed()
    }

    /** Marks verses 1 to [verse] of a chapter as read ("read up to here"). */
    fun readUpTo(book: Book, chapter: Int, verse: Int) {
        val from = Ref(chapter, 1)
        val to = Ref(chapter, verse)
        if (progress.setRange(book, from, to, true) > 0) progress.addLog(Progress.today(), book, from, to)
        touch(book, chapter)
        changed()
    }

    fun setChapter(book: Book, chapter: Int, value: Boolean) {
        val changedCount = progress.setChapter(book, chapter, value)
        if (value && changedCount > 0) progress.addLog(Progress.today(), book, Ref(chapter, 1), Ref(chapter, book.versesIn(chapter)))
        touch(book, chapter)
        changed()
    }

    fun setBook(book: Book, value: Boolean) {
        val changedCount = progress.setBook(book, value)
        if (value && changedCount > 0) {
            progress.addLog(Progress.today(), book, Ref(1, 1), Ref(book.chapters, book.versesIn(book.chapters)))
        }
        changed()
    }

    /** Logs a reading entered by hand: marks the passage read and adds it to the log on [date]. */
    fun logReading(book: Book, from: Ref, to: Ref, date: LocalDate) {
        progress.setRange(book, from, to, true)
        progress.addLog(date, book, from, to)
        progress.log.sortBy { it.date }
        touch(book, to.chapter)
        changed()
    }

    fun removeLog(id: Long) {
        progress.removeLog(id)
        changed()
    }

    fun setIncludeApocrypha(value: Boolean) {
        progress.includeApocrypha = value
        changed()
    }

    fun resetAll() {
        val keepApocrypha = progress.includeApocrypha
        progress.clearAll()
        progress.includeApocrypha = keepApocrypha
        changed()
        message = "All progress cleared"
    }

    fun export(uri: Uri) {
        val json = progress.toJson().toString(2)
        viewModelScope.launch {
            message = try {
                withContext(Dispatchers.IO) {
                    getApplication<Application>().contentResolver.openOutputStream(uri, "wt")!!.use { it.write(json.toByteArray()) }
                }
                "Backup saved"
            } catch (e: Exception) {
                "Could not save the backup: ${e.message}"
            }
        }
    }

    fun import(uri: Uri) {
        viewModelScope.launch {
            try {
                val text = withContext(Dispatchers.IO) {
                    getApplication<Application>().contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() }
                }
                progress = Progress.fromJson(JSONObject(text))
                changed()
                message = "Backup restored"
            } catch (e: Exception) {
                message = "That file is not a Bible reading backup"
            }
        }
    }
}
