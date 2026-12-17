package io.github.kkrampis.mailvault.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.kkrampis.mailvault.data.ImportProgress
import io.github.kkrampis.mailvault.data.ImportService
import io.github.kkrampis.mailvault.data.Source

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilesScreen(vm: MailViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val sources by vm.sources.collectAsStateWithLifecycle()
    val importing by ImportProgress.state.collectAsStateWithLifecycle()
    val running = importing?.running == true
    var confirmRemove by remember { mutableStateOf<Source?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) ImportService.import(context, uri)
    }
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        picker.launch(arrayOf("*/*"))
    }
    fun pick() {
        ImportProgress.clear()
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            // Asked once, so import progress can show in a notification. The import works either way.
            notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            picker.launch(arrayOf("*/*"))
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Mailbox files") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.padding(padding).fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Button(onClick = ::pick, enabled = !running, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.FolderOpen, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Open .mbox, .zip or .tgz")
                }
            }
            importing?.let { state ->
                item {
                    Column {
                        ImportBanner(state, onClick = {})
                        if (state.running) {
                            TextButton(onClick = { ImportService.cancel(context) }) { Text("Stop import") }
                        }
                    }
                }
            }
            if (sources.isNotEmpty()) {
                item { Text("Imported", style = MaterialTheme.typography.titleMedium) }
            }
            items(sources, key = { it.id }) { s ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(s.name, style = MaterialTheme.typography.titleSmall)
                        Text(
                            "%,d emails · %s · %s".format(
                                s.messages, formatSize(s.size),
                                if (s.uri.startsWith("file://")) "copied into the app" else "read from where it is",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (!s.complete && !running) {
                            Text(
                                "The import stopped before the end of the file.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                            if (!s.complete && !running) {
                                OutlinedButton(onClick = { ImportService.reindex(context, s.id) }) {
                                    Icon(Icons.Default.Refresh, null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Import again")
                                }
                            }
                            IconButton(onClick = { confirmRemove = s }, enabled = !running) { Icon(Icons.Default.Delete, "Remove") }
                        }
                    }
                }
            }
            item { HowTo() }
        }
    }

    confirmRemove?.let { s ->
        AlertDialog(
            onDismissRequest = { confirmRemove = null },
            title = { Text("Remove ${s.name}?") },
            text = {
                Text(
                    if (s.uri.startsWith("file://")) "Its emails leave MailVault, and the copy MailVault made from the archive is deleted. Your original Takeout archive is not touched."
                    else "Its emails leave MailVault. The .mbox file itself stays where it is.",
                )
            },
            confirmButton = { TextButton(onClick = { vm.removeSource(s); confirmRemove = null }) { Text("Remove") } },
            dismissButton = { TextButton(onClick = { confirmRemove = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun HowTo() {
    Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Getting your Gmail export", style = MaterialTheme.typography.titleMedium)
        val steps = listOf(
            "Go to takeout.google.com, choose Deselect all, then tick Mail. You can limit it to some labels with All Mail data included.",
            "Pick .zip or .tgz, create the export, and download it to the phone when Google emails you the link.",
            "Open the archive here. MailVault finds the .mbox files inside (Takeout/Mail/All mail Including Spam and Trash.mbox) and copies them into its own storage while indexing.",
            "Or unzip it first and open the .mbox file itself: MailVault then reads it where it is and needs no extra space. Keep the file there afterwards.",
        )
        steps.forEachIndexed { i, s ->
            Text("${i + 1}. $s", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(
            "The export is an mbox file, a plain-text mailbox that holds every email one after another, with Gmail's labels " +
                "in an X-Gmail-Labels header. MailVault has no internet permission: nothing you open here leaves the phone.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}
