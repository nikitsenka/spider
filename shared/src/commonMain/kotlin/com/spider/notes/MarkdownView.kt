package com.spider.notes

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val bodyStyle = TextStyle(fontSize = 16.sp, lineHeight = 25.sp, color = Obsidian.Text)

private val inlineRe = Regex(
    """`([^`]+)`|\*\*(.+?)\*\*|(?<!\w)__(.+?)__(?!\w)|~~(.+?)~~|(?<![*\w])\*(?![\s*])(.+?)(?<![\s*])\*(?!\*)|(?<!\w)_(?![\s_])(.+?)(?<![\s_])_(?!\w)|\[([^\]]+)]\(([^)\s]+)\)""",
)

private val codeSpan = SpanStyle(
    fontFamily = FontFamily.Monospace,
    fontSize = 14.sp,
    background = Obsidian.CodeBackground,
    color = Obsidian.Text,
)

fun inlineMarkdown(text: String): AnnotatedString = buildAnnotatedString { appendInline(text) }

private fun AnnotatedString.Builder.appendInline(text: String) {
    var pos = 0
    for (m in inlineRe.findAll(text)) {
        append(text.substring(pos, m.range.first))
        val g = m.groupValues
        when {
            g[1].isNotEmpty() -> withStyle(codeSpan) { append(g[1]) }
            g[2].isNotEmpty() -> withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = Obsidian.TextBright)) { appendInline(g[2]) }
            g[3].isNotEmpty() -> withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = Obsidian.TextBright)) { appendInline(g[3]) }
            g[4].isNotEmpty() -> withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) { appendInline(g[4]) }
            g[5].isNotEmpty() -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { appendInline(g[5]) }
            g[6].isNotEmpty() -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { appendInline(g[6]) }
            g[7].isNotEmpty() -> appendLink(g[7], g[8])
        }
        pos = m.range.last + 1
    }
    append(text.substring(pos))
}

private fun AnnotatedString.Builder.appendLink(label: String, url: String) {
    val style = SpanStyle(color = Obsidian.AccentText, textDecoration = TextDecoration.Underline)
    val external = url.startsWith("http://") || url.startsWith("https://") || url.startsWith("mailto:")
    if (external) {
        withLink(LinkAnnotation.Url(url, TextLinkStyles(style))) { append(label) }
    } else {
        withStyle(style) { append(label) }
    }
}

@Composable
fun MarkdownView(source: String, onToggleTask: (line: Int) -> Unit, modifier: Modifier = Modifier) {
    val blocks = remember(source) { parseMarkdown(source) }
    Column(modifier) {
        blocks.forEachIndexed { index, block ->
            val previous = blocks.getOrNull(index - 1)
            val gap = when {
                index == 0 -> 0.dp
                block is MdHeading -> 22.dp
                block.isListLike() && previous?.isListLike() == true -> 2.dp
                else -> 12.dp
            }
            Spacer(Modifier.height(gap))
            when (block) {
                is MdHeading -> Heading(block)
                is MdParagraph -> Text(inlineMarkdown(block.text), style = bodyStyle)
                is MdListItem -> ListItem(block)
                is MdTask -> TaskItem(block) { onToggleTask(block.line) }
                is MdQuote -> Quote(block)
                is MdCode -> CodeBlock(block)
                MdRule -> HorizontalDivider(Modifier.padding(vertical = 8.dp), color = Obsidian.Border)
            }
        }
    }
}

private fun MdBlock.isListLike() = this is MdListItem || this is MdTask

@Composable
private fun Heading(block: MdHeading) {
    val (size, weight) = when (block.level) {
        1 -> 30.sp to FontWeight.Bold
        2 -> 23.sp to FontWeight.SemiBold
        3 -> 20.sp to FontWeight.SemiBold
        else -> 17.sp to FontWeight.SemiBold
    }
    Text(
        inlineMarkdown(block.text),
        style = TextStyle(fontSize = size, lineHeight = size * 1.25f, fontWeight = weight, color = Obsidian.TextBright),
    )
}

@Composable
private fun ListItem(block: MdListItem) {
    Row(Modifier.padding(start = (block.indent * 18).dp)) {
        Text(
            block.marker ?: "•",
            style = bodyStyle.copy(color = Obsidian.TextFaint),
            modifier = Modifier.width(if (block.marker == null) 18.dp else 26.dp),
        )
        Text(inlineMarkdown(block.text), style = bodyStyle)
    }
}

@Composable
private fun TaskItem(block: MdTask, onToggle: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = (block.indent * 18).dp)
            .clickable(role = Role.Checkbox, onClick = onToggle),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(
            checked = block.checked,
            onCheckedChange = { onToggle() },
            colors = CheckboxDefaults.colors(
                checkedColor = Obsidian.Accent,
                uncheckedColor = Obsidian.TextMuted,
                checkmarkColor = Obsidian.TextBright,
            ),
        )
        Text(
            inlineMarkdown(block.text),
            style = if (block.checked) {
                bodyStyle.copy(color = Obsidian.TextDim, textDecoration = TextDecoration.LineThrough)
            } else {
                bodyStyle
            },
        )
    }
}

@Composable
private fun Quote(block: MdQuote) {
    Row(Modifier.height(IntrinsicSize.Min)) {
        Box(Modifier.width(3.dp).fillMaxHeight().background(Obsidian.Accent))
        Spacer(Modifier.width(14.dp))
        Text(inlineMarkdown(block.text), style = bodyStyle.copy(fontStyle = FontStyle.Italic))
    }
}

@Composable
private fun CodeBlock(block: MdCode) {
    Box(
        Modifier
            .fillMaxWidth()
            .background(Obsidian.CodeBackground, RoundedCornerShape(6.dp))
            .horizontalScroll(rememberScrollState())
            .padding(12.dp),
    ) {
        Text(
            block.text,
            style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 14.sp, lineHeight = 21.sp, color = Obsidian.Text),
            softWrap = false,
        )
    }
}
