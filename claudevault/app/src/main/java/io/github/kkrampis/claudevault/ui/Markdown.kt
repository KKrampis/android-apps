package io.github.kkrampis.claudevault.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp

private sealed interface Block {
    data class Heading(val level: Int, val text: String) : Block
    data class Paragraph(val text: String) : Block
    data class Item(val marker: String, val indent: Int, val text: String) : Block
    data class Code(val text: String) : Block
    data object Rule : Block
}

private val headingRe = Regex("^(#{1,6})\\s+(.*)$")
private val bulletRe = Regex("^(\\s*)([-*+]|\\d+[.)])\\s+(.*)$")

private fun parseBlocks(md: String): List<Block> {
    val out = mutableListOf<Block>()
    val para = StringBuilder()
    fun flush() { if (para.isNotBlank()) out += Block.Paragraph(para.toString().trim()); para.clear() }
    val lines = md.replace("\r\n", "\n").lines()
    var i = 0
    while (i < lines.size) {
        val line = lines[i]
        val trimmed = line.trim()
        when {
            trimmed.startsWith("```") -> {
                flush()
                val code = StringBuilder()
                i++
                while (i < lines.size && !lines[i].trim().startsWith("```")) { code.appendLine(lines[i]); i++ }
                out += Block.Code(code.toString().trimEnd())
            }
            trimmed.isEmpty() -> flush()
            trimmed == "---" || trimmed == "***" || trimmed == "___" -> { flush(); out += Block.Rule }
            headingRe.matches(trimmed) -> {
                flush()
                val m = headingRe.find(trimmed)!!
                out += Block.Heading(m.groupValues[1].length, m.groupValues[2].trim('#', ' '))
            }
            bulletRe.matches(line) -> {
                flush()
                val m = bulletRe.find(line)!!
                val marker = if (m.groupValues[2].first().isDigit()) m.groupValues[2].trimEnd(')') + "." else "•"
                out += Block.Item(marker, m.groupValues[1].length / 2, m.groupValues[3])
            }
            else -> {
                val last = out.lastOrNull()
                if (para.isEmpty() && last is Block.Item && line.startsWith("  ")) {
                    out[out.lastIndex] = last.copy(text = last.text + " " + trimmed)
                } else {
                    if (para.isNotEmpty()) para.append(' ')
                    para.append(trimmed)
                }
            }
        }
        i++
    }
    flush()
    return out
}

private val inlineRe = Regex(
    "\\*\\*(.+?)\\*\\*|__(.+?)__|`([^`]+)`|\\[([^\\]]+)]\\((https?://[^)\\s]+)\\)|(?<![*\\w])\\*(?!\\s)(.+?)(?<!\\s)\\*(?!\\*)",
)

private fun inline(text: String, linkColor: Color, codeBg: Color): AnnotatedString = buildAnnotatedString {
    val links = TextLinkStyles(SpanStyle(color = linkColor))
    var pos = 0
    for (m in inlineRe.findAll(text)) {
        append(text.substring(pos, m.range.first))
        val g = m.groupValues
        when {
            g[1].isNotEmpty() || g[2].isNotEmpty() ->
                withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(inline(g[1].ifEmpty { g[2] }, linkColor, codeBg)) }
            g[3].isNotEmpty() ->
                withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = codeBg)) { append(g[3]) }
            g[4].isNotEmpty() ->
                withLink(LinkAnnotation.Url(g[5], links)) { append(g[4]) }
            g[6].isNotEmpty() ->
                withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(g[6]) }
            else -> append(m.value)
        }
        pos = m.range.last + 1
    }
    append(text.substring(pos))
}

/** Renders Markdown in a Compose column: headings, lists, code blocks, bold, italic, links. */
@Composable
fun MarkdownText(markdown: String, modifier: Modifier = Modifier) {
    val blocks = remember(markdown) { parseBlocks(markdown) }
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val body = type.bodyLarge
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (b in blocks) {
            when (b) {
                is Block.Heading -> Text(
                    inline(b.text, colors.primary, colors.surfaceVariant),
                    style = when (b.level) { 1 -> type.titleLarge; 2 -> type.titleMedium; else -> type.titleSmall },
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 4.dp),
                )
                is Block.Paragraph -> Text(inline(b.text, colors.primary, colors.surfaceVariant), style = body)
                is Block.Item -> Row(Modifier.padding(start = (b.indent * 16).dp)) {
                    Text(b.marker, style = body, modifier = Modifier.width(if (b.marker == "•") 16.dp else 24.dp))
                    Text(inline(b.text, colors.primary, colors.surfaceVariant), style = body)
                }
                is Block.Code -> Text(
                    b.text,
                    style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = type.bodySmall.fontSize),
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.surfaceVariant, RoundedCornerShape(8.dp))
                        .horizontalScroll(rememberScrollState())
                        .padding(10.dp),
                )
                Block.Rule -> HorizontalDivider(color = colors.outlineVariant)
            }
        }
    }
}
