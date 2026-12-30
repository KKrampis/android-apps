package io.github.kkrampis.mailharbor.ui

import android.annotation.SuppressLint
import android.graphics.Color as AndroidColor
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Forward
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.ReplyAll
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import io.github.kkrampis.mailharbor.calendar.Event
import io.github.kkrampis.mailharbor.calendar.EventDraft
import io.github.kkrampis.mailharbor.calendar.Ics
import io.github.kkrampis.mailharbor.mail.Attachment
import io.github.kkrampis.mailharbor.mail.Html
import io.github.kkrampis.mailharbor.mail.Labels
import io.github.kkrampis.mailharbor.mail.MailRule
import io.github.kkrampis.mailharbor.mail.Message
import io.github.kkrampis.mailharbor.mail.Reply
import io.github.kkrampis.mailharbor.mail.Unsubscribe
import java.util.Base64

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ThreadScreen(vm: MailViewModel, compose: ComposeViewModel, calendar: CalendarViewModel, id: String) {
    val t = vm.thread?.takeIf { it.id == id }
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    val ids = setOf(id)
    // Coming back here from another conversation needs this one loaded again.
    LaunchedEffect(id) { if (vm.openId != id) vm.openThread(id) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = { IconButton(onClick = { vm.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = {
                    val labels = t?.labels.orEmpty()
                    if (Labels.INBOX in labels) IconButton(onClick = { vm.archive(ids); vm.back() }) { Icon(Icons.Default.Archive, "Archive") }
                    if (t != null && Labels.TRASH !in labels) IconButton(onClick = { vm.trash(ids); vm.back() }) { Icon(Icons.Default.Delete, "Move to trash") }
                    if (t != null) IconButton(onClick = { vm.read(ids, false); vm.back() }) { Icon(Icons.Default.MarkEmailUnread, "Mark unread") }
                    if (t != null) Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "More") }
                        ActionsMenu(vm, menu, { menu = false }, ids, labels) {
                            val last = t.messages.last()
                            DropdownMenuItem({ Text("Create event") }, leadingIcon = { Icon(Icons.Default.Event, null) }, onClick = {
                                menu = false
                                vm.go(Screen.EventEdit(EventDraft.on(java.time.LocalDate.now()).copy(
                                    title = t.subject.replace(Regex("^((re|fwd?):\\s*)+", RegexOption.IGNORE_CASE), ""),
                                    description = (last.text ?: last.html?.let(Html::toText)).orEmpty().trim().take(1500),
                                )))
                            })
                            DropdownMenuItem({ Text("Make a rule for this sender") }, leadingIcon = { Icon(Icons.Default.FilterAlt, null) }, onClick = {
                                menu = false
                                val sender = t.messages.map { it.from.email }.lastOrNull { it != vm.email } ?: ""
                                vm.go(Screen.RuleEdit(MailRule(null, from = sender)))
                            })
                            HorizontalDivider()
                        }
                    }
                },
            )
        },
        bottomBar = {
            val last = t?.messages?.lastOrNull { !it.isDraft }
            if (last != null) Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val several = (last.to + last.cc).count { it.email != vm.email } + (if (last.from.email != vm.email) 1 else 0) > 1
                    FilledTonalButton({ compose.reply(vm, last, Reply.Kind.REPLY) }, Modifier.weight(1f), contentPadding = PaddingValues(8.dp)) { Icon(Icons.AutoMirrored.Filled.Reply, null, Modifier.size(18.dp)); Text(" Reply") }
                    if (several) FilledTonalButton({ compose.reply(vm, last, Reply.Kind.REPLY_ALL) }, Modifier.weight(1.1f), contentPadding = PaddingValues(8.dp)) { Icon(Icons.AutoMirrored.Filled.ReplyAll, null, Modifier.size(18.dp)); Text(" Reply all") }
                    FilledTonalButton({ compose.reply(vm, last, Reply.Kind.FORWARD) }, Modifier.weight(1f), contentPadding = PaddingValues(8.dp)) { Icon(Icons.AutoMirrored.Filled.Forward, null, Modifier.size(18.dp)); Text(" Forward") }
                }
            }
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when {
                t == null && vm.threadError != null -> Empty("This email could not be opened", vm.threadError!!)
                t == null -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                else -> Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
                    SelectionContainer {
                        Text(t.subject.ifBlank { "(no subject)" }, Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.headlineSmall)
                    }
                    FlowRow(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        t.labels.filter { it in Labels.CATEGORIES || it in setOf(Labels.INBOX, Labels.SPAM, Labels.TRASH) }.forEach { Chip(Labels.title(it), if (it in Labels.CATEGORIES) colorOf(it) else MaterialTheme.colorScheme.primary) }
                        vm.labels.filter { it.id in t.labels }.forEach { Chip(it.name, parseColor(it.color, MaterialTheme.colorScheme.primary)) }
                    }
                    if (Labels.SPAM in t.labels) Text("This conversation is in Spam. Be careful with links and attachments.", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error)
                    val firstUnread = remember(t.id) { t.messages.indexOfFirst { Labels.UNREAD in it.labels } }
                    t.messages.forEachIndexed { i, m ->
                        key(m.id) {
                            HorizontalDivider()
                            MessageCard(vm, compose, calendar, m, startOpen = i == t.messages.lastIndex || (firstUnread in 0..i))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MessageCard(vm: MailViewModel, compose: ComposeViewModel, calendar: CalendarViewModel, m: Message, startOpen: Boolean) {
    val context = LocalContext.current
    var open by rememberSaveable(m.id) { mutableStateOf(startOpen) }
    var details by rememberSaveable(m.id) { mutableStateOf(false) }
    var images by rememberSaveable(m.id) { mutableStateOf(vm.showsImages(m)) }
    var pending by remember { mutableStateOf<Attachment?>(null) }
    var leaving by remember { mutableStateOf(false) }
    val unsubscribe = remember(m.id) { Unsubscribe.from(m.listUnsubscribe, m.listUnsubscribePost) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        pending?.let { if (uri != null) vm.saveAttachment(it, uri) }
        pending = null
    }
    val soft = MaterialTheme.colorScheme.onSurfaceVariant

    Row(Modifier.fillMaxWidth().clickable { open = !open }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Avatar(m.from)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(if (m.isDraft) "Draft" else if (m.from.email == vm.email) "me" else m.from.display, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (m.isDraft) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
            if (open) Text(
                "to " + (m.to + m.cc).joinToString(", ") { if (it.email == vm.email) "me" else it.display }.ifEmpty { "(nobody)" } + if (details) "  ▴" else "  ▾",
                Modifier.clickable { details = !details }, style = MaterialTheme.typography.bodySmall, color = soft, maxLines = 1, overflow = TextOverflow.Ellipsis,
            ) else Text(m.snippet, style = MaterialTheme.typography.bodySmall, color = soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(formatListDate(m.date), style = MaterialTheme.typography.labelSmall, color = soft)
    }
    if (!open) return

    if (details) SelectionContainer {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp)) {
            listOf("From" to listOf(m.from), "Reply to" to m.replyTo, "To" to m.to, "Cc" to m.cc, "Bcc" to m.bcc).filter { it.second.isNotEmpty() }.forEach { (n, l) ->
                Text("$n: " + l.joinToString(", "), style = MaterialTheme.typography.bodySmall)
            }
            Text("Date: " + formatFullDate(m.date), style = MaterialTheme.typography.bodySmall)
        }
    }
    if (m.isDraft) {
        Button({ compose.edit(vm, m) }, Modifier.padding(horizontal = 16.dp), enabled = !compose.loading) { Text(if (compose.loading) "Opening…" else "Continue writing") }
    }
    if (unsubscribe != null) TextButton({ leaving = true }, Modifier.padding(horizontal = 4.dp)) { Icon(Icons.Default.Unsubscribe, null, Modifier.size(18.dp)); Text("  Unsubscribe") }
    if (leaving && unsubscribe != null) UnsubscribeDialog(vm, unsubscribe, m.from.display) { leaving = false }

    m.calendarText?.let { ics -> InviteCard(vm, calendar, ics) }

    val html = m.html
    if (html != null) {
        val remote = remember(m.id) { Html.hasRemoteContent(html) }
        if (remote && !images) Row(Modifier.padding(horizontal = 4.dp)) {
            TextButton({ images = true }) { Text("Show images") }
            TextButton({ vm.trust(m.from); images = true }) { Text("Always from this sender") }
        }
        val inline by produceState(emptyMap<String, String>(), m.id) {
            val wanted = m.attachments.filter { a -> a.contentId != null && a.mimeType.startsWith("image/") && a.size < 4_000_000 && html.contains("cid:${a.contentId}") }.take(20)
            val got = mutableMapOf<String, String>()
            for (a in wanted) runCatching { vm.bytes(a) }.onSuccess {
                got[a.contentId!!] = "data:${a.mimeType};base64," + Base64.getEncoder().encodeToString(it)
                value = got.toMap()
            }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
        }
        HtmlBody(html, inline, images)
    } else {
        val color = MaterialTheme.colorScheme.primary
        val text = remember(m.id, m.text) { linkify(m.text.orEmpty().trimEnd(), color) }
        SelectionContainer { Text(text, Modifier.padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.bodyMedium) }
    }

    val shown = m.attachments.filter { a -> !(a.isInline && a.contentId != null && html?.contains("cid:${a.contentId}") == true) }
    shown.forEach { a ->
        OutlinedCard(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clickable { vm.openAttachment(context, a) }) {
            Row(Modifier.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(if (a.mimeType.startsWith("image/")) Icons.Default.Image else Icons.AutoMirrored.Filled.InsertDriveFile, null, tint = MaterialTheme.colorScheme.primary)
                Column(Modifier.weight(1f).padding(12.dp)) {
                    Text(a.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(formatSize(a.size), style = MaterialTheme.typography.bodySmall, color = soft)
                }
                IconButton({ pending = a; save.launch(a.name) }) { Icon(Icons.Default.Download, "Save ${a.name}") }
            }
        }
    }
    Spacer(Modifier.height(16.dp))
}

@Composable
fun UnsubscribeDialog(vm: MailViewModel, how: Unsubscribe, sender: String, close: () -> Unit) {
    val context = LocalContext.current
    Confirm(
        "Unsubscribe from $sender?",
        when (how) {
            is Unsubscribe.OneClick -> "MailHarbor asks the sender to take you off its list."
            is Unsubscribe.Mail -> "MailHarbor sends the sender an email asking to take you off its list."
            is Unsubscribe.Web -> "This sender only offers a web page. It opens in your browser."
        },
        "Unsubscribe", close,
    ) { vm.unsubscribe(how, sender) { context.browse(it) } }
}

/**
 * Shows formatted mail with JavaScript off. Remote images also tell the sender when and where the mail
 * was read, so nothing loads from the network until the person asks for it.
 */
@SuppressLint("ClickableViewAccessibility")
@Composable
private fun HtmlBody(html: String, inline: Map<String, String>, images: Boolean) {
    val page = remember(html, inline, images) {
        var h = html
        for ((cid, data) in inline) h = h.replace("cid:$cid", data)
        Html.page(h, images)
    }
    key(images) {
        AndroidView(
            modifier = Modifier.fillMaxWidth(),
            factory = { context ->
                WebView(context).apply {
                    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    setBackgroundColor(AndroidColor.WHITE)
                    settings.javaScriptEnabled = false
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.blockNetworkLoads = !images
                    settings.loadWithOverviewMode = true
                    settings.useWideViewPort = true
                    settings.builtInZoomControls = true
                    settings.displayZoomControls = false
                    isVerticalScrollBarEnabled = false
                    // Focus given on opening would scroll past the header, so it waits for a touch.
                    isFocusable = false
                    isFocusableInTouchMode = false
                    setOnTouchListener { v, _ -> v.isFocusable = true; v.isFocusableInTouchMode = true; false }
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                            if (request.hasGesture()) view.context.browse(request.url.toString())
                            return true
                        }
                    }
                }
            },
            update = { view ->
                if (view.tag != page) {
                    view.tag = page
                    view.loadDataWithBaseURL(null, page, "text/html", "utf-8", null)
                }
            },
            onRelease = { it.destroy() },
        )
    }
}

/** An invitation, with its answer buttons when the event is on the calendar. */
@Composable
private fun InviteCard(vm: MailViewModel, calendar: CalendarViewModel, ics: String) {
    val invite = remember(ics) { runCatching { Ics.parse(ics) }.getOrNull() } ?: return
    var event by remember { mutableStateOf<Event?>(null) }
    var looked by remember { mutableStateOf(false) }
    LaunchedEffect(invite.uid) {
        event = try { calendar.byUid(invite.uid) } catch (e: java.io.IOException) { null }
        looked = true
    }
    Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (invite.method == "CANCEL") Text("Cancelled", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold)
            Text(invite.title.ifBlank { "(no title)" }, style = MaterialTheme.typography.titleMedium)
            Text(formatRange(invite.whenAt, invite.until) + if (invite.recurring) " (repeats)" else "")
            if (invite.location.isNotBlank()) Text(invite.location, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (invite.organizer.isNotBlank()) Text("From ${invite.organizer}", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            val e = event
            when {
                invite.method == "CANCEL" -> Unit
                e != null && e.myStatus != null -> AnswerButtons(e.myStatus) { calendar.respond(e, it, vm) { changed -> event = changed } }
                e != null -> TextButton({ vm.go(Screen.EventDetail(e)) }) { Text("On your calendar") }
                looked -> OutlinedButton({ vm.go(Screen.EventEdit(EventDraft.from(invite))) }) { Text("Add to calendar") }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnswerButtons(status: String?, answer: (String) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (s in listOf("accepted", "tentative", "declined")) FilterChip(
            status == s, { if (status != s) answer(s) }, { Text(CalendarViewModel.answer(s)) },
            leadingIcon = if (status == s) ({ Icon(Icons.Default.Check, null, Modifier.size(16.dp)) }) else null,
        )
    }
}
