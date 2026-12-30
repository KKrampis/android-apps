package io.github.kkrampis.mailharbor.ui

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import io.github.kkrampis.mailharbor.data.Graph
import io.github.kkrampis.mailharbor.mail.Address
import io.github.kkrampis.mailharbor.mail.Addresses
import io.github.kkrampis.mailharbor.mail.Html
import io.github.kkrampis.mailharbor.mail.Message
import io.github.kkrampis.mailharbor.mail.MimeBuilder
import io.github.kkrampis.mailharbor.mail.Outgoing
import io.github.kkrampis.mailharbor.mail.OutgoingFile
import io.github.kkrampis.mailharbor.mail.Reply
import io.github.kkrampis.mailharbor.work.SendWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** The email being written. It stays here until it is sent, saved or discarded, so undo can reopen it. */
class ComposeViewModel(app: Application) : AndroidViewModel(app) {
    private val graph = Graph.get(app)

    var to by mutableStateOf("")
    var cc by mutableStateOf("")
    var bcc by mutableStateOf("")
    var subject by mutableStateOf("")
    var body by mutableStateOf("")
    var showCc by mutableStateOf(false)
    val files = mutableStateListOf<OutgoingFile>()
    var quoted by mutableStateOf(false)
    var working by mutableStateOf(false)
    var loading by mutableStateOf(false); private set

    private var original = Outgoing(emptyList())
    val hasQuote get() = original.quotedText != null
    private var threadId: String? = null
    private var draftId: String? = null
    private var savedState = ""
    private val saving = Mutex()

    private fun state() = listOf(to, cc, bcc, subject, body, quoted, files.map { it.name + it.bytes.size }).toString()
    val dirty get() = state() != savedState

    fun start(o: Outgoing = Outgoing(emptyList()), thread: String? = null, sign: Boolean = true) {
        original = o
        threadId = thread
        draftId = null
        to = o.to.joinToString(", ")
        cc = o.cc.joinToString(", ")
        bcc = o.bcc.joinToString(", ")
        showCc = cc.isNotEmpty() || bcc.isNotEmpty()
        subject = o.subject
        body = o.body + graph.settings.signature.trim().let { if (sign && it.isNotEmpty()) "\n\n-- \n$it" else "" }
        quoted = o.quotedText != null
        files.clear()
        files += o.files
        savedState = state()
    }

    fun reply(vm: MailViewModel, m: Message, kind: Reply.Kind) {
        start(Reply.compose(m, kind, graph.settings.email), if (kind == Reply.Kind.FORWARD) null else m.threadId)
        vm.go(Screen.Compose)
        // A forward carries the original files along.
        val carried = m.attachments.filter { !it.isInline }
        if (kind == Reply.Kind.FORWARD && carried.isNotEmpty()) {
            loading = true
            vm.attempt({ loading = false; vm.note("The attachments could not be added: $it") }) {
                val got = carried.map { OutgoingFile(it.name, it.mimeType, vm.bytes(it)) }
                files += got
                loading = false
            }
        }
    }

    /** Opens a draft for editing. Its text is shown as plain text. */
    fun edit(vm: MailViewModel, m: Message) = vm.attempt({ loading = false; vm.note(it) }) {
        loading = true
        val id = withContext(Dispatchers.IO) { graph.gmail.draftForMessage(m.id) }
        if (id == null) { loading = false; vm.note("This draft was already sent or deleted."); return@attempt }
        val d = withContext(Dispatchers.IO) { graph.gmail.draft(id).message }
        val kept = d.attachments.map { OutgoingFile(it.name, it.mimeType, vm.bytes(it)) }
        val refs = d.references.orEmpty().split(Regex("\\s+")).filter { it.isNotEmpty() }
        start(
            Outgoing(d.to, d.cc, d.bcc, d.subject, d.text?.replace("\r\n", "\n") ?: d.html?.let(Html::toText).orEmpty(), inReplyTo = refs.lastOrNull(), references = refs.dropLast(1).joinToString(" ").ifEmpty { null }, files = kept),
            d.threadId, sign = false,
        )
        draftId = id
        loading = false
        vm.go(Screen.Compose)
    }

    fun attach(vm: MailViewModel, uris: List<Uri>) = vm.attempt {
        val resolver = getApplication<Application>().contentResolver
        for (uri in uris) {
            if (uri.scheme != "content") continue
            val room = MAX_BYTES - files.sumOf { it.bytes.size }
            val file = withContext(Dispatchers.IO) {
                var name = "file"
                var size = 0L
                resolver.query(uri, null, null, null, null)?.use { c ->
                    if (c.moveToFirst()) {
                        c.getColumnIndex(OpenableColumns.DISPLAY_NAME).let { if (it >= 0) name = c.getString(it) ?: name }
                        c.getColumnIndex(OpenableColumns.SIZE).let { if (it >= 0) size = c.getLong(it) }
                    }
                }
                if (size > room) null
                else resolver.openInputStream(uri)?.use { it.readBytes() }?.takeIf { it.size <= room }
                    ?.let { OutgoingFile(name, resolver.getType(uri) ?: "application/octet-stream", it) }
            }
            if (file == null) vm.note("That file cannot be added. Gmail takes up to about 18 MB of attachments.") else files += file
        }
    }

    private fun outgoing() = original.copy(
        to = Addresses.parse(to), cc = Addresses.parse(cc), bcc = Addresses.parse(bcc), subject = subject, body = body, files = files.toList(),
        quotedText = original.quotedText.takeIf { quoted }, quotedHtml = original.quotedHtml.takeIf { quoted },
    )

    /** What is wrong with the addresses, or null when the email can go. */
    fun problem(): String? {
        val all: List<Address> = Addresses.parse(to) + Addresses.parse(cc) + Addresses.parse(bcc)
        return when {
            all.isEmpty() -> "Add at least one recipient."
            else -> all.firstOrNull { !Addresses.isValid(it.email) }?.let { "\"${it.email}\" is not an email address." }
        }
    }

    private suspend fun save(): String = saving.withLock {
        val now = state()
        val o = outgoing()
        val id = withContext(Dispatchers.IO) { graph.gmail.saveDraft(draftId, MimeBuilder.build(o), threadId) }
        draftId = id
        savedState = now
        id
    }

    fun saveDraft(vm: MailViewModel, quiet: Boolean = false) {
        if (!dirty || working) return
        vm.attempt({ vm.note("The draft was not saved. $it") }) {
            save()
            if (!quiet) { vm.note("Draft saved"); if (vm.box.title == "Drafts") vm.refresh() }
        }
    }

    fun send(vm: MailViewModel) {
        problem()?.let { vm.note(it); return }
        working = true
        vm.attempt({ working = false; vm.note("Not sent. $it") }) {
            val id = save()
            val wait = graph.settings.undoSeconds
            SendWorker.enqueue(getApplication(), id, wait)
            working = false
            vm.back()
            if (wait == 0) vm.note("Sending…") else vm.note("Sending…", "Undo", wait) {
                vm.attempt {
                    if (!withContext(Dispatchers.IO) { SendWorker.cancel(getApplication(), id) }) {
                        vm.note("Too late, the email was already sent.")
                    } else if (draftId == id) {
                        vm.go(Screen.Compose)
                        vm.note("Sending was stopped. The email is in Drafts.")
                    } else {
                        // Another email was started since, so this one is not put back on screen.
                        vm.note("Sending was stopped. The email is in Drafts.")
                    }
                }
            }
        }
    }

    fun discard(vm: MailViewModel) {
        val id = draftId
        savedState = state()
        vm.back()
        if (id != null) vm.attempt {
            withContext(Dispatchers.IO) { graph.gmail.deleteDraft(id) }
            vm.note("Draft discarded")
            if (vm.box.title == "Drafts") vm.refresh()
        }
    }

    fun suggestions(field: String): List<Address> {
        val typed = field.substringAfterLast(',').trim()
        return if (typed.length < 2) emptyList() else graph.cache.contacts(typed)
    }

    companion object {
        private const val MAX_BYTES = 18 * 1024 * 1024
        fun complete(field: String, a: Address) = (field.substringBeforeLast(',', "").trim().let { if (it.isEmpty()) "" else "$it, " }) + a + ", "
    }
}
