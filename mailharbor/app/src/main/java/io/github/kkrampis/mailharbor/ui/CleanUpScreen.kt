package io.github.kkrampis.mailharbor.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.kkrampis.mailharbor.mail.Mailbox

/** Who fills up a tab, with one place to unsubscribe and clear them out. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CleanUpScreen(vm: MailViewModel) {
    var tab by remember { mutableStateOf(Mailbox.PROMOTIONS) }
    var leaving by remember { mutableStateOf<SenderGroup?>(null) }
    var trashing by remember { mutableStateOf<SenderGroup?>(null) }
    LaunchedEffect(tab) { vm.loadSenders(tab) }
    Scaffold(topBar = { BackBar("Clean up senders", { vm.back() }) }) { padding ->
        Column(Modifier.padding(padding)) {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Mailbox.TABS.drop(1).forEach { t -> FilterChip(tab == t, { tab = t }, { Text(t.title) }) }
            }
            if (vm.senders == null || vm.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 80.dp)) {
                val list = vm.senders.orEmpty()
                item { Text("Senders in the newest 300 conversations of this tab. Archive and Trash act on everything the sender has here.", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium) }
                if (vm.senders != null && list.isEmpty()) item { Empty("All clear", "There is no mail in ${tab.title}.") }
                items(list, key = { it.sender.email }) { g ->
                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 10.dp)) {
                        Avatar(g.sender)
                        Column(Modifier.padding(start = 12.dp)) {
                            Text(g.sender.display, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${g.count} emails, ${g.unread} unread. Latest: ${g.latest.subject}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            FlowRow(verticalArrangement = Arrangement.Center) {
                                if (g.unsubscribe != null) TextButton({ leaving = g }) { Text("Unsubscribe") }
                                TextButton({ vm.clearSender(g, tab, false) }, enabled = !vm.busy) { Text("Archive all") }
                                TextButton({ trashing = g }, enabled = !vm.busy) { Text("Trash all") }
                            }
                        }
                    }
                    HorizontalDivider()
                }
            }
        }
    }
    leaving?.let { g -> UnsubscribeDialog(vm, g.unsubscribe!!, g.sender.display) { leaving = null } }
    trashing?.let { g ->
        Confirm("Trash everything from ${g.sender.display}?", "This covers all of its mail in ${tab.title}. Gmail deletes trashed mail for good after 30 days.", "Trash all", { trashing = null }) { vm.clearSender(g, tab, true) }
    }
}
