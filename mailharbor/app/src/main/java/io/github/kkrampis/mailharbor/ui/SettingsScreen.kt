package io.github.kkrampis.mailharbor.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.kkrampis.mailharbor.data.SwipeAction
import io.github.kkrampis.mailharbor.mail.Labels
import io.github.kkrampis.mailharbor.work.Notifications

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(vm: MailViewModel, compose: ComposeViewModel) {
    val s = vm.settings
    val context = LocalContext.current
    var notify by remember { mutableStateOf(s.notifyCategories) }
    var signature by remember { mutableStateOf(s.signature) }
    var undo by remember { mutableIntStateOf(s.undoSeconds) }
    var images by remember { mutableStateOf(s.alwaysImages) }
    var right by remember { mutableStateOf(s.swipeRight) }
    var left by remember { mutableStateOf(s.swipeLeft) }
    var leaving by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (!ok) vm.note("Notifications are off for MailHarbor in Android's settings.")
    }
    Scaffold(topBar = { BackBar("Settings", { vm.back() }) }) { padding ->
        Column(Modifier.padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(vm.email, style = MaterialTheme.typography.titleMedium)
                    Text(if (vm.demo) "Sample mail" else "Signed in with Google", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
                OutlinedButton({ leaving = true }) { Text("Sign out") }
            }
            Title("Notify me about new mail in")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Labels.CATEGORIES.forEach { c ->
                    FilterChip(c in notify, {
                        notify = if (c in notify) notify - c else notify + c
                        vm.setNotify(notify)
                        if (notify.isNotEmpty() && !Notifications.allowed(context) && android.os.Build.VERSION.SDK_INT >= 33) permission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                    }, { Text(Labels.title(c)) })
                }
            }
            Text("New mail is checked about every 15 minutes in the background.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Title("Swiping an email")
            Choice("To the right", right.title, SwipeAction.entries.map { it.title }) { right = SwipeAction.entries[it]; s.swipeRight = right }
            Choice("To the left", left.title, SwipeAction.entries.map { it.title }) { left = SwipeAction.entries[it]; s.swipeLeft = left }
            Title("Writing")
            val times = listOf(0, 5, 10, 20, 30)
            Choice("Time to undo sending", if (undo == 0) "Off" else "$undo seconds", times.map { if (it == 0) "Off" else "$it seconds" }) { undo = times[it]; s.undoSeconds = undo }
            OutlinedTextField(signature, { signature = it; s.signature = it }, Modifier.fillMaxWidth(), label = { Text("Signature") }, minLines = 2)
            Title("Privacy")
            Tick("Always show remote images", images) { images = it; s.alwaysImages = it }
            Text("When this is off, images load only for senders you allow. Remote images can tell a sender when and where you opened an email.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (s.trustedSenders.isNotEmpty()) TextButton({ s.trustedSenders = emptySet(); vm.note("No sender shows images on its own now.") }) { Text("Forget allowed senders") }
        }
    }
    if (leaving) Confirm("Sign out?", "Mail saved on this phone is removed. Nothing changes in Gmail.", "Sign out", { leaving = false }) { compose.start(); vm.signOut() }
}

@Composable
private fun Title(text: String) = Text(text, Modifier.padding(top = 16.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)

@Composable
fun Choice(name: String, value: String, options: List<String>, pick: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Row(Modifier.fillMaxWidth().clickable { open = true }.padding(vertical = 12.dp)) {
            Text(name, Modifier.weight(1f))
            Text(value, color = MaterialTheme.colorScheme.primary)
        }
        DropdownMenu(open, { open = false }) { options.forEachIndexed { i, o -> DropdownMenuItem({ Text(o) }, { open = false; pick(i) }) } }
    }
}
