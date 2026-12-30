package io.github.kkrampis.mailharbor.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
fun ComposeScreen(vm: MailViewModel, c: ComposeViewModel) {
    var asking by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { if (it.isNotEmpty()) c.attach(vm, it) }
    Scaffold(
        topBar = {
            BackBar("", onBack = { c.saveDraft(vm); vm.back() }) {
                IconButton({ pick.launch("*/*") }) { Icon(Icons.Default.AttachFile, "Attach files") }
                IconButton({ asking = true }) { Icon(Icons.Default.Delete, "Discard") }
                if (c.working || c.loading) CircularProgressIndicator(Modifier.padding(12.dp).size(24.dp), strokeWidth = 2.dp)
                else IconButton({ c.send(vm) }) { Icon(Icons.AutoMirrored.Filled.Send, "Send", tint = MaterialTheme.colorScheme.primary) }
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding).imePadding().verticalScroll(rememberScrollState())) {
            Text("From ${vm.email}", Modifier.padding(horizontal = 16.dp, vertical = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            HorizontalDivider()
            People("To", c.to, { c.to = it }, c) {
                if (!c.showCc) IconButton({ c.showCc = true }) { Icon(Icons.Default.ExpandMore, "Add Cc and Bcc") }
            }
            if (c.showCc) {
                People("Cc", c.cc, { c.cc = it }, c)
                People("Bcc", c.bcc, { c.bcc = it }, c)
            }
            Plain("Subject", c.subject, { c.subject = it }, Modifier.fillMaxWidth(), single = true)
            HorizontalDivider()
            c.files.toList().forEach { f ->
                Row(Modifier.fillMaxWidth().padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.AttachFile, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                    Text("${f.name} (${formatSize(f.bytes.size.toLong())})", Modifier.weight(1f).padding(start = 8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    IconButton({ c.files.remove(f) }) { Icon(Icons.Default.Close, "Remove ${f.name}") }
                }
            }
            Plain("Write your email", c.body, { c.body = it }, Modifier.fillMaxWidth().heightIn(min = 240.dp))
            if (c.hasQuote) Row(Modifier.fillMaxWidth().clickable { c.quoted = !c.quoted }.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(c.quoted, { c.quoted = it })
                Text("Include the original email")
            }
            Spacer(Modifier.height(96.dp))
        }
    }
    if (asking) Confirm("Discard this email?", "The draft is deleted too.", "Discard", { asking = false }) { c.discard(vm) }
}

@Composable
private fun clear() = TextFieldDefaults.colors(
    focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
)

@Composable
private fun Plain(hint: String, value: String, set: (String) -> Unit, modifier: Modifier, single: Boolean = false) = TextField(
    value, set, modifier, placeholder = { Text(hint) }, singleLine = single, colors = clear(),
    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
)

@Composable
private fun People(name: String, value: String, set: (String) -> Unit, c: ComposeViewModel, trailing: @Composable () -> Unit = {}) {
    // Keeps the cursor at the end after a suggestion is filled in.
    var field by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    if (field.text != value) field = TextFieldValue(value, TextRange(value.length))
    TextField(
        field, { field = it; set(it.text) }, Modifier.fillMaxWidth(),
        prefix = { Text("$name  ", color = MaterialTheme.colorScheme.onSurfaceVariant) }, colors = clear(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), trailingIcon = trailing,
    )
    val found = remember(value) { c.suggestions(value) }
    found.forEach { a ->
        Row(Modifier.fillMaxWidth().clickable { set(ComposeViewModel.complete(value, a)) }.padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Avatar(a, Modifier.size(32.dp))
            Column(Modifier.padding(start = 12.dp)) {
                Text(a.display, maxLines = 1)
                if (a.name.isNotBlank()) Text(a.email, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }
    }
    HorizontalDivider()
}
