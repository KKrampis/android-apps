package io.github.kkrampis.mailvault.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import io.github.kkrampis.mailvault.data.ImportState
import java.text.DateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Date

/** "14:05" for today, "Mar 3" for this year, "3/3/19" before that. */
fun formatListDate(millis: Long): String {
    if (millis <= 0) return ""
    val zone = ZoneId.systemDefault()
    val date = Instant.ofEpochMilli(millis).atZone(zone)
    val today = LocalDate.now(zone)
    return when {
        date.toLocalDate() == today -> DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(millis))
        date.year == today.year -> date.format(DateTimeFormatter.ofPattern("MMM d"))
        else -> date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT))
    }
}

fun formatFullDate(millis: Long): String {
    if (millis <= 0) return "Unknown date"
    return Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT))
}

fun formatSize(bytes: Long): String = when {
    bytes < 0 -> "size unknown"
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "%.0f KB".format(bytes / 1024.0)
    bytes < 1024L * 1024 * 1024 -> "%.1f MB".format(bytes / (1024.0 * 1024))
    else -> "%.2f GB".format(bytes / (1024.0 * 1024 * 1024))
}

@Composable
fun ImportBanner(state: ImportState, onClick: () -> Unit) {
    val error = state.error != null
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).clickable(onClick = onClick),
        colors = CardDefaults.cardColors(
            containerColor = if (error) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(state.fileName, style = MaterialTheme.typography.labelLarge)
            Text(
                state.error ?: "${state.step} · %,d emails".format(state.messages),
                style = MaterialTheme.typography.bodySmall,
            )
            if (state.running) {
                val f = state.fraction
                if (f != null) LinearProgressIndicator(progress = { f }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                else LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
            }
        }
    }
}

private val URL = Regex("""(https?://[^\s<>"')\]]+|www\.[^\s<>"')\]]+|[\w.+-]+@[\w-]+\.[\w.-]+)""")

/** Plain text with tappable web links and email addresses. */
fun linkify(text: String, linkColor: Color): AnnotatedString = buildAnnotatedString {
    var last = 0
    for (m in URL.findAll(text)) {
        append(text.substring(last, m.range.first))
        val raw = m.value.trimEnd('.', ',', ';', ':')
        val url = when {
            raw.contains('@') && !raw.contains("://") -> "mailto:$raw"
            raw.startsWith("www.") -> "https://$raw"
            else -> raw
        }
        pushLink(LinkAnnotation.Url(url, TextLinkStyles(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline))))
        append(raw)
        pop()
        append(m.value.substring(raw.length))
        last = m.range.last + 1
    }
    append(text.substring(last))
}
