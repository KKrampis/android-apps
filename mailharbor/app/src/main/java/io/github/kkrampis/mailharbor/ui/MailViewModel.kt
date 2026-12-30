package io.github.kkrampis.mailharbor.ui

import android.app.Application
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.kkrampis.mailharbor.auth.NeedsSignIn
import io.github.kkrampis.mailharbor.data.Graph
import io.github.kkrampis.mailharbor.data.Mail
import io.github.kkrampis.mailharbor.data.SwipeAction
import io.github.kkrampis.mailharbor.mail.Address
import io.github.kkrampis.mailharbor.mail.Attachment
import io.github.kkrampis.mailharbor.mail.GmailParser
import io.github.kkrampis.mailharbor.mail.Label
import io.github.kkrampis.mailharbor.mail.Labels
import io.github.kkrampis.mailharbor.mail.MailRule
import io.github.kkrampis.mailharbor.mail.MailThread
import io.github.kkrampis.mailharbor.mail.Mailbox
import io.github.kkrampis.mailharbor.mail.Message
import io.github.kkrampis.mailharbor.mail.MimeBuilder
import io.github.kkrampis.mailharbor.mail.Outgoing
import io.github.kkrampis.mailharbor.mail.QuickFilter
import io.github.kkrampis.mailharbor.mail.ThreadSummary
import io.github.kkrampis.mailharbor.mail.Unsubscribe
import io.github.kkrampis.mailharbor.net.ApiException
import io.github.kkrampis.mailharbor.net.DemoTransport
import io.github.kkrampis.mailharbor.net.Http
import io.github.kkrampis.mailharbor.work.MailWorker
import io.github.kkrampis.mailharbor.work.Notifications
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.Request
import java.io.File
import java.io.IOException

/** A short message at the bottom of the screen. One with a button stays for [seconds]. */
class Note(val text: String, val action: String? = null, val seconds: Int = 0, val run: () -> Unit = {})

/** Label changes to one conversation, kept exact so that undo restores what was there. */
data class LabelChange(val threadId: String, val added: Set<String>, val removed: Set<String>)

class SenderGroup(val sender: Address, val count: Int, val unread: Int, val latest: ThreadSummary, val unsubscribe: Unsubscribe?)

class MailViewModel(app: Application) : AndroidViewModel(app) {
    val graph = Graph.get(app)
    val settings = graph.settings
    private val gmail = graph.gmail

    val screens = mutableStateListOf<Screen>(Screen.Home)
    val notes = Channel<Note>(Channel.BUFFERED)

    var email by mutableStateOf(settings.email); private set
    val demo get() = settings.demo
    /** True while the folder drawer is open, when messages would sit on top of it. */
    var drawerOpen by mutableStateOf(false)
    var signIn by mutableStateOf<NeedsSignIn?>(null)
    var signingIn by mutableStateOf(false); private set
    /** Google's own screen, waiting to be opened by the activity. */
    var consent by mutableStateOf<PendingIntent?>(null)
    var signInError by mutableStateOf<String?>(null)

    var box by mutableStateOf(Mailbox.PRIMARY); private set
    var filters by mutableStateOf<Set<QuickFilter>>(emptySet()); private set
    var rows by mutableStateOf<List<ThreadSummary>>(emptyList()); private set
    var loading by mutableStateOf(false); private set
    var loadingMore by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null); private set
    var next by mutableStateOf<String?>(null); private set
    var unread by mutableStateOf<Map<String, Int>>(emptyMap()); private set
    var labels by mutableStateOf<List<Label>>(emptyList()); private set
    var selected by mutableStateOf<Set<String>>(emptySet())
    private var loadJob: Job? = null

    var thread by mutableStateOf<MailThread?>(null); private set
    var threadError by mutableStateOf<String?>(null); private set
    /** The conversation asked for last, which may still be loading. */
    var openId: String? = null; private set
    private var threadJob: Job? = null

    var rules by mutableStateOf<List<MailRule>?>(null); private set
    var senders by mutableStateOf<List<SenderGroup>?>(null); private set
    var busy by mutableStateOf(false); private set

    init { if (settings.signedIn) start() }

    fun go(s: Screen) { screens += s }
    fun back() { if (screens.size > 1) screens.removeAt(screens.lastIndex) }
    fun note(text: String, action: String? = null, seconds: Int = 8, run: () -> Unit = {}) { notes.trySend(Note(text, action, seconds, run)) }

    /** Runs work and turns failures into something visible. Sign-in problems raise the sign-in banner. */
    fun attempt(onError: ((String) -> Unit)? = null, block: suspend () -> Unit): Job = viewModelScope.launch {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: NeedsSignIn) {
            signIn = e
            (onError ?: { note(it) })("Sign in with Google to continue.")
        } catch (e: IOException) {
            (onError ?: { note(it) })(friendly(e))
        } catch (e: Exception) {
            (onError ?: { note(it) })("Something went wrong: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    private fun friendly(e: IOException) = when (e) {
        is ApiException -> e.message.orEmpty()
        is java.net.UnknownHostException, is java.net.ConnectException, is java.net.SocketTimeoutException -> "No connection. Showing what is saved on this phone."
        else -> e.message ?: "No connection."
    }

    // ---- Account ----

    private fun start() {
        email = settings.email
        load(reset = true)
        MailWorker.schedule(getApplication(), settings.notifyCategories.isNotEmpty() && !settings.demo)
    }

    fun startDemo() {
        settings.demo = true
        settings.email = DemoTransport.ME
        start()
    }

    /** Tries Google Play services sign-in. When Google wants to ask something, [signIn] holds its screen. */
    fun signInWithPlay() {
        signInError = null
        signingIn = true
        settings.useBrowser = false
        attempt({ consent = signIn?.consent; if (consent == null) signInError = it; signingIn = false }) {
            graph.playAuth.token()
            finishSignIn()
        }
    }

    fun consentResult(data: Intent?) {
        signIn = null
        signingIn = true
        attempt({ signInError = it; signingIn = false }) {
            graph.playAuth.finish(data)
            finishSignIn()
        }
    }

    fun signInWithBrowser(clientId: String, secret: String, open: (String) -> Unit) {
        signInError = null
        signingIn = true
        attempt({ signInError = it; signingIn = false }) {
            graph.browserAuth.signIn(clientId.trim(), secret.trim(), open)
            settings.useBrowser = true
            finishSignIn()
        }
    }

    /** Signs in again the way it was done before, after Google ended the last sign-in. */
    fun reconnect(open: (String) -> Unit) {
        val b = graph.browserAuth
        if (settings.useBrowser) signInWithBrowser(b.clientId, b.clientSecret, open) else signInWithPlay()
    }

    private suspend fun finishSignIn() {
        val address = gmail.email()
        if (settings.email.isNotEmpty() && settings.email != address) graph.cache.clear()
        settings.email = address
        signIn = null
        signingIn = false
        signInError = null
        start()
    }

    fun signOut() {
        MailWorker.schedule(getApplication(), false)
        Notifications.cancelAll(getApplication())
        loadJob?.cancel()
        threadJob?.cancel()
        graph.signOut()
        File(getApplication<Application>().cacheDir, "attachments").deleteRecursively()
        email = ""
        rows = emptyList(); unread = emptyMap(); labels = emptyList(); rules = null; senders = null
        box = Mailbox.PRIMARY; filters = emptySet(); selected = emptySet(); thread = null; openId = null; error = null; signIn = null
        screens.clear(); screens += Screen.Home
    }

    // ---- Lists ----

    fun open(b: Mailbox) {
        box = b
        filters = emptySet()
        selected = emptySet()
        load(reset = true)
    }

    fun search(q: String) {
        val text = q.trim()
        if (text.isEmpty()) return
        settings.recentSearches = listOf(text) + settings.recentSearches.filter { it != text }
        open(Mailbox.search(text))
    }

    fun toggle(f: QuickFilter) {
        filters = if (f in filters) filters - f else filters + f
        load(reset = true)
    }

    fun refresh() = load(reset = false)

    private fun load(reset: Boolean) {
        loadJob?.cancel()
        val b = box
        val extra = filters.joinToString(" ") { it.term }
        val view = b.key + "|" + extra
        if (reset) { rows = emptyList(); next = null }
        loading = true
        error = null
        loadJob = attempt({ error = it; loading = false }) {
            if (reset) {
                val saved = withContext(Dispatchers.IO) { graph.cache.list(view) }
                if (box == b) rows = saved
            }
            val listing = withContext(Dispatchers.IO) { graph.mail.list(b, extra) }
            rows = listing.rows
            next = listing.next
            loading = false
            withContext(Dispatchers.IO) {
                graph.cache.saveList(view, listing.rows.map { it.id })
                graph.cache.seen(listing.rows.flatMap { it.senders }.filter { it.email != settings.email })
            }
            refreshCounts()
        }
    }

    fun more() {
        val token = next ?: return
        if (loadingMore || loading) return
        loadingMore = true
        val b = box
        val f = filters
        attempt({ note(it); loadingMore = false }) {
            val listing = withContext(Dispatchers.IO) { graph.mail.list(b, f.joinToString(" ") { it.term }, pageToken = token) }
            if (box == b && filters == f && next == token) {
                val have = rows.mapTo(HashSet()) { it.id }
                rows = rows + listing.rows.filter { it.id !in have }
                next = listing.next
            }
            loadingMore = false
        }
    }

    private suspend fun refreshCounts() = coroutineScope {
        val counts = Mailbox.TABS.map { t -> t to async(Dispatchers.IO) { graph.mail.unread(t) } }
        val l = async(Dispatchers.IO) { gmail.labels() }
        unread = counts.associate { it.first.category!! to it.second.await() }
        labels = l.await().filter { it.user }.sortedBy { it.name.lowercase() }
    }

    // ---- Actions on conversations ----

    fun archive(ids: Set<String>) = change(ids, emptySet(), setOf(Labels.INBOX), "Archived")
    fun trash(ids: Set<String>) = change(ids, setOf(Labels.TRASH), setOf(Labels.INBOX), "Moved to trash")
    fun spam(ids: Set<String>) = change(ids, setOf(Labels.SPAM), setOf(Labels.INBOX), "Reported as spam")
    fun toInbox(ids: Set<String>) = change(ids, setOf(Labels.INBOX), setOf(Labels.TRASH, Labels.SPAM), "Moved to inbox")
    fun read(ids: Set<String>, read: Boolean) =
        if (read) change(ids, emptySet(), setOf(Labels.UNREAD), null) else change(ids, setOf(Labels.UNREAD), emptySet(), null)
    fun star(ids: Set<String>, on: Boolean) =
        if (on) change(ids, setOf(Labels.STARRED), emptySet(), null) else change(ids, emptySet(), setOf(Labels.STARRED), null)

    /** Moves mail to another tab, as dragging it there does in Gmail. */
    fun moveTo(ids: Set<String>, category: String) =
        change(ids, setOf(category), Labels.CATEGORIES.toSet() - category, "Moved to ${Labels.title(category)}")

    fun label(ids: Set<String>, l: Label, on: Boolean) =
        if (on) change(ids, setOf(l.id), emptySet(), "Labelled ${l.name}") else change(ids, emptySet(), setOf(l.id), "Removed ${l.name}")

    fun newLabel(name: String, ids: Set<String>) = attempt {
        val l = withContext(Dispatchers.IO) { gmail.createLabel(name.trim()) }
        labels = (labels + l).sortedBy { it.name.lowercase() }
        if (ids.isNotEmpty()) label(ids, l, true)
    }

    private var lastSwipe = "" to 0L

    fun swipe(t: ThreadSummary, action: SwipeAction) {
        // The swipe component can report the same swipe more than once.
        val now = System.currentTimeMillis()
        if (lastSwipe.first == t.id && now - lastSwipe.second < 700) return
        lastSwipe = t.id to now
        val ids = setOf(t.id)
        when (action) {
            SwipeAction.ARCHIVE -> archive(ids)
            SwipeAction.TRASH -> trash(ids)
            SwipeAction.READ -> read(ids, t.unread)
            SwipeAction.STAR -> star(ids, !t.starred)
            SwipeAction.NONE -> Unit
        }
    }

    private fun labelsOf(id: String): Set<String> =
        rows.firstOrNull { it.id == id }?.labels ?: thread?.takeIf { it.id == id }?.labels ?: graph.cache.summary(id)?.labels ?: emptySet()

    private fun change(ids: Set<String>, add: Set<String>, remove: Set<String>, said: String?) {
        val changes = ids.map { id ->
            val now = labelsOf(id)
            LabelChange(id, add - now, remove.intersect(now))
        }.filter { it.added.isNotEmpty() || it.removed.isNotEmpty() }
        selected = emptySet()
        if (changes.isEmpty()) return
        val before = rows
        apply(changes)
        attempt({ rows = before; note(it) }) {
            withContext(Dispatchers.IO) { changes.forEach { send(it) } }
            if (said != null) {
                note(if (changes.size == 1) said else "$said (${changes.size})", "Undo") {
                    val back = changes.map { LabelChange(it.threadId, it.removed, it.added) }
                    attempt {
                        withContext(Dispatchers.IO) { back.forEach { send(it) } }
                        rows = before
                        refresh()
                    }
                }
            }
            refreshCounts()
        }
    }

    private suspend fun send(c: LabelChange) {
        // Trash has its own calls; everything else is a label change.
        if (Labels.TRASH in c.added) { gmail.trash(c.threadId); return }
        if (Labels.TRASH in c.removed) gmail.untrash(c.threadId)
        val removed = c.removed - Labels.TRASH
        if (c.added.isNotEmpty() || removed.isNotEmpty()) gmail.modify(c.threadId, c.added, removed)
    }

    private fun apply(changes: List<LabelChange>) {
        val by = changes.associateBy { it.threadId }
        rows = rows.mapNotNull { r ->
            val c = by[r.id] ?: return@mapNotNull r
            val changed = r.copy(labels = r.labels - c.removed + c.added)
            changed.takeIf { box.stillShows(it.labels) }
        }
        thread?.let { t ->
            val c = by[t.id] ?: return@let
            thread = t.copy(messages = t.messages.map { it.copy(labels = it.labels - c.removed + c.added) })
        }
    }

    // ---- One conversation ----

    fun openThread(id: String) {
        threadJob?.cancel()
        openId = id
        thread = null
        threadError = null
        if (screens.lastOrNull() != Screen.Thread(id)) go(Screen.Thread(id))
        Notifications.cancel(getApplication(), id)
        threadJob = attempt({ if (thread == null) threadError = it else note(it) }) {
            withContext(Dispatchers.IO) { graph.cache.detail(id)?.let { runCatching { Mail.parseThread(it) }.getOrNull() } }?.let { thread = it }
            val json = withContext(Dispatchers.IO) { gmail.threadJson(id).toString().also { graph.cache.saveDetail(id, it) } }
            val t = withContext(Dispatchers.Default) { Mail.parseThread(json) }
            thread = t
            if (Labels.UNREAD in t.labels) read(setOf(id), true)
        }
    }

    suspend fun bytes(a: Attachment): ByteArray = withContext(Dispatchers.IO) {
        if (a.attachmentId != null) gmail.attachment(a.messageId, a.attachmentId) else GmailParser.decode(a.inlineData.orEmpty())
    }

    fun openAttachment(context: Context, a: Attachment) = attempt {
        note("Opening ${a.name}…")
        val file = withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "attachments/${a.messageId}-${a.partId}").apply { mkdirs() }
            // The sender chose this name, so it must not be able to point outside the folder.
            val safe = a.name.replace(Regex("""[\\/:*?"<>|\u0000-\u001f]"""), "_").trim('.', ' ').takeLast(100).ifEmpty { "attachment" }
            File(dir, safe).also { it.writeBytes(bytes(a)) }
        }
        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
        val view = Intent(Intent.ACTION_VIEW).setDataAndType(uri, a.mimeType).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(view) }.onFailure { note("No app on this phone opens ${a.mimeType} files. You can save it instead.") }
    }

    fun saveAttachment(a: Attachment, to: Uri) = attempt {
        val data = bytes(a)
        withContext(Dispatchers.IO) {
            getApplication<Application>().contentResolver.openOutputStream(to, "wt")?.use { it.write(data) } ?: throw IOException("Could not write the file.")
        }
        note("Saved ${a.name}")
    }

    fun trust(sender: Address) { settings.trustedSenders = settings.trustedSenders + sender.email.lowercase() }
    fun showsImages(m: Message) = settings.alwaysImages || m.from.email.lowercase() in settings.trustedSenders

    // ---- Leaving mailing lists ----

    fun unsubscribe(how: Unsubscribe, sender: String, browse: (String) -> Unit) {
        when (how) {
            is Unsubscribe.Web -> browse(how.url)
            is Unsubscribe.OneClick -> attempt {
                // RFC 8058: one POST, with no cookies and no redirects.
                val client = Http.client.newBuilder().followRedirects(false).followSslRedirects(false).build()
                val r = Http.execute(Request.Builder().url(how.url).post(FormBody.Builder().add("List-Unsubscribe", "One-Click").build()).build(), client)
                if (r.code in 200..399) note("Unsubscribed from $sender") else {
                    note("$sender did not accept the request.", "Open page") { browse(how.url) }
                }
            }
            is Unsubscribe.Mail -> attempt {
                withContext(Dispatchers.IO) {
                    val mime = MimeBuilder.build(Outgoing(to = listOf(Address("", how.to)), subject = how.subject, body = how.body))
                    gmail.sendDraft(gmail.saveDraft(null, mime, null))
                }
                note("Asked $sender to take you off the list")
            }
        }
    }

    /** Groups what is in the Promotions tab by sender, busiest first. */
    fun loadSenders(category: Mailbox) {
        senders = null
        attempt({ senders = emptyList(); note(it) }) {
            val all = mutableListOf<ThreadSummary>()
            var token: String? = null
            withContext(Dispatchers.IO) {
                do {
                    val l = graph.mail.list(category, max = 100, pageToken = token)
                    all += l.rows
                    token = l.next
                } while (token != null && all.size < 300)
            }
            senders = all.groupBy { it.from.email.lowercase() }.filterKeys { it.isNotEmpty() }.map { (_, list) ->
                val latest = list.maxBy { it.date }
                SenderGroup(latest.from, list.size, list.count { it.unread }, latest, Unsubscribe.from(latest.unsubscribe, latest.unsubscribePost))
            }.sortedByDescending { it.count }
        }
    }

    /** Archives or trashes everything one sender has in a tab. */
    fun clearSender(g: SenderGroup, category: Mailbox, toTrash: Boolean) = attempt({ busy = false; note(it) }) {
        busy = true
        val add = if (toTrash) listOf(Labels.TRASH) else emptyList()
        val remove = listOf(Labels.INBOX)
        val ids = withContext(Dispatchers.IO) {
            gmail.messageIds("${category.query} from:(${g.sender.email})", 5000).also { if (it.isNotEmpty()) gmail.batchModify(it, add, remove) }
        }
        busy = false
        senders = senders?.filter { it !== g }
        note("${if (toTrash) "Trashed" else "Archived"} ${ids.size} from ${g.sender.display}", "Undo") {
            attempt {
                withContext(Dispatchers.IO) { gmail.batchModify(ids, remove, add) }
                loadSenders(category)
                refresh()
            }
        }
        refresh()
    }

    // ---- Rules (Gmail filters) ----

    fun loadRules() = attempt({ if (rules == null) rules = emptyList(); note(it) }) { rules = withContext(Dispatchers.IO) { gmail.rules() } }

    fun saveRule(rule: MailRule, alsoExisting: Boolean, done: () -> Unit) = attempt({ busy = false; note(it) }) {
        busy = true
        val made = withContext(Dispatchers.IO) { gmail.createRule(rule) }
        rules = rules.orEmpty() + made
        val moved = if (alsoExisting) withContext(Dispatchers.IO) {
            gmail.messageIds(rule.asQuery(), 5000).also { ids ->
                // SPAM as a removal only means "never spam" for new mail.
                val remove = (rule.removeLabels + if (rule.addLabels.any { it in Labels.CATEGORIES }) Labels.CATEGORIES - rule.addLabels.toSet() else emptyList()) - Labels.SPAM
                if (ids.isNotEmpty() && (rule.addLabels.isNotEmpty() || remove.isNotEmpty())) gmail.batchModify(ids, rule.addLabels, remove)
            }.size
        } else 0
        busy = false
        note("Rule saved" + if (alsoExisting) " and applied to $moved emails" else "")
        done()
        refresh()
    }

    fun deleteRule(rule: MailRule) = attempt {
        withContext(Dispatchers.IO) { gmail.deleteRule(rule.id!!) }
        rules = rules?.filter { it.id != rule.id }
        note("Rule deleted", "Undo") { attempt { rules = rules.orEmpty() + withContext(Dispatchers.IO) { gmail.createRule(rule) } } }
    }

    fun setNotify(categories: Set<String>) {
        settings.notifyCategories = categories
        settings.primed = false
        MailWorker.schedule(getApplication(), categories.isNotEmpty() && !settings.demo)
    }
}
