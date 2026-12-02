package com.spider.notes

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.sp

object MarkdownHighlight : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText =
        TransformedText(highlightMarkdown(text.text), OffsetMapping.Identity)
}

private val faint = SpanStyle(color = Obsidian.TextFaint)
private val accent = SpanStyle(color = Obsidian.AccentText)
private val bold = SpanStyle(fontWeight = FontWeight.Bold, color = Obsidian.TextBright)
private val italic = SpanStyle(fontStyle = FontStyle.Italic)
private val strike = SpanStyle(textDecoration = TextDecoration.LineThrough)
private val code = SpanStyle(fontFamily = FontFamily.Monospace, fontSize = 14.sp, background = Obsidian.CodeBackground)

private val headingRe = Regex("""^(#{1,6}\s+)(.*)$""")
private val taskRe = Regex("""^(\s*[-*+]\s+\[([ xX])]\s)(.*)$""")
private val listRe = Regex("""^(\s*(?:[-*+]|\d+[.)])\s)(.*)$""")
private val quoteRe = Regex("""^(\s*>\s?)(.*)$""")
private val fenceRe = Regex("""^\s*(```|~~~)""")

private class InlineRule(val regex: Regex, val open: Int, val close: Int, val inner: SpanStyle)

private val inlineRules = listOf(
    InlineRule(Regex("""`[^`]+`"""), 1, 1, code),
    InlineRule(Regex("""\*\*.+?\*\*"""), 2, 2, bold),
    InlineRule(Regex("""(?<!\w)__.+?__(?!\w)"""), 2, 2, bold),
    InlineRule(Regex("""~~.+?~~"""), 2, 2, strike),
    InlineRule(Regex("""(?<![*\w])\*(?![\s*]).+?(?<![\s*])\*(?!\*)"""), 1, 1, italic),
    InlineRule(Regex("""(?<!\w)_(?![\s_]).+?(?<![\s_])_(?!\w)"""), 1, 1, italic),
)

private val linkRe = Regex("""\[([^\]]+)]\(([^)]*)\)""")

fun highlightMarkdown(source: String): AnnotatedString {
    val builder = AnnotatedString.Builder(source)
    var offset = 0
    var inFence = false
    for (line in source.split('\n')) {
        val end = offset + line.length
        when {
            fenceRe.containsMatchIn(line) -> {
                builder.addStyle(faint, offset, end)
                builder.addStyle(code, offset, end)
                inFence = !inFence
            }
            inFence -> builder.addStyle(code, offset, end)
            else -> builder.styleLine(line, offset)
        }
        offset = end + 1
    }
    return builder.toAnnotatedString()
}

private fun AnnotatedString.Builder.styleLine(line: String, start: Int) {
    headingRe.matchEntire(line)?.let { m ->
        val markerLength = m.groupValues[1].length
        val level = m.groupValues[1].trim().length
        val size = when (level) {
            1 -> 24.sp
            2 -> 20.sp
            3 -> 18.sp
            else -> 16.sp
        }
        addStyle(faint, start, start + markerLength)
        addStyle(SpanStyle(fontSize = size, fontWeight = FontWeight.Bold, color = Obsidian.TextBright), start + markerLength, start + line.length)
        styleInline(line, start)
        return
    }
    taskRe.matchEntire(line)?.let { m ->
        val markerLength = m.groupValues[1].length
        addStyle(accent, start, start + markerLength)
        if (m.groupValues[2] != " ") {
            addStyle(SpanStyle(color = Obsidian.TextDim, textDecoration = TextDecoration.LineThrough), start + markerLength, start + line.length)
        }
        styleInline(line, start)
        return
    }
    listRe.matchEntire(line)?.let { m ->
        addStyle(accent, start, start + m.groupValues[1].length)
        styleInline(line, start)
        return
    }
    quoteRe.matchEntire(line)?.let { m ->
        val markerLength = m.groupValues[1].length
        addStyle(faint, start, start + markerLength)
        addStyle(italic, start + markerLength, start + line.length)
        styleInline(line, start)
        return
    }
    styleInline(line, start)
}

private fun AnnotatedString.Builder.styleInline(line: String, start: Int) {
    for (rule in inlineRules) {
        for (m in rule.regex.findAll(line)) {
            val from = start + m.range.first
            val to = start + m.range.last + 1
            addStyle(faint, from, from + rule.open)
            addStyle(rule.inner, from + rule.open, to - rule.close)
            addStyle(faint, to - rule.close, to)
        }
    }
    for (m in linkRe.findAll(line)) {
        val from = start + m.range.first
        val labelEnd = from + 1 + m.groupValues[1].length
        addStyle(faint, from, from + 1)
        addStyle(accent, from + 1, labelEnd)
        addStyle(faint, labelEnd, start + m.range.last + 1)
    }
}
