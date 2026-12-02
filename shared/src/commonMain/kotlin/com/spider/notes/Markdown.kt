package com.spider.notes

sealed interface MdBlock
data class MdHeading(val level: Int, val text: String) : MdBlock
data class MdParagraph(val text: String) : MdBlock
data class MdListItem(val marker: String?, val text: String, val indent: Int) : MdBlock
data class MdTask(val text: String, val checked: Boolean, val line: Int, val indent: Int) : MdBlock
data class MdQuote(val text: String) : MdBlock
data class MdCode(val text: String) : MdBlock
data object MdRule : MdBlock

private val headingRe = Regex("""^(#{1,6})\s+(.*)$""")
private val ruleRe = Regex("""^\s{0,3}([-*_])(\s*\1){2,}\s*$""")
private val taskRe = Regex("""^(\s*)[-*+]\s+\[([ xX])]\s+(.*)$""")
private val bulletRe = Regex("""^(\s*)[-*+]\s+(.*)$""")
private val orderedRe = Regex("""^(\s*)(\d+[.)])\s+(.*)$""")
private val quoteRe = Regex("""^\s*>\s?(.*)$""")
private val fenceRe = Regex("""^\s*(```|~~~)""")
private val taskMarkRe = Regex("""\[([ xX])]""")

private fun indentLevel(spaces: String) = spaces.replace("\t", "    ").length / 2

private fun startsBlock(line: String) =
    line.isBlank() || fenceRe.containsMatchIn(line) || headingRe.matches(line) || ruleRe.matches(line) ||
        bulletRe.matches(line) || orderedRe.matches(line) || quoteRe.matches(line)

fun parseMarkdown(source: String): List<MdBlock> {
    val lines = source.split('\n').map { it.trimEnd('\r') }
    val blocks = mutableListOf<MdBlock>()
    var i = 0
    while (i < lines.size) {
        val line = lines[i]
        when {
            line.isBlank() -> i++

            fenceRe.containsMatchIn(line) -> {
                val body = mutableListOf<String>()
                i++
                while (i < lines.size && !fenceRe.containsMatchIn(lines[i])) {
                    body += lines[i]
                    i++
                }
                i++
                blocks += MdCode(body.joinToString("\n"))
            }

            ruleRe.matches(line) -> {
                blocks += MdRule
                i++
            }

            headingRe.matches(line) -> {
                val m = headingRe.matchEntire(line)!!
                blocks += MdHeading(m.groupValues[1].length, m.groupValues[2].trim())
                i++
            }

            taskRe.matches(line) -> {
                val m = taskRe.matchEntire(line)!!
                blocks += MdTask(m.groupValues[3], m.groupValues[2] != " ", i, indentLevel(m.groupValues[1]))
                i++
            }

            bulletRe.matches(line) -> {
                val m = bulletRe.matchEntire(line)!!
                blocks += MdListItem(null, m.groupValues[2], indentLevel(m.groupValues[1]))
                i++
            }

            orderedRe.matches(line) -> {
                val m = orderedRe.matchEntire(line)!!
                blocks += MdListItem(m.groupValues[2], m.groupValues[3], indentLevel(m.groupValues[1]))
                i++
            }

            quoteRe.matches(line) -> {
                val body = mutableListOf<String>()
                while (i < lines.size && quoteRe.matches(lines[i])) {
                    body += quoteRe.matchEntire(lines[i])!!.groupValues[1]
                    i++
                }
                blocks += MdQuote(body.joinToString("\n"))
            }

            else -> {
                val body = mutableListOf(line)
                i++
                while (i < lines.size && !startsBlock(lines[i])) {
                    body += lines[i]
                    i++
                }
                blocks += MdParagraph(body.joinToString("\n"))
            }
        }
    }
    return blocks
}

fun toggleTask(source: String, line: Int): String {
    val lines = source.split('\n').toMutableList()
    if (line !in lines.indices) return source
    val mark = taskMarkRe.find(lines[line]) ?: return source
    val replacement = if (mark.groupValues[1] == " ") "[x]" else "[ ]"
    lines[line] = lines[line].replaceRange(mark.range, replacement)
    return lines.joinToString("\n")
}
