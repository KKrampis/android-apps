package io.github.kkrampis.claudevault

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.kkrampis.claudevault.ui.ChatScreen
import io.github.kkrampis.claudevault.ui.ChatViewModel
import io.github.kkrampis.claudevault.ui.ClaudeVaultTheme
import io.github.kkrampis.claudevault.ui.HistoryScreen
import io.github.kkrampis.claudevault.ui.SettingsScreen
import io.github.kkrampis.claudevault.ui.StatusKind

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Handle incoming text from share sheet or text selection menu.
        val sharedText = when (intent?.action) {
            "android.intent.action.SEND" -> intent.getStringExtra("android.intent.extra.TEXT")
            "android.intent.action.PROCESS_TEXT" -> intent.getCharSequenceExtra("android.intent.extra.PROCESS_TEXT")?.toString()
            else -> null
        }

        setContent {
            ClaudeVaultTheme {
                val vm: ChatViewModel = viewModel()
                val archive by vm.archive.collectAsState()
                val currentId by vm.currentId.collectAsState()
                val asking by vm.asking.collectAsState()
                val settingsState by vm.settingsState.collectAsState()
                val status by vm.status.collectAsState()

                var tab by rememberSaveable { mutableIntStateOf(0) }
                val snackbar = remember { SnackbarHostState() }

                // Auto-ask incoming text.
                LaunchedEffect(sharedText) {
                    if (!sharedText.isNullOrBlank()) {
                        vm.newChat()
                        vm.ask(sharedText)
                        tab = 0
                    }
                }

                // Show status as snackbar.
                LaunchedEffect(status) {
                    val s = status ?: return@LaunchedEffect
                    snackbar.showSnackbar(s.text)
                    vm.clearStatus()
                }

                Scaffold(
                    snackbarHost = {
                        SnackbarHost(snackbar) { data ->
                            Snackbar(
                                snackbarData = data,
                                containerColor = when (status?.kind) {
                                    StatusKind.Error -> androidx.compose.material3.MaterialTheme.colorScheme.errorContainer
                                    StatusKind.Ok -> androidx.compose.material3.MaterialTheme.colorScheme.primaryContainer
                                    else -> androidx.compose.material3.MaterialTheme.colorScheme.surfaceVariant
                                },
                            )
                        }
                    },
                    bottomBar = {
                        NavigationBar {
                            NavigationBarItem(
                                selected = tab == 0,
                                onClick = { tab = 0 },
                                icon = { Icon(Icons.AutoMirrored.Filled.Chat, null) },
                                label = { Text("Chat") },
                            )
                            NavigationBarItem(
                                selected = tab == 1,
                                onClick = { tab = 1 },
                                icon = { Icon(Icons.Default.History, null) },
                                label = { Text("History") },
                            )
                            NavigationBarItem(
                                selected = tab == 2,
                                onClick = { tab = 2 },
                                icon = { Icon(Icons.Default.Settings, null) },
                                label = { Text("Settings") },
                            )
                        }
                    },
                ) { paddingValues ->
                    when (tab) {
                        0 -> ChatScreen(
                            vm = vm,
                            archive = archive,
                            currentId = currentId,
                            asking = asking,
                            openSettings = { tab = 2 },
                            modifier = Modifier.fillMaxSize().padding(paddingValues),
                        )
                        1 -> HistoryScreen(
                            archive = archive,
                            onOpen = { id -> vm.open(id); tab = 0 },
                            onDelete = { id -> vm.delete(id) },
                            modifier = Modifier.fillMaxSize().padding(paddingValues),
                        )
                        2 -> SettingsScreen(
                            state = settingsState,
                            onSaveApi = { key, model -> vm.saveApiSettings(key, model) },
                            onBackendChange = { vm.setBackend(it) },
                            modifier = Modifier.fillMaxSize().padding(paddingValues),
                        )
                    }
                }
            }
        }
    }
}
