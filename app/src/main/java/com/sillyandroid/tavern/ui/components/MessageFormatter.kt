package com.sillyandroid.tavern.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.em

/**
 * SillyTavern-style message formatting: *actions* in muted italics, "dialogue" in the quote colour,
 * **bold**, ~~strike~~, `code`, ``` fenced blocks ``` and # headings.
 */
object MessageFormatter {

    private val inline = Regex(
        "(`[^`\\n]+`)" +                          // 1 inline code
            "|(\\*\\*\\*[^*]+?\\*\\*\\*)" +       // 2 bold italic
            "|(\\*\\*[^*]+?\\*\\*)" +             // 3 bold
            "|(\\*[^*\\n]+?\\*)" +                // 4 italic
            "|((?<!\\w)_[^_\\n]+?_(?!\\w))" +     // 5 italic underscore
            "|(\"[^\"\\n]+?\")" +                 // 6 straight quotes
            "|(\u201C[^\u201D\\n]+?\u201D)" +     // 7 curly quotes
            "|(~~[^~]+?~~)" +                     // 8 strike
            "|(\u00AB[^\u00BB\\n]+?\u00BB)"       // 9 guillemets
    )

    data class Colors(val quote: Color, val italic: Color, val codeBg: Color, val heading: Color)

    fun format(raw: String, colors: Colors): AnnotatedString {
        val text = raw.replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
        return buildAnnotatedString {
            val lines = text.split('\n')
            var inFence = false
            lines.forEachIndexed { i, line ->
                if (line.trimStart().startsWith("```")) {
                    inFence = !inFence
                    return@forEachIndexed
                }
                if (inFence) {
                    withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = colors.codeBg, fontSize = 0.9.em)) { append(line) }
                } else {
                    val heading = Regex("^(#{1,6})\\s+(.*)").find(line)
                    when {
                        heading != null -> withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = colors.heading, fontSize = (1.35 - heading.groupValues[1].length * 0.07).em)) {
                            parseInline(heading.groupValues[2], colors)
                        }
                        line.startsWith("> ") -> withStyle(SpanStyle(color = colors.italic)) { append("\u2503 "); parseInline(line.drop(2), colors) }
                        line.matches(Regex("^\\s*([-*_])\\s*\\1\\s*\\1[\\s\\-*_]*$")) -> withStyle(SpanStyle(color = colors.italic)) { append("\u2015\u2015\u2015\u2015\u2015\u2015") }
                        else -> parseInline(line, colors)
                    }
                }
                if (i < lines.lastIndex) append('\n')
            }
        }
    }

    private fun AnnotatedString.Builder.parseInline(s: String, colors: Colors) {
        var last = 0
        for (m in inline.findAll(s)) {
            if (m.range.first < last) continue
            append(s.substring(last, m.range.first))
            val v = m.value
            when {
                m.groups[1] != null -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = colors.codeBg, fontSize = 0.9.em)) { append(v.trim('`')) }
                m.groups[2] != null -> withStyle(SpanStyle(fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic)) { parseInline(v.substring(3, v.length - 3), colors) }
                m.groups[3] != null -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { parseInline(v.substring(2, v.length - 2), colors) }
                m.groups[4] != null || m.groups[5] != null -> withStyle(SpanStyle(fontStyle = FontStyle.Italic, color = colors.italic)) { parseInline(v.substring(1, v.length - 1), colors) }
                m.groups[6] != null || m.groups[7] != null || m.groups[9] != null -> withStyle(SpanStyle(color = colors.quote)) {
                    append(v.first()); parseInline(v.substring(1, v.length - 1), colors); append(v.last())
                }
                m.groups[8] != null -> withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) { parseInline(v.substring(2, v.length - 2), colors) }
            }
            last = m.range.last + 1
        }
        append(s.substring(last))
    }
}
