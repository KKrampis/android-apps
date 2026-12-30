package io.github.kkrampis.mailharbor

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.kkrampis.mailharbor.mail.Address
import io.github.kkrampis.mailharbor.mail.Addresses
import io.github.kkrampis.mailharbor.mail.Outgoing
import io.github.kkrampis.mailharbor.ui.CalendarViewModel
import io.github.kkrampis.mailharbor.ui.CleanUpScreen
import io.github.kkrampis.mailharbor.ui.ComposeScreen
import io.github.kkrampis.mailharbor.ui.ComposeViewModel
import io.github.kkrampis.mailharbor.ui.EventDetailScreen
import io.github.kkrampis.mailharbor.ui.EventEditScreen
import io.github.kkrampis.mailharbor.ui.HomeScreen
import io.github.kkrampis.mailharbor.ui.MailHarborTheme
import io.github.kkrampis.mailharbor.ui.MailViewModel
import io.github.kkrampis.mailharbor.ui.RuleEditScreen
import io.github.kkrampis.mailharbor.ui.RulesScreen
import io.github.kkrampis.mailharbor.ui.Screen
import io.github.kkrampis.mailharbor.ui.SearchScreen
import io.github.kkrampis.mailharbor.ui.SettingsScreen
import io.github.kkrampis.mailharbor.ui.SetupScreen
import io.github.kkrampis.mailharbor.ui.ThreadScreen
import io.github.kkrampis.mailharbor.work.Notifications
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.withTimeoutOrNull

class MainActivity : ComponentActivity() {
    private val vm: MailViewModel by viewModels()
    private val compose: ComposeViewModel by viewModels()
    private val calendar: CalendarViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handle(intent)
        setContent {
            MailHarborTheme {
                val snackbar = remember { SnackbarHostState() }
                LaunchedEffect(Unit) {
                    // A newer message replaces the one on screen instead of waiting behind it.
                    vm.notes.receiveAsFlow().collectLatest { note ->
                        val r = if (note.action == null) snackbar.showSnackbar(note.text) else withTimeoutOrNull(note.seconds * 1000L) {
                            snackbar.showSnackbar(note.text, note.action, duration = SnackbarDuration.Indefinite)
                        }
                        if (r == SnackbarResult.ActionPerformed) note.run()
                    }
                }
                val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { vm.consentResult(it.data) }
                LaunchedEffect(vm.consent) {
                    vm.consent?.let { consent.launch(IntentSenderRequest.Builder(it.intentSender).build()); vm.consent = null }
                }
                val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
                LaunchedEffect(vm.email) {
                    if (vm.email.isEmpty()) calendar.clear() else {
                        calendar.load(vm)
                        if (Build.VERSION.SDK_INT >= 33 && !vm.demo && !vm.settings.askedNotifications && !Notifications.allowed(this@MainActivity)) {
                            vm.settings.askedNotifications = true
                            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }
                }

                // Keeps the tab and the place in the list while another screen is on top.
                val homeState = rememberSaveableStateHolder()
                Surface(Modifier.fillMaxSize()) {
                    Box {
                        val screen = vm.screens.last()
                        BackHandler(enabled = vm.screens.size > 1) {
                            if (screen == Screen.Compose) compose.saveDraft(vm)
                            vm.back()
                        }
                        if (vm.email.isEmpty()) SetupScreen(vm) else when (screen) {
                            Screen.Home -> homeState.SaveableStateProvider("home") { HomeScreen(vm, compose, calendar) }
                            is Screen.Thread -> ThreadScreen(vm, compose, calendar, screen.id)
                            Screen.Compose -> ComposeScreen(vm, compose)
                            Screen.Search -> SearchScreen(vm)
                            Screen.Settings -> SettingsScreen(vm, compose)
                            Screen.Rules -> RulesScreen(vm)
                            is Screen.RuleEdit -> RuleEditScreen(vm, screen.rule)
                            Screen.CleanUp -> CleanUpScreen(vm)
                            is Screen.EventDetail -> EventDetailScreen(vm, compose, calendar, screen.event)
                            is Screen.EventEdit -> EventEditScreen(vm, calendar, screen.draft)
                        }
                        if (!vm.drawerOpen || screen != Screen.Home) SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().imePadding().padding(bottom = if (screen == Screen.Home) 156.dp else 68.dp))
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handle(intent)
    }

    override fun onStop() {
        super.onStop()
        // Leaving the app in the middle of an email keeps it as a draft.
        if (vm.screens.last() == Screen.Compose && !isChangingConfigurations) compose.saveDraft(vm, quiet = true)
    }

    private fun handle(intent: Intent?) {
        if (intent == null || !vm.settings.signedIn) return
        intent.getStringExtra(Notifications.EXTRA_THREAD)?.let { vm.openThread(it); return }
        val outgoing = when (intent.action) {
            Intent.ACTION_SENDTO, Intent.ACTION_VIEW -> intent.data?.takeIf { it.scheme == "mailto" }?.let(::mailto)
            Intent.ACTION_SEND -> Outgoing(
                to = intent.getStringArrayExtra(Intent.EXTRA_EMAIL).orEmpty().map { Address("", it) },
                subject = intent.getStringExtra(Intent.EXTRA_SUBJECT).orEmpty(),
                body = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString().orEmpty(),
            )
            else -> null
        } ?: return
        // An email already being written is kept as a draft first.
        if (vm.screens.last() == Screen.Compose) { compose.saveDraft(vm, quiet = true); vm.back() }
        compose.start(outgoing)
        vm.go(Screen.Compose)
        @Suppress("DEPRECATION")
        (intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri)?.let { compose.attach(vm, listOf(it)) }
    }

    private fun mailto(uri: Uri): Outgoing {
        val rest = uri.toString().substring("mailto:".length)
        val params = rest.substringAfter('?', "").split('&').filter { '=' in it }
            .groupBy({ it.substringBefore('=').lowercase() }, { Uri.decode(it.substringAfter('=')) })
        fun list(name: String) = params[name].orEmpty().flatMap { Addresses.parse(it) }
        return Outgoing(
            to = Addresses.parse(Uri.decode(rest.substringBefore('?'))) + list("to"),
            cc = list("cc"), bcc = list("bcc"),
            subject = params["subject"]?.first().orEmpty(),
            body = params["body"]?.joinToString("\n").orEmpty().replace("\r\n", "\n"),
        )
    }
}
