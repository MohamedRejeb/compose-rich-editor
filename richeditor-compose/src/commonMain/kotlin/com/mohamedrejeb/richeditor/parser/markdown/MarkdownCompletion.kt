package com.mohamedrejeb.richeditor.parser.markdown

/**
 * A Markdown [text] that can be shown.
 *
 * @property isBlockOpen the text ends in a code block or a formula without an end.
 */
internal class CompletedMarkdown(val text: String, val isBlockOpen: Boolean = false)

/**
 * Makes the start of a Markdown text one that can be shown, so that it does not jump when the rest arrives.
 *
 * - Bold, italic, struck text and code without an end are closed, so `**bol` is bold.
 * - A link without the end of its address is its text, and an image is nothing.
 * - The first line of a table is nothing until the line below it is there.
 * - Characters at the end that only start something, such as `**`, `- ` or `##`, are left out.
 * - Half of an emoji is left out.
 * - A formula without an end is closed, and [CompletedMarkdown.isBlockOpen] says so.
 */
internal fun completeMarkdown(text: String): CompletedMarkdown {
    // The other half of the emoji is still to come.
    if (text.lastOrNull()?.isHighSurrogate() == true) return completeMarkdown(text.dropLastWhile { it.isHighSurrogate() })
    val lines = text.split('\n')
    val ending = MarkdownEnding.of(lines)

    val fence = ending.fence
    if (fence != null && ending.fenceLine < lines.lastIndex) {
        val isClosing = fence.isClosingStart(lines.last())
        return CompletedMarkdown(if (isClosing) text.substring(0, text.length - lines.last().length) else text, isBlockOpen = true)
    }
    if (ending.formulaClose != null) return completeFormula(lines, ending.formulaLine, ending.formulaClose)

    // The language of a code block can still be cut off.
    var end = if (fence != null) lines.lastIndex else lines.size
    val start = ending.textLine
    if (start >= lines.size) return CompletedMarkdown(text)

    // The last line is empty when the one above it is whole.
    val isWhole = end > start && lines[end - 1].isEmpty()
    val tableEnd = if (isWhole) end - 1 else end
    val tableLines = lines.subList(start, tableEnd).tableLines()
    if (tableLines == 1 || (tableLines == 2 && !isWhole && lines[tableEnd - 1].isTableDelimiter())) end = tableEnd - tableLines
    else if (tableLines > 1 && isWhole) return CompletedMarkdown(text)
    if (end == lines.size && lines.last().isOnlyStart()) end--

    if (end <= start) return CompletedMarkdown(lines.subList(0, minOf(start, end)).joinToString("\n"))
    val before = lines.subList(0, start).joinToString("") { it + "\n" }
    val last = lines.subList(start, end).joinToString("\n")
    // Each cell of a table has formatting of its own.
    val cellStart = if (tableLines > 2) last.lastCellStart() else 0
    return CompletedMarkdown(before + last.substring(0, cellStart) + InlineCompletion(last.substring(cellStart)).complete())
}

/** How many of these lines, counted from the last one, start with a bar. */
private fun List<String>.tableLines(): Int = asReversed().takeWhile { it.startsWith('|', it.contentStart()) }.size

private fun String.startsWith(char: Char, index: Int): Boolean = getOrNull(index) == char

private fun String.isTableDelimiter(): Boolean = substring(contentStart()).all { it in "|-: \t" }

private fun String.lastCellStart(): Int {
    var index = lastIndexOf('|')
    while (index > 0 && this[index - 1] == '\\') index = lastIndexOf('|', index - 1)
    return index + 1
}

/** Whether nothing can be said yet about a line that starts like this. */
private fun String.isOnlyStart(): Boolean {
    if (isEmpty()) return false
    val start = contentStart()
    val content = substring(start).trim()
    return content.all { it in "#>*+-=_~`|$\\<" } ||
        content.isListNumberStart() ||
        (start > 0 && content in checkBoxStarts) ||
        content.isAddressStart() ||
        ('>' in take(start) && content.isAlertTitle(isWhole = false))
}

private const val MaxNumberLength = 9
private val bareAddressStarts = listOf("https://", "http://", "www.")
private val checkBoxStarts = setOf("[", "[x", "[X", "[]", "[ ]", "[x]", "[X]")

private fun String.isListNumberStart(): Boolean {
    val number = removeSuffix(".").removeSuffix(")")
    return length - number.length <= 1 && number.length in 1..MaxNumberLength && number.all { it in '0'..'9' }
}

/** Whether this is `[!NOTE]` or the start of it. */
private fun String.isAlertTitle(isWhole: Boolean): Boolean =
    startsWith("[!") && (!isWhole || endsWith(']')) && substring(2).removeSuffix("]").all { it.isLetter() }

/** Whether this is the start of `[name]: https://example.com "Title"`, and not a footnote or text such as `[Name]: Hello, you`. */
private fun String.isAddressStart(): Boolean {
    val nameEnd = indexOf(']')
    if (!startsWith('[') || startsWith("[^") || nameEnd <= 1 || !startsWith(':', nameEnd + 1)) return false
    val address = substring(nameEnd + 2).trimStart()
    val behindAddress = address.dropWhile { !it.isWhitespace() }.trimStart()
    return address.startsWith('<') || behindAddress.isEmpty() || behindAddress[0] in "\"'("
}

/** What is open at the end of a text. */
private class MarkdownEnding(
    /** The code block that the last line is in, which starts at [fenceLine]. */
    val fence: MarkdownFence?,
    val fenceLine: Int,
    /** What closes the formula that the last line is in, which starts at [formulaLine]. */
    val formulaClose: String?,
    val formulaLine: Int,
    /** Where the last lines of text start, or the number of lines when the last one is no text. */
    val textLine: Int,
) {
    companion object {
        fun of(lines: List<String>): MarkdownEnding {
            var fence: MarkdownFence? = null
            var fenceLine = -1
            var close: String? = null
            var formulaLine = -1
            var textLine = 0
            var isInList = false
            var isBelowEmptyLine = true
            var isIndentedCode = false
            lines.forEachIndexed { index, line ->
                val isLast = index == lines.lastIndex
                val open = fence
                if (open != null && !open.endsBefore(line)) {
                    if (open.isClosedBy(line)) fence = null
                    textLine = index + 1
                    return@forEachIndexed
                }
                fence = fenceOpenedBy(line)
                if (fence != null) {
                    fenceLine = index
                    close = null
                    // The text above a line that is only the start of a code block can still be open.
                    if (!isLast) textLine = index + 1
                    return@forEachIndexed
                }
                // In a quote, a line with only its `>` is an empty one.
                if (line.isBlank() || (!isLast && line.all { it == '>' || it.isWhitespace() })) {
                    // More text can still come on the last line.
                    if (!isLast) {
                        close = null
                        textLine = index + 1
                        isBelowEmptyLine = true
                    }
                    return@forEachIndexed
                }

                val contentStart = line.contentStart()
                val delimiter = close
                if (delimiter != null) {
                    if (line.delimiterIndex(delimiter) >= 0) {
                        close = null
                        textLine = index + 1
                    }
                    return@forEachIndexed
                }
                val opened = BlockDelimiters.entries.firstOrNull { line.startsWith(it.key, contentStart) }
                if (opened != null && line.substring(contentStart + opened.key.length).delimiterIndex(opened.value) < 0) {
                    close = opened.value
                    formulaLine = index
                }

                val hasMarker = line.listContentStart() > 0
                if (hasMarker) isInList = true
                else if (isBelowEmptyLine && !line[0].isWhitespace()) isInList = false
                if (isBelowEmptyLine) isIndentedCode = !isInList && line.take(IndentOfCode).isBlank()
                isBelowEmptyLine = false
                val isBelowHeading = index > 0 && lines[index - 1].startsWith('#', lines[index - 1].contentStart())
                if (hasMarker || isBelowHeading || line.startsWith('#', contentStart)) textLine = index
                val isTitle = !isLast && '>' in line.take(contentStart) && line.substring(contentStart).trim().isAlertTitle(isWhole = true)
                if (isTitle) textLine = index + 1
            }
            return MarkdownEnding(fence, fenceLine, close, formulaLine, if (isIndentedCode && fence == null) lines.size else textLine)
        }

        private const val IndentOfCode = 4
    }
}

private fun completeFormula(lines: List<String>, start: Int, close: String): CompletedMarkdown {
    val before = lines.subList(0, start).joinToString("") { it + "\n" }
    // The last character can be the first one of the end.
    val formula = lines.subList(start, lines.size).joinToString("\n").trimEnd().removeSuffix(close.take(1)).trimEnd()
    val contentStart = lines[start].contentStart()
    if (formula.length <= contentStart + close.length || formula.substring(contentStart + close.length).all { it.isWhitespace() || it == '>' }) {
        return CompletedMarkdown(before)
    }
    val quotes = "> ".repeat(lines[start].take(contentStart).count { it == '>' })
    return CompletedMarkdown("$before$formula\n$quotes$close", isBlockOpen = true)
}

/** Closes what is open in the last [text] of a document, which is one paragraph, heading, list item or cell. */
internal class InlineCompletion(private val text: CharSequence) {

    /** Markers that can still be closed: [count] times [char] at [index]. */
    private class Opener(val char: Char, val index: Int, var count: Int)

    private class Bracket(val index: Int, val isImage: Boolean, val openerCount: Int)

    private val isRemoved = BooleanArray(text.length)
    private val openers = mutableListOf<Opener>()
    private val brackets = mutableListOf<Bracket>()
    private val openerCounts = mutableMapOf<Char, Int>()
    private val lastLineStart = text.trimEnd().lastIndexOf('\n') + 1

    // What stands in front of the markers that close the openers.
    private var codeEnd = ""

    // The text from here on is shown as it is written.
    private var literalStart = text.length

    // Each of these remembers what it found, so that a long text of openers is not searched again for each of them.
    private val lineEnds = NextIndex { text[it] == '\n' }
    private val wordEnds = NextIndex { text[it].isWhitespace() }
    private val tagEnds = NextIndex { text[it] == '>' || text[it] == '\n' }
    private val addressEnds by lazy(LazyThreadSafetyMode.NONE) { findAddressEnds() }
    private val wordStarts by lazy(LazyThreadSafetyMode.NONE) { findNext { !text[it].isWhitespace() } }
    private val titleEnds = "\"')".associateWith { quote ->
        lazy(LazyThreadSafetyMode.NONE) { findNext { text[it] == quote && !isEscaped(it) } }
    }
    private val dollarEnds by lazy(LazyThreadSafetyMode.NONE) { findDollarEnds() }

    // Before which offset there is no `\)` on the line.
    private var noFormulaEndBefore = 0

    // The characters that would start a list or a heading now that the bracket in front of them is gone.
    private val escaped = mutableSetOf<Int>()

    /**
     * Finds the first offset from another one on that [matches], or the length of the text. It remembers one place, so
     * it is only for offsets that go up. The others use [findNext].
     */
    private inner class NextIndex(private val matches: (Int) -> Boolean) {
        private var from = 0
        private var found = -1

        fun from(index: Int): Int {
            if (index in from..found) return found
            from = index
            found = index
            while (found < text.length && !matches(found)) found++
            return found
        }
    }

    private fun isEscaped(index: Int): Boolean = index > 0 && text[index - 1] == '\\'

    fun complete(): String {
        var index = 0
        val end = text.trimEnd().length
        while (index in 0 until end) index = next(index, end)

        brackets.forEach { bracket ->
            if (bracket.index < lastLineStart || end - bracket.index > MaxLabelLength) return@forEach
            if (bracket.isImage) {
                remove(bracket.index, end)
                // Code without an end goes on up to the end of the text, so it is in the image.
                codeEnd = ""
            } else {
                removeBracket(bracket.index)
            }
        }

        var last = lastVisible(end)
        while (openers.isNotEmpty() && openers.last().let { it.index + it.count > last }) {
            // Nothing is formatted yet.
            val opener = openers.removeAt(openers.lastIndex)
            remove(opener.index, opener.index + opener.count)
            last = lastVisible(end)
        }

        return buildString {
            append(0, last + 1)
            append(codeEnd)
            openers.asReversed().forEach { opener -> repeat(opener.count) { append(opener.char) } }
            append(last + 1, text.length)
        }
    }

    private fun StringBuilder.append(start: Int, end: Int) {
        for (index in start until end) {
            if (isRemoved[index]) continue
            if (index in escaped || (index >= literalStart && text[index].isMarkdownSymbol())) append('\\')
            append(text[index])
        }
    }

    private fun Char.isMarkdownSymbol(): Boolean = this in '!'..'/' || this in ':'..'@' || this in '['..'`' || this in '{'..'~'

    private fun lastVisible(end: Int): Int {
        var index = end - 1
        while (index >= 0 && (isRemoved[index] || text[index].isWhitespace())) index--
        return index
    }

    private fun remove(start: Int, end: Int) {
        for (index in start until minOf(end, text.length)) isRemoved[index] = true
    }

    /** Removes the `[` at [index]. The text of `[1. Setup](https://exa` is no list item. */
    private fun removeBracket(index: Int) {
        remove(index, index + 1)
        var next = index + 1
        while (next < text.length && next - index <= MaxNumberLength && text[next] in '0'..'9') next++
        val symbols = if (next > index + 1) ".)" else "-+#>=~"
        if (next < text.length && text[next] in symbols) escaped += next
    }

    /** Reads what is at [index]. Returns where to go on, which is [end] when the rest is part of it. */
    private fun next(index: Int, end: Int): Int = when (val char = text[index]) {
        '\\' -> readBackslash(index, end)
        '`' -> readCode(index, end)
        '*', '_', '~' -> readMarkers(index, end)
        '$' -> readDollar(index)
        '<' -> readTag(index, end)
        '!', '[' -> {
            val isImage = char == '!'
            if (isImage && text.getOrNull(index + 1) != '[') {
                if (index == end - 1) end else index + 1
            } else {
                brackets += Bracket(index, isImage, openers.size)
                if (isImage) index + 2 else index + 1
            }
        }
        ']' -> readBracketEnd(index, end)
        'h', 'w' -> bareAddressEnd(index)
        else -> index + 1
    }

    /** Where the address of a web page ends that starts at [index], or the next offset. A `_` inside of it is no marker. */
    private fun bareAddressEnd(index: Int): Int {
        val isAddress = text.getOrNull(index - 1)?.isLetterOrDigit() != true && bareAddressStarts.any { text.startsWith(it, index) }
        if (!isAddress) return index + 1
        var end = index
        while (end < text.length && !text[end].isWhitespace() && text[end] !in "<>[]()*`~\"\\") end++
        while (text[end - 1] == '_') end--
        return end
    }

    private fun readBackslash(index: Int, end: Int): Int {
        if (index == end - 1) {
            remove(index, end)
            return end
        }
        if (text[index + 1] != '(') return index + 2
        if (index < noFormulaEndBefore) return index + 2
        val lineEnd = lineEnds.from(index)
        val close = inlineEnd(text, index + 2, lineEnd)
        if (close >= 0) return close + 2
        if (index < lastLineStart) {
            noFormulaEndBefore = lineEnd
            return index + 2
        }
        // The source of a formula has characters that are formatting elsewhere.
        literalStart = index
        return end
    }

    private fun readCode(index: Int, end: Int): Int {
        val codeStart = runEnd(index)
        val length = codeStart - index
        val close = text.backtickRunIndex(length, codeStart)
        if (close >= 0) return close + length
        var codeEnd = end
        while (codeEnd > codeStart && text[codeEnd - 1] == '`') codeEnd--
        // The first characters of the end, or more than it can have.
        remove(codeEnd, end)
        if (text.substring(codeStart, codeEnd).isBlank()) remove(index, codeStart) else this.codeEnd = "`".repeat(length)
        return end
    }

    private fun runEnd(start: Int): Int {
        var end = start
        while (end < text.length && text[end] == text[start]) end++
        return end
    }

    private fun readDollar(index: Int): Int {
        val start = runEnd(index)
        val close = dollarEnds[index]
        if (close < 0 || close > lineEnds.from(start)) return start
        val isFormula = close > start && !text[start].isWhitespace() && !text[close - 1].isWhitespace() &&
            text.getOrNull(close + start - index)?.isLetterOrDigit() != true
        return if (isFormula) close + start - index else start
    }

    private fun readTag(index: Int, end: Int): Int {
        val next = text.getOrNull(index + 1)
        if (index < end - 1 && next != '/' && next != '!' && next?.isLetter() != true) return index + 1
        val close = tagEnds.from(index)
        if (close < text.length && text[close] == '>') return close + 1
        var nameEnd = if (next == '/') index + 2 else index + 1
        while (nameEnd < end && text[nameEnd].isLetterOrDigit()) nameEnd++
        if (nameEnd < end && !isAttributeStart(nameEnd, end)) return index + 1
        remove(index, end)
        return end
    }

    /** Whether the text from [start] to [end] is the start of an attribute, as in ` href="https`. */
    private fun isAttributeStart(start: Int, end: Int): Boolean {
        var index = start
        while (index < end && text[index] == ' ') index++
        if (index == start) return false
        while (index < end && (text[index].isLetterOrDigit() || text[index] == '-')) index++
        return index == end || text[index] == '='
    }

    private fun readMarkers(index: Int, end: Int): Int {
        val char = text[index]
        val runEnd = runEnd(index)
        var count = runEnd - index
        // One tilde is always text here.
        if (char == '~' && count != 2 && runEnd < end) return runEnd

        val before = text.getOrNull(index - 1) ?: ' '
        val after = if (runEnd >= end) ' ' else text[runEnd]
        val isLeft = !after.isWhitespace() && (!after.isMarkdownSymbol() || before.isWhitespace() || before.isMarkdownSymbol())
        val isRight = !before.isWhitespace() && (!before.isMarkdownSymbol() || after.isWhitespace() || after.isMarkdownSymbol())
        val canOpen = isLeft && (char != '_' || !isRight || before.isMarkdownSymbol())
        val canClose = isRight && (char != '_' || !isLeft || after.isMarkdownSymbol())

        while (canClose && count > 0 && (openerCounts[char] ?: 0) > 0) {
            val opener = openers.last { it.char == char }
            // One of the two characters that end `**bold`.
            if (runEnd >= end && count == 1 && opener.count >= 2) break
            while (openers.last() !== opener) dropLastOpener()
            val used = minOf(2, count, opener.count)
            opener.count -= used
            count -= used
            if (opener.count == 0) dropLastOpener()
        }
        if (runEnd >= end) {
            remove(runEnd - count, runEnd)
        } else if (canOpen && count > 0) {
            openers += Opener(char, runEnd - count, count)
            openerCounts[char] = (openerCounts[char] ?: 0) + 1
        }
        return runEnd
    }

    private fun dropLastOpener() {
        val opener = openers.removeAt(openers.lastIndex)
        openerCounts[opener.char] = openerCounts.getValue(opener.char) - 1
    }

    private fun readBracketEnd(index: Int, end: Int): Int {
        val bracket = brackets.removeLastOrNull() ?: return index + 1
        val linkEnd = when {
            index == end - 1 -> OpenEnd
            text[index + 1] == '(' -> destinationEnd(index + 2, end)
            text[index + 1] == '[' -> text.indexOf(']', index + 2).let { if (it < 0) OpenEnd else it + 1 }
            else -> NoLink
        }
        if (linkEnd == NoLink) return index + 1
        if (linkEnd != OpenEnd) {
            // Formatting does not go on over the edge of a link.
            while (openers.size > bracket.openerCount) dropLastOpener()
            return linkEnd
        }
        if (index < lastLineStart) return index + 1
        if (bracket.isImage) {
            while (openers.size > bracket.openerCount) dropLastOpener()
            remove(bracket.index, end)
        } else {
            removeBracket(bracket.index)
            remove(index, end)
        }
        return end
    }

    /** Where the address and the title of a link end that start at [start], [OpenEnd] or [NoLink]. */
    private fun destinationEnd(start: Int, end: Int): Int {
        var index = start
        while (index < end && text[index] == ' ') index++
        if (index < end && text[index] == '<') {
            index = minOf(tagEnds.from(index) + 1, end)
        } else {
            // Spaces in front of the address do not change where the bracket closes.
            val addressEnd = if (index < end) addressEnds[index] else NoLink
            if (addressEnd >= 0) return addressEnd + 1
            index = minOf(wordEnds.from(index), end)
        }
        if (index < end) index = wordStarts[index]
        if (index >= end) return OpenEnd
        if (text[index] == ')') return index + 1
        val quote = when (text[index]) {
            '"', '\'' -> text[index]
            '(' -> ')'
            else -> return NoLink
        }
        index++
        if (index >= end) return OpenEnd
        index = titleEnds.getValue(quote).value[index] + 1
        if (index < end) index = wordStarts[index]
        if (index >= end) return OpenEnd
        return if (text[index] == ')') index + 1 else NoLink
    }

    /**
     * For each offset, where the address that starts there ends: at the first `)` without a `(` in front of it. It is
     * negative when the address goes on up to a space.
     */
    private fun findAddressEnds(): IntArray {
        val ends = IntArray(text.length)
        // The first `)` that closes nothing behind the offset, for each bracket that is open around it.
        val closing = mutableListOf<Int>()
        for (index in text.indices.reversed()) {
            val char = text[index]
            when {
                char.isWhitespace() -> closing.clear()
                isEscaped(index) -> Unit
                char == ')' -> closing += index
                char == '(' -> closing.removeLastOrNull()
            }
            ends[index] = closing.lastOrNull() ?: NoLink
        }
        return ends
    }

    /** For each offset, the first one from there on that [matches], or the length of the text. */
    private inline fun findNext(matches: (Int) -> Boolean): IntArray {
        val found = IntArray(text.length)
        var next = text.length
        for (index in text.indices.reversed()) {
            if (matches(index)) next = index
            found[index] = next
        }
        return found
    }

    /** For each `$`, where the next run of them starts that is at least as long as the rest of its own run, or -1. */
    private fun findDollarEnds(): IntArray {
        val ends = IntArray(text.length)
        // The runs behind the offset that no longer one stands in front of, with their lengths.
        val runs = mutableListOf<Pair<Int, Int>>()
        var length = 0
        for (index in text.indices.reversed()) {
            if (text[index] != '$') {
                if (length > 0) runs += index + 1 to length
                length = 0
                continue
            }
            length++
            while (runs.isNotEmpty() && runs.last().second < length) runs.removeAt(runs.lastIndex)
            ends[index] = runs.lastOrNull()?.first ?: -1
        }
        return ends
    }

    private companion object {
        const val OpenEnd = -1
        const val NoLink = -2

        /** A bracket with more text behind it is most likely no link. */
        const val MaxLabelLength = 200
    }
}
