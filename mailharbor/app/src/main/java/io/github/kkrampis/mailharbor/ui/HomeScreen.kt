package io.github.kkrampis.mailharbor.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.automirrored.filled.LabelImportant
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.kkrampis.mailharbor.calendar.EventDraft
import io.github.kkrampis.mailharbor.data.SwipeAction
import io.github.kkrampis.mailharbor.mail.Address
import io.github.kkrampis.mailharbor.mail.Labels
import io.github.kkrampis.mailharbor.mail.Mailbox
import io.github.kkrampis.mailharbor.mail.QuickFilter
import io.github.kkrampis.mailharbor.mail.ThreadSummary
import kotlinx.coroutines.launch

val STAR = Color(0xFFF4B400)

fun iconOf(b: Mailbox): ImageVector = when (b) {
    Mailbox.PRIMARY -> Icons.Default.Inbox
    Mailbox.PROMOTIONS -> Icons.Default.LocalOffer
    Mailbox.SOCIAL -> Icons.Default.People
    Mailbox.UPDATES -> Icons.Default.Info
    Mailbox.FORUMS -> Icons.Default.Forum
    Mailbox.ALL_INBOX -> Icons.Default.AllInbox
    Mailbox.STARRED -> Icons.Default.Star
    Mailbox.IMPORTANT -> Icons.AutoMirrored.Filled.LabelImportant
    Mailbox.SENT -> Icons.AutoMirrored.Filled.Send
    Mailbox.DRAFTS -> Icons.Default.Drafts
    Mailbox.ALL_MAIL -> Icons.Default.Mail
    Mailbox.SPAM -> Icons.Default.Report
    Mailbox.TRASH -> Icons.Default.Delete
    else -> Icons.AutoMirrored.Filled.Label
}

/** The colors Gmail uses for its tabs. */
fun colorOf(category: String?): Color = when (category) {
    Labels.PROMOTIONS -> Color(0xFF188038)
    Labels.SOCIAL -> Color(0xFF1A73E8)
    Labels.UPDATES -> Color(0xFFE37400)
    Labels.FORUMS -> Color(0xFF9334E6)
    else -> Color(0xFFD93025)
}

@Composable
fun HomeScreen(vm: MailViewModel, compose: ComposeViewModel, calendar: CalendarViewModel) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    LaunchedEffect(drawer.targetValue) { vm.drawerOpen = drawer.targetValue == DrawerValue.Open }
    BackHandler(enabled = drawer.isOpen) { scope.launch { drawer.close() } }
    BackHandler(enabled = !drawer.isOpen && (tab == 1 || vm.selected.isNotEmpty() || vm.box != Mailbox.PRIMARY)) {
        when {
            tab == 1 -> tab = 0
            vm.selected.isNotEmpty() -> vm.selected = emptySet()
            else -> vm.open(Mailbox.PRIMARY)
        }
    }
    ModalNavigationDrawer(
        drawerState = drawer,
        gesturesEnabled = drawer.isOpen,
        drawerContent = {
            // Closed before another screen opens, so it is not still open on the way back.
            Drawer(vm, leave = { to -> scope.launch { drawer.snapTo(DrawerValue.Closed); vm.go(to) } }) { scope.launch { drawer.close() } }
        },
    ) {
        Scaffold(
            topBar = {
                when {
                    tab == 1 -> CalendarTopBar(vm, calendar)
                    vm.selected.isNotEmpty() -> SelectionBar(vm)
                    else -> SearchBar(vm) { scope.launch { drawer.open() } }
                }
            },
            bottomBar = {
                NavigationBar {
                    val total = vm.unread[Labels.PERSONAL] ?: 0
                    NavigationBarItem(tab == 0, { tab = 0 }, {
                        BadgedBox(badge = { if (total > 0) Badge { Text(count(total)) } }) { Icon(Icons.Default.Mail, null) }
                    }, label = { Text("Mail") })
                    NavigationBarItem(tab == 1, { tab = 1; calendar.load(vm) }, { Icon(Icons.Default.CalendarMonth, null) }, label = { Text("Calendar") })
                }
            },
            floatingActionButton = {
                if (tab == 0) ExtendedFloatingActionButton(
                    onClick = { compose.start(); vm.go(Screen.Compose) },
                    icon = { Icon(Icons.Default.Edit, "Compose") }, text = { Text("Compose") },
                ) else FloatingActionButton(onClick = { vm.go(Screen.EventEdit(EventDraft.on(calendar.day))) }) { Icon(Icons.Default.Add, "New event") }
            },
        ) { padding ->
            Box(Modifier.padding(padding).fillMaxSize()) {
                if (tab == 0) MailList(vm, calendar) else CalendarPane(vm, calendar)
            }
        }
    }
}

fun count(n: Int) = if (n >= 100) "99+" else "$n"

@Composable
private fun SearchBar(vm: MailViewModel, openDrawer: () -> Unit) {
    Surface(
        Modifier.statusBarsPadding().padding(horizontal = 12.dp, vertical = 6.dp).fillMaxWidth().height(52.dp),
        shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = openDrawer) { Icon(Icons.Default.Menu, "Folders and labels") }
            val searching = vm.box.title == "Search"
            Text(
                if (searching) vm.box.query else "Search mail",
                Modifier.weight(1f).clickable { vm.go(Screen.Search) }.padding(vertical = 12.dp),
                color = if (searching) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (searching) IconButton(onClick = { vm.open(Mailbox.PRIMARY) }) { Icon(Icons.Default.Close, "Close search") }
            IconButton(onClick = { vm.go(Screen.Settings) }) { Avatar(Address("", vm.email), Modifier.size(32.dp)) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectionBar(vm: MailViewModel) {
    val ids = vm.selected
    var menu by remember { mutableStateOf(false) }
    val chosen = vm.rows.filter { it.id in ids }
    TopAppBar(
        title = { Text("${ids.size}") },
        navigationIcon = { IconButton(onClick = { vm.selected = emptySet() }) { Icon(Icons.Default.Close, "Clear selection") } },
        actions = {
            IconButton(onClick = { vm.archive(ids) }) { Icon(Icons.Default.Archive, "Archive") }
            IconButton(onClick = { vm.trash(ids) }) { Icon(Icons.Default.Delete, "Move to trash") }
            val anyUnread = chosen.any { it.unread }
            IconButton(onClick = { vm.read(ids, anyUnread) }) {
                Icon(if (anyUnread) Icons.Default.MarkEmailRead else Icons.Default.MarkEmailUnread, if (anyUnread) "Mark read" else "Mark unread")
            }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "More") }
                ActionsMenu(vm, menu, { menu = false }, ids, chosen.flatMapTo(mutableSetOf()) { it.labels })
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    )
}

/** Actions shared by the selection bar and the conversation screen. */
@Composable
fun ActionsMenu(vm: MailViewModel, open: Boolean, close: () -> Unit, ids: Set<String>, labels: Set<String>, extra: @Composable ColumnScope.() -> Unit = {}) {
    var labelling by remember { mutableStateOf(false) }
    @Composable
    fun item(text: String, icon: ImageVector, tint: Color? = null, run: () -> Unit) = DropdownMenuItem(
        text = { Text(text) }, leadingIcon = { Icon(icon, null, tint = tint ?: LocalContentColor.current) }, onClick = { close(); run() },
    )
    DropdownMenu(open, close) {
        extra()
        if (vm.selected.isNotEmpty()) item("Select all", Icons.Default.SelectAll) { vm.selected = vm.rows.map { it.id }.toSet() }
        item(if (Labels.STARRED in labels) "Remove star" else "Star", Icons.Default.Star) { vm.star(ids, Labels.STARRED !in labels) }
        item("Labels", Icons.AutoMirrored.Filled.Label) { labelling = true }
        if (Labels.INBOX !in labels) item("Move to inbox", Icons.Default.Inbox) { vm.toInbox(ids) }
        if (Labels.SPAM !in labels) item("Report spam", Icons.Default.Report) { vm.spam(ids) }
        HorizontalDivider()
        for (t in Mailbox.TABS) if (t.category !in labels || t.category == Labels.PERSONAL && labels.any { it in Labels.CATEGORIES - Labels.PERSONAL }) {
            item("Move to ${t.title}", iconOf(t), colorOf(t.category)) { vm.moveTo(ids, t.category!!) }
        }
    }
    if (labelling) LabelDialog(vm, ids, labels) { labelling = false }
}

@Composable
private fun LabelDialog(vm: MailViewModel, ids: Set<String>, current: Set<String>, close: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var on by remember { mutableStateOf(current) }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Labels") },
        text = {
            LazyColumn {
                items(vm.labels, key = { it.id }) { l ->
                    Row(
                        Modifier.fillMaxWidth().clickable {
                            val add = l.id !in on
                            on = if (add) on + l.id else on - l.id
                            vm.label(ids, l, add)
                        },
                        verticalAlignment = Alignment.CenterVertically,
                    ) { Checkbox(l.id in on, null, Modifier.padding(12.dp)); Text(l.name) }
                }
                item { OutlinedTextField(name, { name = it }, label = { Text("New label") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
            }
        },
        confirmButton = { TextButton(onClick = { if (name.isNotBlank()) vm.newLabel(name, ids); close() }) { Text("Done") } },
    )
}

@Composable
private fun Drawer(vm: MailViewModel, leave: (Screen) -> Unit, close: () -> Unit) {
    ModalDrawerSheet {
        LazyColumn(Modifier.testTag("drawer"), contentPadding = PaddingValues(12.dp)) {
            item {
                Text("MailHarbor", Modifier.padding(start = 16.dp, top = 12.dp), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(vm.email, Modifier.padding(start = 16.dp, bottom = 12.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            fun boxes(list: List<Mailbox>) = items(list, key = { it.key }) { b ->
                NavigationDrawerItem(
                    label = { Text(b.title, maxLines = 1, overflow = TextOverflow.Ellipsis) }, selected = vm.box == b,
                    onClick = { vm.open(b); close() },
                    icon = { Icon(iconOf(b), null, tint = if (b.category != null) colorOf(b.category) else LocalContentColor.current) },
                    badge = { vm.unread[b.category]?.takeIf { it > 0 }?.let { Text(count(it)) } },
                )
            }
            boxes(listOf(Mailbox.ALL_INBOX) + Mailbox.TABS)
            item { HorizontalDivider(Modifier.padding(vertical = 8.dp)) }
            boxes(Mailbox.FOLDERS)
            if (vm.labels.isNotEmpty()) {
                item { Text("Labels", Modifier.padding(start = 16.dp, top = 16.dp, bottom = 8.dp), style = MaterialTheme.typography.titleSmall) }
                items(vm.labels, key = { "l" + it.id }) { l ->
                    NavigationDrawerItem(
                        label = { Text(l.name, maxLines = 1, overflow = TextOverflow.Ellipsis) }, selected = vm.box == Mailbox.label(l),
                        onClick = { vm.open(Mailbox.label(l)); close() },
                        icon = { Icon(Icons.AutoMirrored.Filled.Label, null, tint = parseColor(l.color, MaterialTheme.colorScheme.onSurfaceVariant)) },
                    )
                }
            }
            item {
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                NavigationDrawerItem({ Text("Clean up senders") }, false, { leave(Screen.CleanUp) }, icon = { Icon(Icons.Default.CleaningServices, null) })
                NavigationDrawerItem({ Text("Rules") }, false, { leave(Screen.Rules) }, icon = { Icon(Icons.Default.FilterAlt, null) })
                NavigationDrawerItem({ Text("Settings") }, false, { leave(Screen.Settings) }, icon = { Icon(Icons.Default.Settings, null) })
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MailList(vm: MailViewModel, calendar: CalendarViewModel) {
    val context = LocalContext.current
    Column {
        if (vm.box in Mailbox.TABS) {
            ScrollableTabRow(Mailbox.TABS.indexOf(vm.box), edgePadding = 8.dp, containerColor = MaterialTheme.colorScheme.surface) {
                for (t in Mailbox.TABS) {
                    val here = vm.box == t
                    val tint = if (here) colorOf(t.category) else MaterialTheme.colorScheme.onSurfaceVariant
                    Tab(here, { if (!here) vm.open(t) }, Modifier.height(48.dp)) {
                        Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(iconOf(t), null, Modifier.size(18.dp), tint = tint)
                            Text(t.title, Modifier.padding(start = 6.dp), color = if (here) MaterialTheme.colorScheme.onSurface else tint, fontWeight = if (here) FontWeight.SemiBold else null)
                            val n = vm.unread[t.category] ?: 0
                            if (n > 0) Text(
                                count(n), Modifier.padding(start = 6.dp).background(colorOf(t.category), CircleShape).padding(horizontal = 6.dp, vertical = 1.dp),
                                color = Color.White, style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                }
            }
        } else if (vm.box.title != "Search") {
            Text(vm.box.title, Modifier.padding(start = 16.dp, top = 8.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (f in QuickFilter.entries) FilterChip(
                f in vm.filters, { vm.toggle(f) }, { Text(f.title) },
                leadingIcon = if (f in vm.filters) ({ Icon(Icons.Default.Check, null, Modifier.size(16.dp)) }) else null,
            )
        }
        if (vm.loading && vm.rows.isEmpty()) LinearProgressIndicator(Modifier.fillMaxWidth())
        PullToRefreshBox(vm.loading && vm.rows.isNotEmpty(), { vm.refresh() }, Modifier.fillMaxSize()) {
            val state = rememberLazyListState()
            val nearEnd by remember { derivedStateOf { (state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= state.layoutInfo.totalItemsCount - 6 } }
            LaunchedEffect(nearEnd, vm.next, vm.loading) { if (nearEnd && vm.next != null) vm.more() }
            // A new view starts at the top; coming back from an email does not move the list.
            val view = vm.box.key + vm.filters
            var shown by rememberSaveable { mutableStateOf(view) }
            LaunchedEffect(view) { if (shown != view) { shown = view; state.scrollToItem(0) } }
            LazyColumn(Modifier.fillMaxSize(), state, contentPadding = PaddingValues(bottom = 96.dp)) {
                if (vm.demo) item(key = "demo") {
                    Banner("This is sample mail. Nothing here is real or leaves the phone.", "Leave") { vm.signOut() }
                }
                if (vm.signIn != null) item(key = "signin") {
                    Banner("Google needs you to sign in again.", "Sign in") { vm.reconnect { context.browse(it) } }
                }
                vm.error?.takeIf { vm.signIn == null }?.let { e -> item(key = "error") { Banner(e, "Retry") { vm.refresh() } } }
                if (vm.box == Mailbox.PRIMARY) calendar.nextToday()?.let { e ->
                    item(key = "next") {
                        Row(
                            Modifier.fillMaxWidth().clickable { vm.go(Screen.EventDetail(e)) }.padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Default.Event, null, Modifier.size(20.dp), tint = parseColor(e.color, MaterialTheme.colorScheme.primary))
                            Text("Next: ${e.title}", Modifier.weight(1f).padding(start = 12.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(formatTime((e.start as io.github.kkrampis.mailharbor.calendar.EventTime.At).time.toLocalTime()), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                items(vm.rows, key = { it.id }) { r -> Swipeable(vm, r) { ThreadRow(vm, r) } }
                if (vm.loadingMore) item(key = "more") { Box(Modifier.fillMaxWidth().padding(16.dp), Alignment.Center) { CircularProgressIndicator(Modifier.size(24.dp)) } }
                if (vm.rows.isEmpty() && !vm.loading && vm.error == null) item(key = "empty") {
                    Empty("Nothing here", if (vm.filters.isEmpty()) "No mail in ${vm.box.title}." else "No mail matches these filters.", Modifier.padding(top = 48.dp))
                }
            }
        }
    }
}

@Composable
private fun Banner(text: String, action: String, run: () -> Unit) {
    Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
        Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, Modifier.weight(1f).padding(vertical = 12.dp), style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = run) { Text(action) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Swipeable(vm: MailViewModel, r: ThreadSummary, content: @Composable () -> Unit) {
    val right = vm.settings.swipeRight
    val left = vm.settings.swipeLeft
    val current by rememberUpdatedState(r)
    // Never settles in the swiped position: the action removes the row, or it slides back.
    val state = rememberSwipeToDismissBoxState(confirmValueChange = { v ->
        when (v) {
            SwipeToDismissBoxValue.StartToEnd -> vm.swipe(current, right)
            SwipeToDismissBoxValue.EndToStart -> vm.swipe(current, left)
            SwipeToDismissBoxValue.Settled -> Unit
        }
        v == SwipeToDismissBoxValue.Settled
    })
    SwipeToDismissBox(
        state,
        enableDismissFromStartToEnd = right != SwipeAction.NONE && vm.selected.isEmpty(),
        enableDismissFromEndToStart = left != SwipeAction.NONE && vm.selected.isEmpty(),
        backgroundContent = {
            val toRight = state.dismissDirection == SwipeToDismissBoxValue.StartToEnd
            val a = if (toRight) right else left
            val (color, icon) = when (a) {
                SwipeAction.ARCHIVE -> Color(0xFF188038) to Icons.Default.Archive
                SwipeAction.TRASH -> Color(0xFFC5221F) to Icons.Default.Delete
                SwipeAction.READ -> Color(0xFF1A73E8) to Icons.Default.MarkEmailRead
                else -> STAR to Icons.Default.Star
            }
            if (state.dismissDirection != SwipeToDismissBoxValue.Settled) Box(
                Modifier.fillMaxSize().background(color).padding(horizontal = 24.dp),
                contentAlignment = if (toRight) Alignment.CenterStart else Alignment.CenterEnd,
            ) { Icon(icon, a.title, tint = Color.White) }
        },
    ) { content() }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ThreadRow(vm: MailViewModel, r: ThreadSummary) {
    val chosen = r.id in vm.selected
    fun pick() { vm.selected = if (chosen) vm.selected - r.id else vm.selected + r.id }
    val weight = if (r.unread) FontWeight.Bold else FontWeight.Normal
    val soft = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier.fillMaxWidth().background(if (chosen) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface)
            .combinedClickable(onLongClick = { pick() }) { if (vm.selected.isEmpty()) vm.openThread(r.id) else pick() }
            .padding(start = 12.dp, top = 10.dp, bottom = 10.dp),
    ) {
        Box(Modifier.padding(top = 2.dp).clip(CircleShape).clickable { pick() }) {
            if (chosen) Box(Modifier.size(40.dp).background(MaterialTheme.colorScheme.primary, CircleShape), Alignment.Center) { Icon(Icons.Default.Check, "Selected", tint = MaterialTheme.colorScheme.onPrimary) }
            else Avatar(r.from)
        }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val names = if (r.senders.size > 1) r.senders.joinToString(", ") { if (it.email == vm.email) "me" else it.display.substringBefore(' ') } else r.from.display
                Text(names.ifEmpty { "(draft)" }, Modifier.weight(1f, fill = false), fontWeight = weight, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (r.count > 1) Text(" ${r.count}", style = MaterialTheme.typography.labelMedium, color = soft)
                Spacer(Modifier.weight(0.01f))
            }
            Text(r.subject.ifBlank { "(no subject)" }, fontWeight = weight, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(r.snippet, style = MaterialTheme.typography.bodySmall, color = soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val chips = vm.labels.filter { it.id in r.labels }
            val category = r.labels.firstOrNull { it in Labels.CATEGORIES && it != Labels.PERSONAL && vm.box.category == null }
            if (chips.isNotEmpty() || category != null) Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                category?.let { Chip(Labels.title(it), colorOf(it)) }
                chips.take(3).forEach { Chip(it.name, parseColor(it.color, soft)) }
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            Row(Modifier.padding(end = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                if (r.hasAttachment) Icon(Icons.Default.AttachFile, "Has attachments", Modifier.size(14.dp), tint = soft)
                Text(formatListDate(r.date), style = MaterialTheme.typography.labelSmall, fontWeight = weight, color = if (r.unread) MaterialTheme.colorScheme.primary else soft)
            }
            IconButton(onClick = { vm.star(setOf(r.id), !r.starred) }) {
                Icon(if (r.starred) Icons.Default.Star else Icons.Outlined.StarBorder, if (r.starred) "Remove star" else "Star", tint = if (r.starred) STAR else soft)
            }
        }
    }
}

@Composable
fun Chip(text: String, color: Color) = Text(
    text, Modifier.background(color.copy(alpha = 0.18f), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
    style = MaterialTheme.typography.labelSmall, maxLines = 1,
)
