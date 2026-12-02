package com.spider.notes

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue

private val headingMarkerRe = Regex("""^#{1,6} """)
private val listMarkerRe = Regex("""^([-*+] \[[ xX]] |[-*+] |\d+[.)] )""")
private val taskMarkerRe = Regex("""^[-*+] \[[ xX]] """)

fun TextFieldValue.wrapSelection(marker: String): TextFieldValue {
    val start = selection.min
    val end = selection.max
    val updated = text.substring(0, start) + marker + text.substring(start, end) + marker + text.substring(end)
    return TextFieldValue(updated, TextRange(start + marker.length, end + marker.length))
}

fun TextFieldValue.cycleHeading(): TextFieldValue = editLinePrefix(headingMarkerRe) { current ->
    when (current) {
        "" -> "# "
        "# " -> "## "
        "## " -> "### "
        else -> ""
    }
}

fun TextFieldValue.toggleBullet(): TextFieldValue = editLinePrefix(listMarkerRe) { current ->
    if (current == "- ") "" else "- "
}

fun TextFieldValue.toggleTaskItem(): TextFieldValue = editLinePrefix(listMarkerRe) { current ->
    if (taskMarkerRe.matches(current)) "" else "- [ ] "
}

fun TextFieldValue.insertLink(): TextFieldValue {
    val start = selection.min
    val end = selection.max
    val label = text.substring(start, end).ifEmpty { "link" }
    val url = "https://"
    val updated = text.substring(0, start) + "[$label]($url)" + text.substring(end)
    val urlStart = start + label.length + 3
    return TextFieldValue(updated, TextRange(urlStart, urlStart + url.length))
}

private fun TextFieldValue.editLinePrefix(marker: Regex, next: (String) -> String): TextFieldValue {
    val lineStart = if (selection.min == 0) 0 else text.lastIndexOf('\n', selection.min - 1) + 1
    val rest = text.substring(lineStart)
    val current = marker.find(rest)?.takeIf { it.range.first == 0 }?.value ?: ""
    val replacement = next(current)
    val updated = text.substring(0, lineStart) + replacement + rest.substring(current.length)
    val delta = replacement.length - current.length
    return TextFieldValue(
        updated,
        TextRange(
            (selection.start + delta).coerceAtLeast(lineStart),
            (selection.end + delta).coerceAtLeast(lineStart),
        ),
    )
}
