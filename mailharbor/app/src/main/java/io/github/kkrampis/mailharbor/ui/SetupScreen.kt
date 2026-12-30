package io.github.kkrampis.mailharbor.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import io.github.kkrampis.mailharbor.auth.Google

/** First run: sign in, set up the Google side once, or look around with sample mail. */
@Composable
fun SetupScreen(vm: MailViewModel) {
    val context = LocalContext.current
    var steps by rememberSaveable { mutableStateOf(false) }
    var browser by rememberSaveable { mutableStateOf(false) }
    val sha1 = remember { Google.signingSha1(context) }

    Column(
        Modifier.fillMaxSize().systemBarsPadding().imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Spacer(Modifier.height(24.dp))
        Text("MailHarbor", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
        Text(
            "Gmail and Google Calendar in one app, with the same tabs as Gmail. The app talks only to Google, from this phone.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        Button(onClick = { vm.signInWithPlay() }, enabled = !vm.signingIn, modifier = Modifier.fillMaxWidth()) { Text("Sign in with Google") }
        OutlinedButton(onClick = { vm.startDemo() }, enabled = !vm.signingIn, modifier = Modifier.fillMaxWidth()) { Text("Try it with sample mail") }
        if (vm.signingIn) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            Text("Waiting for Google…")
        }
        vm.signInError?.let {
            Card(Modifier.fillMaxWidth()) { Text(it, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error) }
        }

        TextButton(onClick = { steps = !steps }) { Text(if (steps) "Hide the first-time setup" else "First time? Set up Google access (about 5 minutes)") }
        if (steps) {
            Text(
                "Google lets an app read Gmail only through a project it knows. You make one of your own, free, that works for your account alone. Do this once, on this phone or a computer.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Step(1, "Create a personal project", "Sign in there with the Gmail account you want to use, choose Android as the application type, and paste these two values:") {
                Copyable("Package name", context.packageName)
                Copyable("SHA-1 fingerprint", sha1)
                OutlinedButton(onClick = { context.browse(Google.CONSOLE_PERSONAL) }) { Text("Open Google Cloud") }
            }
            Step(2, "Turn on the two services", "In the same project, press Enable on each page.") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { context.browse(Google.CONSOLE_GMAIL_API) }) { Text("Gmail API") }
                    OutlinedButton(onClick = { context.browse(Google.CONSOLE_CALENDAR_API) }) { Text("Calendar API") }
                }
            }
            Step(3, "Sign in", "Come back here, press Sign in with Google, pick the same account and tick every box. A new project can take a few minutes to work.") {}
        }

        TextButton(onClick = { browser = !browser }) { Text(if (browser) "Hide browser sign-in" else "No Google Play services? Sign in with a browser") }
        if (browser) BrowserSignIn(vm)
    }
}

@Composable
private fun BrowserSignIn(vm: MailViewModel) {
    val context = LocalContext.current
    var id by rememberSaveable { mutableStateOf(vm.graph.browserAuth.clientId) }
    var secret by remember { mutableStateOf(vm.graph.browserAuth.clientSecret) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Follow the same steps, but choose Desktop app as the application type. Google then shows a client ID and a client secret. Paste them here. They are kept encrypted on this phone.", style = MaterialTheme.typography.bodyMedium)
            OutlinedButton(onClick = { context.browse(Google.CONSOLE_PERSONAL) }) { Text("Open Google Cloud") }
            OutlinedTextField(id, { id = it }, label = { Text("Client ID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(secret, { secret = it }, label = { Text("Client secret") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
            Button(
                onClick = { vm.signInWithBrowser(id, secret) { context.browse(it) } },
                enabled = id.isNotBlank() && secret.isNotBlank() && !vm.signingIn, modifier = Modifier.fillMaxWidth(),
            ) { Text("Sign in with the browser") }
        }
    }
}

@Composable
private fun Step(n: Int, title: String, text: String, content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("$n. $title", fontWeight = FontWeight.SemiBold)
            Text(text, style = MaterialTheme.typography.bodyMedium)
            content()
        }
    }
}

@Composable
private fun Copyable(label: String, value: String) {
    val context = LocalContext.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
        }
        IconButton(onClick = { context.copy(label, value) }) { Icon(Icons.Default.ContentCopy, "Copy $label") }
    }
}
