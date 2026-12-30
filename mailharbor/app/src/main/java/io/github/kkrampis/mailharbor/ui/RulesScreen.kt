package io.github.kkrampis.mailharbor.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.kkrampis.mailharbor.mail.Label
import io.github.kkrampis.mailharbor.mail.Labels
import io.github.kkrampis.mailharbor.mail.MailRule

/** What a rule does, in words. */
fun describe(r: MailRule, labels: List<Label>): String {
    val out = mutableListOf<String>()
    for (l in r.addLabels) out += when (l) {
        Labels.TRASH -> "delete it"
        Labels.STARRED -> "star it"
        Labels.IMPORTANT -> "mark it important"
        in Labels.CATEGORIES -> "put it in ${Labels.title(l)}"
        else -> "label it ${Labels.title(l, labels)}"
    }
    for (l in r.removeLabels) out += when (l) {
        Labels.INBOX -> "skip the inbox"
        Labels.UNREAD -> "mark it read"
        Labels.SPAM -> "never send it to spam"
        Labels.IMPORTANT -> "never mark it important"
        else -> "remove ${Labels.title(l, labels)}"
    }
    return out.joinToString(", ").replaceFirstChar { it.uppercase() }.ifEmpty { "Forward it or another action set in Gmail" }
}

@Composable
fun RulesScreen(vm: MailViewModel) {
    LaunchedEffect(Unit) { vm.loadRules() }
    var deleting by remember { mutableStateOf<MailRule?>(null) }
    Scaffold(
        topBar = { BackBar("Rules", { vm.back() }) },
        floatingActionButton = { ExtendedFloatingActionButton(onClick = { vm.go(Screen.RuleEdit(MailRule(null))) }, icon = { Icon(Icons.Default.Add, "New rule") }, text = { Text("New rule") }) },
    ) { padding ->
        val rules = vm.rules
        LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
            item { Text("Rules sort new mail as it arrives. They are your Gmail filters, so they work everywhere you use Gmail.", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            if (rules == null) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            else if (rules.isEmpty()) item { Empty("No rules yet", "Make one to send a sender to a tab, label it or skip the inbox.") }
            else items(rules, key = { it.id ?: it.hashCode() }) { r ->
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(r.asQuery().ifEmpty { "All mail" }, fontWeight = FontWeight.SemiBold)
                        Text(describe(r, vm.labels), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton({ deleting = r }) { Icon(Icons.Default.Delete, "Delete rule") }
                }
                HorizontalDivider()
            }
        }
    }
    deleting?.let { r -> Confirm("Delete this rule?", "Mail it already sorted stays where it is.", "Delete", { deleting = null }) { vm.deleteRule(r) } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RuleEditScreen(vm: MailViewModel, start: MailRule) {
    var from by remember { mutableStateOf(start.from) }
    var to by remember { mutableStateOf(start.to) }
    var subject by remember { mutableStateOf(start.subject) }
    var words by remember { mutableStateOf(start.query) }
    var attachment by remember { mutableStateOf(start.hasAttachment) }
    var category by remember { mutableStateOf<String?>(null) }
    var label by remember { mutableStateOf<String?>(null) }
    var skip by remember { mutableStateOf(false) }
    var read by remember { mutableStateOf(false) }
    var star by remember { mutableStateOf(false) }
    var neverSpam by remember { mutableStateOf(false) }
    var delete by remember { mutableStateOf(false) }
    var existing by remember { mutableStateOf(false) }

    val rule = MailRule(
        null, from, to, subject, words, attachment,
        addLabels = listOfNotNull(category, label, Labels.STARRED.takeIf { star }, Labels.TRASH.takeIf { delete }),
        removeLabels = listOfNotNull(Labels.INBOX.takeIf { skip }, Labels.UNREAD.takeIf { read }, Labels.SPAM.takeIf { neverSpam }),
    )
    val ready = rule.asQuery().isNotBlank() && (rule.addLabels.isNotEmpty() || rule.removeLabels.isNotEmpty())

    Scaffold(topBar = {
        BackBar("New rule", { vm.back() }) {
            TextButton({ vm.saveRule(rule, existing) { if (vm.screens.last() is Screen.RuleEdit) vm.back() } }, enabled = ready && !vm.busy) { Text(if (vm.busy) "Saving…" else "Save") }
        }
    }) { padding ->
        Column(Modifier.padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("When mail matches", style = MaterialTheme.typography.titleMedium)
            Field("From", from) { from = it }
            Field("To", to) { to = it }
            Field("Subject", subject) { subject = it }
            Field("Has the words", words) { words = it }
            Tick("Has an attachment", attachment) { attachment = it }
            Text("Do this", Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleMedium)
            Text("Put it in a tab", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Labels.CATEGORIES.forEach { c -> FilterChip(category == c, { category = if (category == c) null else c }, { Text(Labels.title(c)) }) }
            }
            if (vm.labels.isNotEmpty()) {
                Text("Add a label", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    vm.labels.forEach { l -> FilterChip(label == l.id, { label = if (label == l.id) null else l.id }, { Text(l.name) }) }
                }
            }
            Tick("Skip the inbox", skip) { skip = it }
            Tick("Mark as read", read) { read = it }
            Tick("Star it", star) { star = it }
            Tick("Never send it to spam", neverSpam) { neverSpam = it }
            Tick("Delete it", delete) { delete = it }
            HorizontalDivider()
            Tick("Also do this to mail I already have", existing) { existing = it }
        }
    }
}

@Composable
private fun Field(name: String, value: String, set: (String) -> Unit) = OutlinedTextField(value, set, Modifier.fillMaxWidth(), label = { Text(name) }, singleLine = true)

@Composable
fun Tick(text: String, on: Boolean, set: (Boolean) -> Unit) = Row(Modifier.fillMaxWidth().clickable { set(!on) }, verticalAlignment = Alignment.CenterVertically) {
    Checkbox(on, set)
    Text(text)
}
