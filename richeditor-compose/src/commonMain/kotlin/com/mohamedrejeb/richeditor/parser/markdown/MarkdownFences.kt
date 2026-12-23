package com.mohamedrejeb.richeditor.parser.markdown

private const val MinFenceLength = 3

/**
 * An open code fence: [length] times [marker].
 *
 * @property contentColumn where the text of its list item starts, when the fence is on the line of
 * the list marker. A line further left ends the item, and the fence with it. 0 in all other cases.
 */
internal class MarkdownFence(
    private val marker: Char,
    private val length: Int,
    private val contentColumn: Int,
    val isAfterListMarker: Boolean,
) {
    fun isClosedBy(line: String): Boolean {
        val rest = line.withoutFencePrefix().trimEnd()
        return rest.length >= length && rest.all { it == marker }
    }

    /** Whether [line] is only the start of a line that closes the fence. */
    fun isClosingStart(line: String): Boolean {
        val rest = line.withoutFencePrefix().trimEnd()
        return rest.isNotEmpty() && rest.length < length && rest.all { it == marker }
    }

    fun endsBefore(line: String): Boolean =
        contentColumn > 0 && line.isNotBlank() &&
            line.columnOf(line.indexOfFirst { it != ' ' && it != '\t' }) < contentColumn
}

/** What may stand in front of a fence: the indentation of a list item and the markers of a quote. */
private fun String.withoutFencePrefix(): String = trimStart(' ', '\t', '>')

/** Where the text after the list markers at the start of the line begins, or 0 without a list marker. */
internal fun String.listContentStart(): Int {
    var start = 0
    var index = indexOfFirst { it != ' ' && it != '\t' && it != '>' }
    while (index in indices) {
        if (this[index] in "-*+") {
            index++
        } else {
            val digits = index
            while (getOrNull(index)?.let { it in '0'..'9' } == true) index++
            if (index == digits || (getOrNull(index) != '.' && getOrNull(index) != ')')) break
            index++
        }
        val markerEnd = index
        while (getOrNull(index) == ' ' || getOrNull(index) == '\t') index++
        if (index == markerEnd) break
        start = index
    }
    return start
}

/** The column of the character at [index], with tab stops every four columns. */
private fun String.columnOf(index: Int): Int {
    var column = 0
    for (i in 0 until index) column += if (this[i] == '\t') 4 - column % 4 else 1
    return column
}

/**
 * The fence a line opens, or null when the line opens none. Any indentation, quote marker and list
 * marker in front of it is skipped. Reading a line as a fence when the parser does not costs a
 * missed correction; missing one the parser sees rewrites the code.
 */
internal fun fenceOpenedBy(line: String): MarkdownFence? {
    val contentStart = line.listContentStart()
    val fence = if (contentStart > 0) line.substring(contentStart) else line.withoutFencePrefix()
    val marker = fence.firstOrNull() ?: return null
    if (marker != '`' && marker != '~') return null
    val length = fence.indexOfFirst { it != marker }.let { if (it < 0) fence.length else it }
    if (length < MinFenceLength) return null
    // A backtick fence cannot have a backtick in its info string: that is inline code.
    if (marker == '`' && fence.indexOf('`', length) >= 0) return null
    return MarkdownFence(
        marker = marker,
        length = length,
        contentColumn = if ('>' in line.take(contentStart)) 0 else line.columnOf(contentStart),
        isAfterListMarker = contentStart > 0,
    )
}

/** A backtick fence long enough to hold [code]: longer than any run of backticks inside it. */
internal fun fenceFor(code: String): String = "`".repeat(maxOf(MinFenceLength, longestBacktickRun(code) + 1))

/** A document can have any text as a language, and a line end or a backtick would end the first line or the fence. */
internal fun String?.asFenceLanguage(): String = orEmpty().takeWhile { it != '\n' && it != '\r' && it != '`' }

/** Writes [code] between more backticks than it has in a row, or it would end at its own ones. */
internal fun codeSpanFor(code: String): String {
    val marker = "`".repeat(longestBacktickRun(code) + 1)
    val space = if (code.startsWith('`') || code.endsWith('`') || hasCodeSpanPadding(code)) " " else ""
    return marker + space + code + space + marker
}

/** The text of the code span [markdown], without its markers and the spaces between them and a backtick. */
internal fun readCodeSpan(markdown: String): String {
    val length = markdown.indexOfFirst { it != '`' }
    if (length <= 0 || markdown.length < 2 * length) return markdown
    val code = markdown.substring(length, markdown.length - length)
    return if (hasCodeSpanPadding(code)) code.substring(1, code.length - 1) else code
}

private fun hasCodeSpanPadding(code: String): Boolean {
    if (!code.startsWith(' ') || !code.endsWith(' ')) return false
    val inner = code.trim(' ')
    return inner.startsWith('`') || inner.endsWith('`')
}

private fun longestBacktickRun(code: String): Int {
    var longest = 0
    var run = 0
    code.forEach { char ->
        run = if (char == '`') run + 1 else 0
        if (run > longest) longest = run
    }
    return longest
}
