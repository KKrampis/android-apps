package io.github.kkrampis.mailvault

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.kkrampis.mailvault.ui.FilesScreen
import io.github.kkrampis.mailvault.ui.MailViewModel
import io.github.kkrampis.mailvault.ui.MailVaultTheme
import io.github.kkrampis.mailvault.ui.MailboxScreen
import io.github.kkrampis.mailvault.ui.MessageScreen
import io.github.kkrampis.mailvault.ui.ThreadScreen

/** Screens, kept as a back stack of short strings so it survives rotation. */
private sealed interface Screen {
    data object Mailbox : Screen
    data object Files : Screen
    data class Message(val id: Long) : Screen
    data class Thread(val id: String, val subject: String) : Screen

    fun encode(): String = when (this) {
        Mailbox -> "m"
        Files -> "f"
        is Message -> "e:$id"
        is Thread -> "t:$id:$subject"
    }

    companion object {
        fun decode(s: String): Screen = when {
            s == "f" -> Files
            s.startsWith("e:") -> Message(s.substring(2).toLong())
            s.startsWith("t:") -> s.substring(2).split(':', limit = 2).let { Thread(it[0], it.getOrElse(1) { "" }) }
            else -> Mailbox
        }
    }
}

class MainActivity : ComponentActivity() {
    private val vm: MailViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MailVaultTheme {
                val stack = rememberSaveable(
                    saver = listSaver(save = { list -> list.map { it.encode() } }, restore = { saved -> mutableStateListOf(*saved.map(Screen::decode).toTypedArray()) }),
                ) { mutableStateListOf<Screen>(Screen.Mailbox) }
                val status by vm.status.collectAsStateWithLifecycle()
                val snackbar = remember { SnackbarHostState() }
                LaunchedEffect(status) {
                    val s = status ?: return@LaunchedEffect
                    snackbar.showSnackbar(s)
                    vm.clearStatus()
                }
                BackHandler(enabled = stack.size > 1) { stack.removeAt(stack.lastIndex) }
                val back = { if (stack.size > 1) stack.removeAt(stack.lastIndex) }

                Scaffold(snackbarHost = { SnackbarHost(snackbar) }) { padding ->
                    Box(Modifier.padding(padding).consumeWindowInsets(padding)) {
                        when (val screen = stack.last()) {
                            Screen.Mailbox -> MailboxScreen(
                                vm,
                                openMessage = { stack.add(Screen.Message(it.id)) },
                                openFiles = { stack.add(Screen.Files) },
                            )
                            Screen.Files -> FilesScreen(vm, onBack = { back() })
                            is Screen.Message -> MessageScreen(
                                vm, screen.id,
                                onBack = { back() },
                                openThread = { id, subject -> stack.add(Screen.Thread(id, subject)) },
                            )
                            is Screen.Thread -> ThreadScreen(
                                vm, screen.id, screen.subject,
                                onBack = { back() },
                                openMessage = { stack.add(Screen.Message(it.id)) },
                            )
                        }
                    }
                }
            }
        }
    }
}
