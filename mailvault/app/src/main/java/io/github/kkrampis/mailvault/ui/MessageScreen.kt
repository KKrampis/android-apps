package io.github.kkrampis.mailvault.ui

import android.content.Intent
import android.graphics.Color as AndroidColor
import android.util.Base64
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import io.github.kkrampis.mailvault.data.MessageRow
import io.github.kkrampis.mailvault.mail.Address
import io.github.kkrampis.mailvault.mail.Attachment
import io.github.kkrampis.mailvault.mail.Html
import io.github.kkrampis.mailvault.mail.ParsedMail

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MessageScreen(vm: MailViewModel, id: Long, onBack: () -> Unit, openThread: (threadId: String, subject: String) -> Unit) {
    val opened by produceState<Opened>(Opened.Loading, id) { value = vm.open(id) }
    var menu by remember { mutableStateOf(false) }
    var pendingSave by remember { mutableStateOf<Attachment?>(null) }
    val context = LocalContext.current

    val saveEml = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("message/rfc822")) { uri ->
        if (uri != null) vm.exportEml(id, uri)
    }
    val saveAttachment = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val a = pendingSave
        if (uri != null && a != null) vm.saveAttachment(a, uri)
        pendingSave = null
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "More") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text("Save as .eml file") },
                            onClick = {
                                menu = false
                                val subject = (opened as? Opened.Ready)?.mail?.subject.orEmpty()
                                saveEml.launch(fileNameFor(subject) + ".eml")
                            },
                        )
                    }
                },
            )
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when (val o = opened) {
                Opened.Loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                is Opened.Failed -> Text(o.message, Modifier.padding(24.dp), color = MaterialTheme.colorScheme.error)
                is Opened.Ready -> MessageBody(
                    row = o.row,
                    mail = o.mail,
                    threadSize = o.threadSize,
                    openThread = { o.row.threadId?.let { openThread(it, o.mail.subject) } },
                    onOpenAttachment = { vm.openAttachment(context, it) },
                    onSaveAttachment = {
                        pendingSave = it
                        saveAttachment.launch(it.name)
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MessageBody(
    row: MessageRow,
    mail: ParsedMail,
    threadSize: Int,
    openThread: () -> Unit,
    onOpenAttachment: (Attachment) -> Unit,
    onSaveAttachment: (Attachment) -> Unit,
) {
    val hasHtml = !mail.html.isNullOrBlank()
    val hasText = !mail.text.isNullOrBlank()
    var showHtml by rememberSaveable(row.id) { mutableStateOf(hasHtml) }
    var details by rememberSaveable(row.id) { mutableStateOf(false) }
    val shownLabels = row.labels.filter { it !in setOf("Opened", "Unread") }
    // Inline images that the HTML shows itself are not listed again as attachments.
    val listed = mail.attachments.filter { a ->
        !(showHtml && a.inline && a.contentId != null && mail.html?.contains("cid:${a.contentId}") == true)
    }

    LazyColumn(contentPadding = PaddingValues(bottom = 32.dp)) {
        item {
            SelectionContainer {
                Text(
                    mail.subject.ifBlank { "(no subject)" },
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
        }
        if (shownLabels.isNotEmpty()) {
            item {
                FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    shownLabels.forEach { l ->
                        if (l == "Starred") Icon(Icons.Default.Star, "Starred", tint = Color(0xFFF4B400), modifier = Modifier.padding(top = 6.dp))
                        else SuggestionChip(onClick = {}, label = { Text(labelTitle(l), style = MaterialTheme.typography.labelSmall) })
                    }
                }
            }
        }
        item {
            val from = mail.from.firstOrNull()
            Row(
                Modifier.fillMaxWidth().clickable { details = !details }.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Avatar(from?.display ?: "?")
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(from?.display ?: "(unknown sender)", fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        if (details) formatFullDate(row.date) else "to " + mail.to.joinToString(", ") { it.display }.ifBlank { "(no recipients)" },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = if (details) 3 else 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(formatListDate(row.date), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (details) {
            item {
                SelectionContainer {
                    Column(
                        Modifier.padding(horizontal = 16.dp).fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(12.dp)).padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        HeaderLine("From", mail.from)
                        HeaderLine("Reply-To", mail.replyTo)
                        HeaderLine("To", mail.to)
                        HeaderLine("Cc", mail.cc)
                        HeaderLine("Bcc", mail.bcc)
                        Text("Date: ${mail.dateHeader ?: formatFullDate(row.date)}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        if (threadSize > 1) {
            item {
                AssistChip(
                    onClick = openThread,
                    label = { Text("$threadSize emails in this conversation") },
                    leadingIcon = { Icon(Icons.Default.Forum, null, Modifier.size(18.dp)) },
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
        }
        if (hasHtml && hasText) {
            item {
                Row(Modifier.padding(horizontal = 8.dp)) {
                    TextButton(onClick = { showHtml = !showHtml }) {
                        Text(if (showHtml) "Show plain text" else "Show formatted")
                    }
                }
            }
        }
        item { HorizontalDivider(Modifier.padding(vertical = 8.dp)) }
        item {
            when {
                showHtml && hasHtml -> HtmlBody(mail)
                hasText -> PlainBody(mail.text!!)
                hasHtml -> PlainBody(Html.toText(mail.html!!))
                else -> Text("(This email has no text.)", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (listed.isNotEmpty()) {
            item {
                Text(
                    "${listed.size} attachment" + if (listed.size == 1) "" else "s",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 8.dp),
                )
            }
            items(listed, key = { it.index }) { a -> AttachmentCard(a, onOpenAttachment, onSaveAttachment) }
        }
    }
}

@Composable
private fun HeaderLine(name: String, list: List<Address>) {
    if (list.isEmpty()) return
    Text("$name: " + list.joinToString(", "), style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun PlainBody(text: String) {
    val color = MaterialTheme.colorScheme.primary
    val annotated = remember(text) { linkify(text.trimEnd(), color) }
    SelectionContainer {
        Text(annotated, Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Default)
    }
}

/**
 * Shows the HTML part in a WebView with JavaScript off. The app has no internet permission, so remote
 * images and trackers never load; images sent inside the email (cid:) are put in as data URIs.
 */
@Composable
private fun HtmlBody(mail: ParsedMail) {
    val html = remember(mail) { prepareHtml(mail) }
    AndroidView(
        modifier = Modifier.fillMaxWidth(),
        factory = { context ->
            WebView(context).apply {
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                setBackgroundColor(AndroidColor.WHITE)
                settings.javaScriptEnabled = false
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.blockNetworkLoads = true
                settings.loadWithOverviewMode = true
                settings.useWideViewPort = true
                settings.builtInZoomControls = true
                settings.displayZoomControls = false
                isVerticalScrollBarEnabled = false
                webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                        val url = request.url
                        if (url.scheme in setOf("http", "https", "mailto", "tel")) {
                            runCatching { view.context.startActivity(Intent(Intent.ACTION_VIEW, url).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        }
                        return true
                    }
                }
                loadDataWithBaseURL(null, html, "text/html", "utf-8", null)
            }
        },
    )
}

private fun prepareHtml(mail: ParsedMail): String {
    var html = mail.html.orEmpty()
    var budget = 8 shl 20
    for (a in mail.attachments) {
        val cid = a.contentId ?: continue
        if (!html.contains("cid:$cid") || !a.mimeType.startsWith("image/") || a.size > budget) continue
        val data = Base64.encodeToString(a.bytes(), Base64.NO_WRAP)
        budget -= a.size
        html = html.replace("cid:$cid", "data:${a.mimeType};base64,$data")
    }
    val head = """<meta name="viewport" content="width=device-width, initial-scale=1">""" +
        "<style>body{margin:12px;word-wrap:break-word;font-family:sans-serif}img{max-width:100%;height:auto}" +
        "pre{white-space:pre-wrap}table{max-width:100%}</style>"
    val headTag = Regex("(?i)<head[^>]*>").find(html)
    return if (headTag != null) html.substring(0, headTag.range.last + 1) + head + html.substring(headTag.range.last + 1)
    else "<html><head>$head</head><body>$html</body></html>"
}

@Composable
private fun AttachmentCard(a: Attachment, onOpen: (Attachment) -> Unit, onSave: (Attachment) -> Unit) {
    OutlinedCard(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clickable { onOpen(a) },
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.AutoMirrored.Filled.InsertDriveFile, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(a.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${a.mimeType} · ${formatSize(a.size.toLong())}",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = { onSave(a) }) { Icon(Icons.Default.Download, "Save ${a.name}") }
        }
    }
}

private fun fileNameFor(subject: String) =
    subject.replace(Regex("""[\\/:*?"<>|\n\r\t]"""), " ").trim().take(80).ifBlank { "email" }
