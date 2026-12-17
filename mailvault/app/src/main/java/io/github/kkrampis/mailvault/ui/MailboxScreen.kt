package io.github.kkrampis.mailvault.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.horizontalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AllInbox
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Drafts
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Report
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.DrawerValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.kkrampis.mailvault.data.ImportProgress
import io.github.kkrampis.mailvault.data.LabelCount
import io.github.kkrampis.mailvault.data.MessageRow
import io.github.kkrampis.mailvault.data.Sort
import kotlinx.coroutines.launch

@Composable
fun MailboxScreen(vm: MailViewModel, openMessage: (MessageRow) -> Unit, openFiles: () -> Unit) {
    val query by vm.query.collectAsStateWithLifecycle()
    val list by vm.list.collectAsStateWithLifecycle()
    val labels by vm.labels.collectAsStateWithLifecycle()
    val allCount by vm.allCount.collectAsStateWithLifecycle()
    val sources by vm.sources.collectAsStateWithLifecycle()
    val importing by ImportProgress.state.collectAsStateWithLifecycle()
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    ModalNavigationDrawer(
        drawerState = drawer,
        drawerContent = {
            LabelDrawer(labels, allCount, query.label, onPick = {
                vm.setLabel(it)
                scope.launch { drawer.close() }
            }, onFiles = {
                scope.launch { drawer.close() }
                openFiles()
            })
        },
    ) {
        Column(Modifier.fillMaxSize()) {
            SearchRow(query.text, onText = vm::setText, onMenu = { scope.launch { drawer.open() } })
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = true,
                    onClick = { scope.launch { drawer.open() } },
                    label = { Text(query.label?.let { labelTitle(it) } ?: "All mail") },
                    leadingIcon = { Icon(labelIcon(query.label), null, Modifier.size(18.dp)) },
                    trailingIcon = if (query.label != null) {
                        { Icon(Icons.Default.Close, "Clear label", Modifier.size(18.dp).clickable { vm.setLabel(null) }) }
                    } else null,
                )
                FilterChip(
                    selected = query.attachmentsOnly,
                    onClick = vm::toggleAttachments,
                    label = { Text("Attachments") },
                    leadingIcon = { Icon(Icons.Default.AttachFile, null, Modifier.size(18.dp)) },
                )
                FilterChip(
                    selected = false,
                    onClick = vm::toggleSort,
                    label = { Text(if (query.sort == Sort.Newest) "Newest first" else "Oldest first") },
                    leadingIcon = {
                        Icon(if (query.sort == Sort.Newest) Icons.Default.ArrowDownward else Icons.Default.ArrowUpward, null, Modifier.size(18.dp))
                    },
                )
            }
            importing?.let { ImportBanner(it, onClick = openFiles) }

            when {
                sources.isEmpty() && !list.loading -> Welcome(openFiles)
                else -> MessageList(
                    list = list,
                    searching = query.text.isNotBlank() || query.label != null || query.attachmentsOnly,
                    onOpen = openMessage,
                    onLoadMore = vm::loadMore,
                )
            }
        }
    }
}

@Composable
private fun SearchRow(text: String, onText: (String) -> Unit, onMenu: () -> Unit) {
    TextField(
        value = text,
        onValueChange = onText,
        modifier = Modifier.fillMaxWidth().padding(12.dp).clip(CircleShape),
        placeholder = { Text("Search mail") },
        singleLine = true,
        leadingIcon = { IconButton(onClick = onMenu) { Icon(Icons.Default.Menu, "Labels") } },
        trailingIcon = {
            if (text.isNotEmpty()) IconButton(onClick = { onText("") }) { Icon(Icons.Default.Close, "Clear") }
            else Icon(Icons.Default.Search, null)
        },
        colors = TextFieldDefaults.colors(
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
        ),
    )
}

@Composable
private fun MessageList(list: ListState, searching: Boolean, onOpen: (MessageRow) -> Unit, onLoadMore: () -> Unit) {
    val state = rememberLazyListState()
    val nearEnd by remember {
        derivedStateOf {
            val last = state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            last >= state.layoutInfo.totalItemsCount - 20
        }
    }
    LaunchedEffect(state, list.rows.size) {
        snapshotFlow { nearEnd }.collect { if (it) onLoadMore() }
    }
    LaunchedEffect(list.rows.firstOrNull()?.id, list.total) {
        if (state.firstVisibleItemIndex > 0 && list.rows.size <= 100) state.scrollToItem(0)
    }
    Text(
        when {
            list.loading && list.rows.isEmpty() -> "Loading…"
            else -> "%,d %s".format(list.total, if (list.total == 1) "email" else "emails")
        },
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
    )
    if (!list.loading && list.rows.isEmpty()) {
        Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.TopCenter) {
            Text(
                if (searching) "No emails match. Searches match the start of words, in the subject, people and text." else "No emails yet.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }
    LazyColumn(state = state, contentPadding = PaddingValues(bottom = 24.dp)) {
        items(list.rows, key = { it.id }) { row ->
            MessageItem(row) { onOpen(row) }
        }
        if (!list.endReached) {
            item {
                Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                }
            }
        }
    }
}

@Composable
private fun MessageItem(row: MessageRow, onClick: () -> Unit) {
    val sender = row.fromName.ifBlank { row.fromEmail }.ifBlank { "(unknown sender)" }
    val weight = if (row.unread) FontWeight.Bold else FontWeight.Normal
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Avatar(sender)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (row.labels.any { it == "Sent" } && row.to.isNotBlank()) "To: ${row.to}" else sender,
                    fontWeight = weight, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    formatListDate(row.date),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = weight,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                row.subject.ifBlank { "(no subject)" },
                fontWeight = weight, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    row.snippet,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                if (row.hasAttachments) {
                    Icon(Icons.Default.AttachFile, "Has attachments", Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (row.starred) Icon(Icons.Default.Star, "Starred", Modifier.size(16.dp), tint = Color(0xFFF4B400))
            }
        }
    }
}

@Composable
fun Avatar(name: String, size: Int = 40) {
    val letter = name.trim().trimStart('"', '\'', '(').firstOrNull()?.uppercaseChar() ?: '?'
    val palette = listOf(0xFFE57373, 0xFF64B5F6, 0xFF81C784, 0xFFFFB74D, 0xFFBA68C8, 0xFF4DB6AC, 0xFFF06292, 0xFF7986CB)
    val color = Color(palette[(name.lowercase().hashCode() and 0x7fffffff) % palette.size])
    Box(Modifier.size(size.dp).clip(CircleShape).background(color), contentAlignment = Alignment.Center) {
        Text(letter.toString(), color = Color.White, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun LabelDrawer(labels: List<LabelCount>, allCount: Int, selected: String?, onPick: (String?) -> Unit, onFiles: () -> Unit) {
    // Gmail's system labels first, in Gmail's order, then categories, then the user's own labels.
    val order = listOf("Inbox", "Starred", "Important", "Sent", "Drafts", "Archived", "Chat", "Spam", "Trash", "Unread", "Opened")
    val system = order.mapNotNull { name -> labels.firstOrNull { it.name == name } }
    val categories = labels.filter { it.name.startsWith("Category ") }.sortedBy { it.name }
    val own = labels.filter { it !in system && it !in categories }.sortedBy { it.name.lowercase() }
    ModalDrawerSheet {
        LazyColumn(contentPadding = PaddingValues(vertical = 12.dp)) {
            item {
                Text("MailVault", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 28.dp, vertical = 12.dp))
            }
            item { DrawerItem("All mail", allCount, Icons.Default.AllInbox, selected == null) { onPick(null) } }
            items(system) { DrawerItem(labelTitle(it.name), it.count, labelIcon(it.name), selected == it.name) { onPick(it.name) } }
            if (categories.isNotEmpty()) {
                item { DrawerHeader("Categories") }
                items(categories) { DrawerItem(labelTitle(it.name), it.count, labelIcon(it.name), selected == it.name) { onPick(it.name) } }
            }
            if (own.isNotEmpty()) {
                item { DrawerHeader("Labels") }
                items(own) { DrawerItem(it.name, it.count, labelIcon(it.name), selected == it.name) { onPick(it.name) } }
            }
            item { HorizontalDivider(Modifier.padding(vertical = 8.dp)) }
            item {
                NavigationDrawerItem(
                    label = { Text("Mailbox files") },
                    icon = { Icon(Icons.Default.FolderOpen, null) },
                    selected = false,
                    onClick = onFiles,
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
            }
        }
    }
}

@Composable
private fun DrawerHeader(text: String) {
    Text(
        text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 28.dp, top = 16.dp, bottom = 8.dp),
    )
}

@Composable
private fun DrawerItem(label: String, count: Int, icon: ImageVector, selected: Boolean, onClick: () -> Unit) {
    NavigationDrawerItem(
        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        icon = { Icon(icon, null) },
        badge = { Text("%,d".format(count), style = MaterialTheme.typography.labelSmall) },
        selected = selected,
        onClick = onClick,
        modifier = Modifier.padding(horizontal = 12.dp).height(48.dp),
    )
}

fun labelTitle(label: String) = label.removePrefix("Category ")

fun labelIcon(label: String?): ImageVector = when (label) {
    null -> Icons.Default.AllInbox
    "Inbox" -> Icons.Default.Inbox
    "Starred" -> Icons.Default.StarBorder
    "Sent" -> Icons.AutoMirrored.Filled.Send
    "Drafts" -> Icons.Default.Drafts
    "Spam" -> Icons.Default.Report
    "Trash" -> Icons.Default.Delete
    else -> Icons.AutoMirrored.Filled.Label
}

@Composable
private fun Welcome(openFiles: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Read your Gmail export", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Google Takeout saves Gmail as .mbox files (a plain-text mailbox format, not OPML). " +
                "Open the .mbox file, or the whole Takeout .zip or .tgz, and MailVault indexes it so you can browse, " +
                "search and read every email offline.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        androidx.compose.material3.Button(onClick = openFiles) {
            Icon(Icons.Default.FolderOpen, null)
            Spacer(Modifier.width(8.dp))
            Text("Open a Takeout file")
        }
    }
}
