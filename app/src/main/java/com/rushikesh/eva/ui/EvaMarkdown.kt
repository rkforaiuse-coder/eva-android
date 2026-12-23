package com.rushikesh.eva.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

private val speakerPrefixRegex = Regex("""^(?i)\*{0,2}(eva|guru)\s*:\s*\*{0,2}\s*""")
private val headingRegex = Regex("""^(#{1,4})\s+(.*)$""")
private val bulletRegex = Regex("""^[\*\-•]\s+(.*)$""")
private val numberedRegex = Regex("""^(\d+\.)\s+(.*)$""")
private val dividerRegex = Regex("""^(\-{3,}|\*{3,}|_{3,})$""")
private val tableSepRegex = Regex("""^\|?(\s*:?-+:?\s*\|)+\s*:?-+:?\s*\|?$""")
private val inlineTokenRegex = Regex(
    """\[([^\]]+)\]\((https?://[^)\s]+)\)|\*\*(.+?)\*\*|`([^`]+)`|(?<!\*)\*([^*\n]+)\*(?!\*)|~~(.+?)~~|(https?://[^\s<>"')\]]+)"""
)

fun cleanEvaText(raw: String): String =
    raw.trim().replace(speakerPrefixRegex, "")

fun parseEvaMarkdown(raw: String, accent: Color): AnnotatedString {
    val clean = cleanEvaText(raw)
    return buildAnnotatedString {
        var cursor = 0
        for (m in inlineTokenRegex.findAll(clean)) {
            if (m.range.first > cursor) append(clean.substring(cursor, m.range.first))
            when {
                m.groups[1] != null && m.groups[2] != null -> {
                    val idx = pushLink(LinkAnnotation.Url(m.groups[2]!!.value))
                    withStyle(SpanStyle(color = accent, textDecoration = TextDecoration.Underline)) {
                        append(m.groups[1]!!.value)
                    }
                    pop(idx)
                }
                m.groups[3] != null -> withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = Color.White)) {
                    append(m.groups[3]!!.value)
                }
                m.groups[4] != null -> withStyle(
                    SpanStyle(fontFamily = FontFamily.Monospace, background = EvaColors.CodeBg, color = accent, fontSize = 13.5.sp)
                ) { append(" ${m.groups[4]!!.value} ") }
                m.groups[5] != null -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                    append(m.groups[5]!!.value)
                }
                m.groups[6] != null -> withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough, color = EvaColors.TextMuted)) {
                    append(m.groups[6]!!.value)
                }
                m.groups[7] != null -> {
                    val url = m.groups[7]!!.value
                    val idx = pushLink(LinkAnnotation.Url(url))
                    withStyle(SpanStyle(color = accent, textDecoration = TextDecoration.Underline)) { append(url) }
                    pop(idx)
                }
            }
            cursor = m.range.last + 1
        }
        if (cursor < clean.length) append(clean.substring(cursor))
    }
}

private sealed class MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock()
    data class Code(val lang: String, val body: String) : MdBlock()
    data class Quote(val text: String) : MdBlock()
    data class Bullet(val text: String) : MdBlock()
    data class Numbered(val index: String, val text: String) : MdBlock()
    data class Table(val header: List<String>, val rows: List<List<String>>) : MdBlock()
    data object Divider : MdBlock()
    data class Paragraph(val text: String) : MdBlock()
}

private fun splitTableRow(line: String): List<String> =
    line.trim().removePrefix("|").removeSuffix("|").split("|").map { it.trim() }

private fun parseBlocks(raw: String): List<MdBlock> {
    val lines = cleanEvaText(raw).replace("\r\n", "\n").split("\n")
    val out = mutableListOf<MdBlock>()
    var i = 0
    while (i < lines.size) {
        val line = lines[i]
        val trimmed = line.trim()
        if (trimmed.isEmpty()) { i++; continue }
        if (trimmed.startsWith("```")) {
            val lang = trimmed.removePrefix("```").trim()
            val buf = mutableListOf<String>()
            i++
            while (i < lines.size && !lines[i].trim().startsWith("```")) { buf.add(lines[i]); i++ }
            if (i < lines.size) i++
            out.add(MdBlock.Code(lang, buf.joinToString("\n")))
            continue
        }
        if (trimmed.contains("|") && i + 1 < lines.size && tableSepRegex.matches(lines[i + 1].trim())) {
            val header = splitTableRow(trimmed)
            i += 2
            val rows = mutableListOf<List<String>>()
            while (i < lines.size && lines[i].trim().contains("|") && lines[i].isNotBlank()) {
                rows.add(splitTableRow(lines[i])); i++
            }
            out.add(MdBlock.Table(header, rows))
            continue
        }
        if (dividerRegex.matches(trimmed)) {
            out.add(MdBlock.Divider); i++; continue
        }
        val hMatch = headingRegex.matchEntire(trimmed)
        if (hMatch != null) {
            out.add(MdBlock.Heading(hMatch.groupValues[1].length, hMatch.groupValues[2])); i++; continue
        }
        if (trimmed.startsWith(">")) {
            val qLines = mutableListOf<String>()
            while (i < lines.size && lines[i].trim().startsWith(">")) {
                qLines.add(lines[i].trim().removePrefix(">").trim()); i++
            }
            out.add(MdBlock.Quote(qLines.joinToString("\n"))); continue
        }
        val bMatch = bulletRegex.matchEntire(trimmed)
        if (bMatch != null) {
            out.add(MdBlock.Bullet(bMatch.groupValues[1])); i++; continue
        }
        val nMatch = numberedRegex.matchEntire(trimmed)
        if (nMatch != null) {
            out.add(MdBlock.Numbered(nMatch.groupValues[1], nMatch.groupValues[2])); i++; continue
        }
        val pLines = mutableListOf(line)
        i++
        while (i < lines.size) {
            val next = lines[i].trim()
            if (next.isEmpty() || next.startsWith("```") || next.startsWith(">") ||
                headingRegex.matches(next) || bulletRegex.matches(next) ||
                numberedRegex.matches(next) || dividerRegex.matches(next) ||
                (next.contains("|") && i + 1 < lines.size && tableSepRegex.matches(lines[i + 1].trim()))
            ) break
            pLines.add(lines[i]); i++
        }
        out.add(MdBlock.Paragraph(pLines.joinToString("\n")))
    }
    return out
}

@Composable
fun EvaMarkdownContent(raw: String, accent: Color, modifier: Modifier = Modifier) {
    val blocks = remember(raw) { parseBlocks(raw) }
    SelectionContainer(modifier = modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            blocks.forEach { block ->
                when (block) {
                    is MdBlock.Heading -> {
                        val size = when (block.level) { 1 -> 20.sp; 2 -> 18.sp; 3 -> 16.5.sp; else -> 15.5.sp }
                        Text(parseEvaMarkdown(block.text, accent), color = Color.White, fontSize = size, fontWeight = FontWeight.SemiBold, lineHeight = (size.value + 7).sp)
                    }
                    is MdBlock.Code -> CodeBlockCard(block.lang, block.body)
                    is MdBlock.Quote -> Box(
                        modifier = Modifier.fillMaxWidth().drawBehind {
                            drawLine(accent.copy(alpha = 0.7f), Offset(0f, 0f), Offset(0f, size.height), strokeWidth = 3.dp.toPx())
                        }.padding(start = 12.dp, top = 2.dp, bottom = 2.dp)
                    ) {
                        Text(parseEvaMarkdown(block.text, accent), color = EvaColors.TextSecondary, fontSize = 14.5.sp, lineHeight = 22.sp, fontStyle = FontStyle.Italic)
                    }
                    is MdBlock.Bullet -> Row(modifier = Modifier.fillMaxWidth().padding(start = 4.dp)) {
                        Text("•", color = accent, fontSize = 15.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(16.dp))
                        Text(parseEvaMarkdown(block.text, accent), color = EvaColors.TextPrimary, fontSize = 15.5.sp, lineHeight = 23.sp, modifier = Modifier.weight(1f))
                    }
                    is MdBlock.Numbered -> Row(modifier = Modifier.fillMaxWidth().padding(start = 4.dp)) {
                        Text(block.index, color = accent, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(24.dp))
                        Text(parseEvaMarkdown(block.text, accent), color = EvaColors.TextPrimary, fontSize = 15.5.sp, lineHeight = 23.sp, modifier = Modifier.weight(1f))
                    }
                    is MdBlock.Table -> MarkdownTable(block.header, block.rows, accent)
                    is MdBlock.Divider -> HorizontalDivider(color = EvaColors.BorderSubtle, modifier = Modifier.padding(vertical = 4.dp))
                    is MdBlock.Paragraph -> Text(parseEvaMarkdown(block.text, accent), color = EvaColors.TextPrimary, fontSize = 15.5.sp, lineHeight = 24.sp)
                }
            }
        }
    }
}

@Composable
private fun CodeBlockCard(lang: String, body: String) {
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) { if (copied) { delay(1800); copied = false } }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = EvaColors.CodeBg,
        modifier = Modifier.fillMaxWidth().border(1.dp, EvaColors.BorderSubtle, RoundedCornerShape(14.dp))
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth().background(EvaColors.EvaSurface).padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(lang.ifBlank { "code" }, color = EvaColors.TextMuted, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                IconButton(onClick = { clipboard.setText(AnnotatedString(body)); copied = true }, modifier = Modifier.size(28.dp)) {
                    Icon(if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy, "Copy code", tint = if (copied) EvaColors.Success else EvaColors.TextMuted, modifier = Modifier.size(15.dp))
                }
            }
            Box(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(12.dp)) {
                Text(body, color = Color(0xFFE6EDF3), fontFamily = FontFamily.Monospace, fontSize = 13.sp, lineHeight = 19.sp)
            }
        }
    }
}

@Composable
private fun MarkdownTable(header: List<String>, rows: List<List<String>>, accent: Color) {
    val colCount = maxOf(header.size, rows.maxOfOrNull { it.size } ?: 0).coerceAtLeast(1)
    Box(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .border(1.dp, EvaColors.BorderSubtle, RoundedCornerShape(12.dp))
            .horizontalScroll(rememberScrollState())
    ) {
        Column(modifier = Modifier.width(IntrinsicSize.Max)) {
            Row(modifier = Modifier.background(EvaColors.EvaSurface)) {
                for (c in 0 until colCount) {
                    Text(parseEvaMarkdown(header.getOrNull(c).orEmpty(), accent), color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, modifier = Modifier.width(120.dp).padding(10.dp))
                }
            }
            rows.forEachIndexed { rIdx, r ->
                HorizontalDivider(color = EvaColors.BorderSubtle)
                Row(modifier = Modifier.background(if (rIdx % 2 == 0) EvaColors.EvaBg else EvaColors.EvaSurface.copy(alpha = 0.45f))) {
                    for (c in 0 until colCount) {
                        Text(parseEvaMarkdown(r.getOrNull(c).orEmpty(), accent), color = EvaColors.TextPrimary, fontSize = 13.sp, modifier = Modifier.width(120.dp).padding(10.dp))
                    }
                }
            }
        }
    }
}
