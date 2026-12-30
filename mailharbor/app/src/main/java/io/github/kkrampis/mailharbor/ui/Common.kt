package io.github.kkrampis.mailharbor.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import io.github.kkrampis.mailharbor.calendar.EventTime
import io.github.kkrampis.mailharbor.mail.Address
import java.text.DateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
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

fun formatFullDate(millis: Long): String =
    if (millis <= 0) "Unknown date" else Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT))

fun formatTime(t: LocalTime): String = t.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))
fun formatDay(d: LocalDate): String = d.format(DateTimeFormatter.ofPattern(if (d.year == LocalDate.now().year) "EEE, MMM d" else "EEE, MMM d, yyyy"))

/** "Fri, Jan 8, 6:00 PM to 8:00 PM", or just days for all-day events. */
fun formatRange(start: EventTime, end: EventTime): String = when {
    start is EventTime.At && end is EventTime.At ->
        if (start.date == end.date) "${formatDay(start.date)}, ${formatTime(start.time.toLocalTime())} to ${formatTime(end.time.toLocalTime())}"
        else "${formatDay(start.date)}, ${formatTime(start.time.toLocalTime())} to ${formatDay(end.date)}, ${formatTime(end.time.toLocalTime())}"
    else -> {
        val last = end.date.minusDays(1)
        if (last <= start.date) "${formatDay(start.date)}, all day" else "${formatDay(start.date)} to ${formatDay(last)}"
    }
}

fun formatSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "%.0f KB".format(bytes / 1024.0)
    else -> "%.1f MB".format(bytes / (1024.0 * 1024))
}

private val AVATAR_COLORS = listOf(0xFF1A73E8, 0xFFD93025, 0xFF188038, 0xFF9334E6, 0xFFE8710A, 0xFF12858D, 0xFFC5221F, 0xFF3F51B5).map { Color(it) }

@Composable
fun Avatar(a: Address, modifier: Modifier = Modifier) {
    val letter = a.display.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "?"
    Box(
        modifier.size(40.dp).background(AVATAR_COLORS[Math.floorMod(a.email.lowercase().hashCode(), AVATAR_COLORS.size)], CircleShape),
        contentAlignment = Alignment.Center,
    ) { Text(letter, color = Color.White, style = MaterialTheme.typography.titleMedium) }
}

fun parseColor(hex: String?, fallback: Color): Color =
    hex?.let { runCatching { Color(android.graphics.Color.parseColor(it)) }.getOrNull() } ?: fallback

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackBar(title: String, onBack: () -> Unit, actions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {}) {
    TopAppBar(
        title = { Text(title, maxLines = 1) },
        navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
        actions = actions,
    )
}

@Composable
fun Confirm(title: String, text: String, yes: String, onDismiss: () -> Unit, onYes: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(title) },
    text = { Text(text) },
    confirmButton = { TextButton(onClick = { onDismiss(); onYes() }) { Text(yes) } },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
)

@Composable
fun Empty(title: String, text: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        Text(text, Modifier.padding(top = 6.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

fun Context.browse(url: String) {
    val uri = Uri.parse(url)
    if (uri.scheme?.lowercase() !in setOf("http", "https", "mailto", "tel", "geo")) return
    try {
        startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: ActivityNotFoundException) {
        // No app handles this link.
    }
}

fun Context.copy(label: String, text: String) {
    getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(label, text))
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
