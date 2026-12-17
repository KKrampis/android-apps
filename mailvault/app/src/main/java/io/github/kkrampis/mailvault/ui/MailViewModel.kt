package io.github.kkrampis.mailvault.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.kkrampis.mailvault.data.ImportProgress
import io.github.kkrampis.mailvault.data.LabelCount
import io.github.kkrampis.mailvault.data.MailDb
import io.github.kkrampis.mailvault.data.MailReader
import io.github.kkrampis.mailvault.data.MessageRow
import io.github.kkrampis.mailvault.data.Query
import io.github.kkrampis.mailvault.data.Sort
import io.github.kkrampis.mailvault.data.Source
import io.github.kkrampis.mailvault.mail.Attachment
import io.github.kkrampis.mailvault.mail.ParsedMail
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class ListState(
    val rows: List<MessageRow> = emptyList(),
    val total: Int = 0,
    val loading: Boolean = false,
    val endReached: Boolean = false,
)

/** An opened email, or why it could not be opened. */
sealed interface Opened {
    data object Loading : Opened
    data class Ready(val row: MessageRow, val mail: ParsedMail, val threadSize: Int) : Opened
    data class Failed(val message: String) : Opened
}

@OptIn(FlowPreview::class)
class MailViewModel(app: Application) : AndroidViewModel(app) {
    private val db = MailDb.get(app)

    private val _query = MutableStateFlow(Query())
    val query: StateFlow<Query> = _query

    private val _list = MutableStateFlow(ListState(loading = true))
    val list: StateFlow<ListState> = _list

    private val _labels = MutableStateFlow<List<LabelCount>>(emptyList())
    val labels: StateFlow<List<LabelCount>> = _labels

    private val _sources = MutableStateFlow<List<Source>>(emptyList())
    val sources: StateFlow<List<Source>> = _sources

    private val _allCount = MutableStateFlow(0)
    val allCount: StateFlow<Int> = _allCount

    private val _status = MutableStateFlow<String?>(null)
    val status: StateFlow<String?> = _status

    private var pageJob: Job? = null

    init {
        viewModelScope.launch {
            // Reload when the filters change (typing is debounced) or an import adds messages.
            combine(_query.debounce(250), ImportProgress.version) { q, _ -> q }.collectLatest { q ->
                refreshMeta()
                reload(q)
            }
        }
    }

    fun setText(text: String) { _query.value = _query.value.copy(text = text) }
    fun setLabel(label: String?) { _query.value = _query.value.copy(label = label) }
    fun toggleSort() { _query.value = _query.value.copy(sort = if (_query.value.sort == Sort.Newest) Sort.Oldest else Sort.Newest) }
    fun toggleAttachments() { _query.value = _query.value.copy(attachmentsOnly = !_query.value.attachmentsOnly) }
    fun clearStatus() { _status.value = null }

    private suspend fun refreshMeta() = withContext(Dispatchers.IO) {
        _sources.value = db.sources()
        _labels.value = db.labels()
        _allCount.value = db.totalMessages()
    }

    private suspend fun reload(q: Query) {
        pageJob?.cancel()
        _list.value = _list.value.copy(loading = true)
        val (rows, total) = withContext(Dispatchers.IO) {
            try {
                db.messages(q, PAGE, 0) to db.count(q)
            } catch (e: Exception) {
                // A malformed search (FTS syntax) should not crash the list.
                emptyList<MessageRow>() to 0
            }
        }
        _list.value = ListState(rows, total, loading = false, endReached = rows.size < PAGE)
    }

    fun loadMore() {
        val s = _list.value
        if (s.loading || s.endReached || pageJob?.isActive == true) return
        val q = _query.value
        pageJob = viewModelScope.launch {
            val more = withContext(Dispatchers.IO) { runCatching { db.messages(q, PAGE, s.rows.size) }.getOrDefault(emptyList()) }
            if (q != _query.value) return@launch
            _list.value = _list.value.copy(rows = _list.value.rows + more, endReached = more.size < PAGE)
        }
    }

    suspend fun open(id: Long): Opened = withContext(Dispatchers.IO) {
        val row = db.message(id) ?: return@withContext Opened.Failed("This email is no longer in the index.")
        val loc = db.location(id) ?: return@withContext Opened.Failed("This email is no longer in the index.")
        try {
            val mail = MailReader.parse(getApplication(), loc)
            Opened.Ready(row, mail, row.threadId?.let { db.threadSize(it) } ?: 1)
        } catch (e: SecurityException) {
            Opened.Failed("MailVault no longer has access to ${sourceName(row.sourceId)}. Open the file again from Mailbox files.")
        } catch (e: Exception) {
            Opened.Failed(e.message ?: "This email could not be read.")
        }
    }

    suspend fun thread(threadId: String): List<MessageRow> = withContext(Dispatchers.IO) {
        db.messages(Query(threadId = threadId, sort = Sort.Oldest), 1000, 0)
    }

    private fun sourceName(id: Long) = _sources.value.firstOrNull { it.id == id }?.name ?: "the mbox file"

    // ---- Files ----

    /** Writes the raw email to a document the user picked. */
    fun exportEml(id: Long, target: Uri) = viewModelScope.launch(Dispatchers.IO) {
        val result = runCatching {
            val loc = db.location(id) ?: error("Not found")
            val bytes = MailReader.readRaw(getApplication(), loc)
            getApplication<Application>().contentResolver.openOutputStream(target)?.use { it.write(bytes) } ?: error("Can't write there")
        }
        _status.value = result.fold({ "Saved the email" }, { "Couldn't save: ${it.message}" })
    }

    fun saveAttachment(attachment: Attachment, target: Uri) = viewModelScope.launch(Dispatchers.IO) {
        val result = runCatching {
            getApplication<Application>().contentResolver.openOutputStream(target)?.use { it.write(attachment.bytes()) } ?: error("Can't write there")
        }
        _status.value = result.fold({ "Saved ${attachment.name}" }, { "Couldn't save: ${it.message}" })
    }

    /** Opens an attachment in another app, through a temporary copy. */
    fun openAttachment(context: Context, attachment: Attachment) = viewModelScope.launch {
        val uri = withContext(Dispatchers.IO) {
            runCatching {
                val dir = File(context.cacheDir, "attachments").apply { deleteRecursively(); mkdirs() }
                val safe = attachment.name.replace(Regex("""[\\/:*?"<>|]"""), "_").ifBlank { "attachment" }
                val file = File(dir, safe)
                file.writeBytes(attachment.bytes())
                FileProvider.getUriForFile(context, context.packageName + ".files", file)
            }.getOrNull()
        }
        if (uri == null) {
            _status.value = "Couldn't open ${attachment.name}"
            return@launch
        }
        val type = mimeFor(attachment)
        val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try {
            context.startActivity(Intent.createChooser(intent, attachment.name))
        } catch (e: Exception) {
            _status.value = "No app can open ${attachment.name}"
        }
    }

    private fun mimeFor(a: Attachment): String {
        if (a.mimeType != "application/octet-stream" && a.mimeType.contains('/')) return a.mimeType
        val ext = a.name.substringAfterLast('.', "").lowercase()
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }

    fun removeSource(source: Source) = viewModelScope.launch(Dispatchers.IO) {
        db.deleteSource(source.id)
        val uri = Uri.parse(source.uri)
        if (uri.scheme == "file") {
            uri.path?.let { File(it).delete() }
        } else {
            runCatching {
                getApplication<Application>().contentResolver.releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        if (_query.value.label != null) _query.value = _query.value.copy(label = null)
        ImportProgress.changed()
        _status.value = "Removed ${source.name}"
    }

    companion object {
        private const val PAGE = 100
    }
}
