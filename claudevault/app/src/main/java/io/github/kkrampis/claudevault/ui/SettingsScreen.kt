package io.github.kkrampis.claudevault.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import io.github.kkrampis.claudevault.model.Backend

@Composable
fun SettingsScreen(
    state: SettingsState,
    onSaveApi: (apiKey: String, model: String) -> Unit,
    onBackendChange: (Backend) -> Unit,
    modifier: Modifier = Modifier,
) {
    var apiKey by rememberSaveable { mutableStateOf(state.apiKey) }
    var model by rememberSaveable { mutableStateOf(state.model) }
    var showKey by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Backend", style = MaterialTheme.typography.titleMedium)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            Backend.entries.forEachIndexed { i, b ->
                SegmentedButton(
                    selected = state.backend == b,
                    onClick = { onBackendChange(b) },
                    shape = SegmentedButtonDefaults.itemShape(i, Backend.entries.size),
                    icon = {},
                ) { Text(b.label) }
            }
        }

        HorizontalDivider()

        Text("API Mode", style = MaterialTheme.typography.titleMedium)
        Text(
            "Calls the Anthropic REST API directly. Requires an API key from console.anthropic.com.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        OutlinedTextField(
            value = apiKey,
            onValueChange = { apiKey = it },
            label = { Text("Anthropic API key") },
            placeholder = { Text("sk-ant-api03-…") },
            singleLine = true,
            visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                IconButton(onClick = { showKey = !showKey }) {
                    Icon(if (showKey) Icons.Default.VisibilityOff else Icons.Default.Visibility, null)
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )

        OutlinedTextField(
            value = model,
            onValueChange = { model = it },
            label = { Text("Model") },
            placeholder = { Text("claude-haiku-5-5") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        Text(
            "Available models: claude-haiku-5-5, claude-sonnet-5-5, claude-opus-5-5",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Button(onClick = { onSaveApi(apiKey, model) }) { Text("Save") }
        }

        HorizontalDivider()

        Text("Termux Mode", style = MaterialTheme.typography.titleMedium)
        Text(
            "Runs ask_claude.sh inside Termux. No API key needed in this app — the script reads " +
                "the key from ~/.config/anthropic.key on the phone.\n\n" +
                "Requirements:\n" +
                "• Termux installed (F-Droid build)\n" +
                "• ~/.termux/termux.properties: allow-external-apps=true\n" +
                "• ~/.termux/tasker/ask_claude.sh present\n" +
                "• ~/.config/anthropic.key set on the phone\n" +
                "• Storage permission granted to this app (for reading the response file)",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
