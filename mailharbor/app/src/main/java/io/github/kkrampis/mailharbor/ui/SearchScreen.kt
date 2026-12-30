package io.github.kkrampis.mailharbor.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp

private val HELP = listOf(
    "from:", "to:", "subject:", "has:attachment", "filename:pdf",
    "is:unread", "older_than:1y", "larger:5M", "category:promotions", "\"exact words\"",
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(vm: MailViewModel) {
    val start = if (vm.box.title == "Search") vm.box.query else ""
    var q by remember { mutableStateOf(TextFieldValue(start, TextRange(start.length))) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    fun run(text: String) { if (text.isNotBlank()) { vm.back(); vm.search(text) } }
    Scaffold(topBar = { BackBar("Search", { vm.back() }) }) { padding ->
        LazyColumn(Modifier.padding(padding).imePadding(), contentPadding = PaddingValues(16.dp)) {
            item {
                OutlinedTextField(
                    q, { q = it }, Modifier.fillMaxWidth().focusRequester(focus), placeholder = { Text("Words, people or a Gmail search") }, singleLine = true,
                    trailingIcon = { IconButton({ run(q.text) }) { Icon(Icons.Default.Search, "Search") } },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { run(q.text) }),
                )
            }
            item {
                FlowRow(Modifier.padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HELP.forEach { term ->
                        SuggestionChip({ (q.text.trim() + " " + term).trim().let { q = TextFieldValue(it, TextRange(it.length)) } }, { Text(term) })
                    }
                }
            }
            items(vm.settings.recentSearches) { r ->
                Row(Modifier.fillMaxWidth().clickable { run(r) }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.History, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(r, Modifier.padding(start = 16.dp), maxLines = 1)
                }
            }
        }
    }
}
