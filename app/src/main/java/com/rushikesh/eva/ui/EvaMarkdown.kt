package com.rushikesh.eva.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle

private val speakerPrefixRegex = Regex("""^(?i)\*{0,2}eva\s*:\s*\*{0,2}\s*""")
private val bulletLineRegex = Regex("""(?m)^[\*\-]\s+""")
private val inlineTokenRegex = Regex("""\*\*(.+?)\*\*|`([^`]+)`|(?<!\*)\*([^*\n]+)\*(?!\*)""")

fun cleanEvaText(raw: String): String =
    raw.trim()
        .replace(speakerPrefixRegex, "")
        .replace(bulletLineRegex, "• ")

fun parseEvaMarkdown(raw: String, accent: Color): AnnotatedString {
    val clean = cleanEvaText(raw)
    return buildAnnotatedString {
        var cursor = 0
        for (m in inlineTokenRegex.findAll(clean)) {
            if (m.range.first > cursor) {
                append(clean.substring(cursor, m.range.first).replace("**", ""))
            }
            when {
                m.groups[1] != null -> withStyle(
                    SpanStyle(fontWeight = FontWeight.SemiBold, color = Color.White)
                ) { append(m.groups[1]!!.value) }
                m.groups[2] != null -> withStyle(
                    SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        background = EvaColors.CodeBg,
                        color = accent
                    )
                ) { append(" ${m.groups[2]!!.value} ") }
                m.groups[3] != null -> withStyle(
                    SpanStyle(fontStyle = FontStyle.Italic)
                ) { append(m.groups[3]!!.value) }
            }
            cursor = m.range.last + 1
        }
        if (cursor < clean.length) {
            append(clean.substring(cursor).replace("**", ""))
        }
    }
}
