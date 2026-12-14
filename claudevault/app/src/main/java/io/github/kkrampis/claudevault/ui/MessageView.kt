package io.github.kkrampis.claudevault.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.kkrampis.claudevault.model.Turn
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** The user's question bubble, right-aligned. */
@Composable
fun QuestionBubble(text: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            shape = RoundedCornerShape(18.dp, 18.dp, 4.dp, 18.dp),
            modifier = Modifier.padding(start = 48.dp),
        ) {
            Text(
                text,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            )
        }
    }
}

/** One full turn: question bubble + Claude's answer with Markdown, timestamp and model info. */
@Composable
fun TurnView(turn: Turn) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        QuestionBubble(turn.question)
        if (turn.answer.isNotBlank()) {
            SelectionContainer { MarkdownText(turn.answer) }
        }
        Text(
            buildString {
                append(formatTime(turn.at))
                if (turn.model.isNotBlank()) append(" · ").append(turn.model)
                append(" · ").append(turn.backend.label)
            },
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Normal,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private val fmt = DateTimeFormatter.ofPattern("MMM d, h:mm a").withZone(ZoneId.systemDefault())

fun formatTime(iso: String) = try { fmt.format(Instant.parse(iso)) } catch (e: Exception) { iso }
