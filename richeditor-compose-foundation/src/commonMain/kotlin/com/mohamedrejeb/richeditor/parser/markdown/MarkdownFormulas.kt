package com.mohamedrejeb.richeditor.parser.markdown

/** A formula taken out of a Markdown text. [source] is the formula with its delimiters, as it was written. */
internal class MarkdownFormula(val latex: String, val isBlock: Boolean, val source: String)

/**
 * The formulas that the Markdown parser does not know, or could cut in pieces: `\(x\)`, `\[x\]`, and a `$$` block, whose
 * lines can look like a list. [takeOut] puts a short text in the place of each, and [split] and [restore] bring them back.
 *
 * [takeOut] also puts a pair of markers in front of brackets in a list item that the parser would take for a checkbox, though
 * text follows them, as in `- [x](y)`. [split] and [restore] drop the pair.
 *
 * @property marker the character around each of these texts, one that the document does not have, or null when nothing
 * was changed.
 * @property sourceLines for each line of the text with the replacements, which line it was before.
 */
internal class MarkdownFormulas private constructor(
    private val marker: Char?,
    private val formulas: List<MarkdownFormula>,
    private val sourceLines: List<Int> = emptyList(),
) {
    /** Which line of the text as it was written the line [index] is, or the first one of several. */
    fun sourceLine(index: Int): Int = if (marker == null) index else sourceLines[index]

    /** Calls [action] for each part of [text], with the text or with the formula in its place. */
    inline fun split(text: String, action: (part: String, formula: MarkdownFormula?) -> Unit) {
        var start = 0
        while (true) {
            val open = if (marker == null) -1 else text.indexOf(marker, start)
            val close = if (marker == null || open < 0) -1 else text.indexOf(marker, open + 1)
            if (close < 0) break
            val formula = formulas.getOrNull(text.substring(open + 1, close).toIntOrNull() ?: -1)
            if (formula == null && close > open + 1) break
            if (open > start) action(text.substring(start, open), null)
            if (formula != null) action("", formula)
            start = close + 1
        }
        if (start < text.length) action(text.substring(start), null)
    }

    /** The text as it was written. */
    fun restore(text: String): String {
        if (marker == null || marker !in text) return text
        return buildString { split(text) { part, formula -> append(formula?.source ?: part) } }
    }

    companion object {
        val None = MarkdownFormulas(marker = null, formulas = emptyList())

        /**
         * The [markdown] with a short text in place of each formula, and the formulas.
         *
         * @param readMath whether to take formulas out. Otherwise only the brackets that look like a checkbox are changed.
         */
        fun takeOut(markdown: String, readMath: Boolean = true): Pair<String, MarkdownFormulas> {
            val hasMath = readMath && ("\\(" in markdown || "\\[" in markdown || "$$" in markdown)
            if (!hasMath && CheckBoxes.none { it in markdown }) return markdown to None
            val used = markdown.filterTo(StringBuilder()) { it in PrivateCharacters }.toSet()
            val marker = PrivateCharacters.firstOrNull { it !in used } ?: return markdown to None
            val finder = FormulaFinder(markdown.split('\n'), marker, hasMath)
            val text = finder.takeOut()
            return if (text == markdown) markdown to None else text to MarkdownFormulas(marker, finder.formulas, finder.sourceLines)
        }

        // Unicode gives these characters no meaning.
        private val PrivateCharacters = '\uE000'..'\uF8FF'
    }
}

private val CheckBoxes = listOf("[ ]", "[x]", "[X]")

private class FormulaFinder(private val lines: List<String>, private val marker: Char, private val readMath: Boolean) {

    val formulas = mutableListOf<MarkdownFormula>()

    /** The line in [lines] that each line of the result starts with. */
    val sourceLines = mutableListOf<Int>()

    // Before which line there is no end for a formula that starts with the delimiter.
    private val noEndBefore = mutableMapOf<String, Int>()

    fun takeOut(): String {
        val result = ArrayList<String>(lines.size)
        var fence: MarkdownFence? = null
        var index = 0
        while (index < lines.size) {
            val line = lines[index]
            val openFence = fence
            if (openFence != null && !openFence.endsBefore(line)) {
                if (openFence.isClosedBy(line)) fence = null
                result += line
                sourceLines += index
                index++
                continue
            }
            fence = fenceOpenedBy(line)
            val end = if (fence == null && readMath) blockEnd(index) else -1
            if (end >= 0) {
                val block = takeOutBlock(index, end)
                result += block
                // An empty formula stays as it is, with all of its lines.
                if ('\n' in block) sourceLines += index..end else sourceLines += index
                index = end + 1
            } else {
                result += if (fence == null) markTextLikeCheckBox(if (readMath) takeOutInline(line) else line) else line
                sourceLines += index
                index++
            }
        }
        return result.joinToString("\n")
    }

    /**
     * The parser reads no list item at all when text follows the brackets of a checkbox without a space, as in
     * `- [x](y)`. With other characters in front of the brackets it does.
     */
    private fun markTextLikeCheckBox(line: String): String {
        val start = line.itemTextStart()
        if (start < 0 || CheckBoxes.none { line.startsWith(it, start) }) return line
        val next = line.getOrNull(start + CheckBoxLength)
        return if (next == null || next == ' ' || next == '\t') line else line.replaceRange(start, start, "$marker$marker")
    }

    /** Where the text of a list item starts on this line, behind all list and quote markers, or -1 without an item. */
    private fun String.itemTextStart(): Int {
        var hasItem = false
        var index = 0
        while (index < length) {
            val char = this[index]
            if (char == ' ' || char == '\t' || char == '>') {
                // Behind `- > ` the parser looks for no checkbox, and `[x]: y` is the address of a link there.
                if (char == '>') hasItem = false
                index++
                continue
            }
            var end = index
            if (char in "-*+") end++
            else {
                while (end < length && this[end] in '0'..'9') end++
                if (end == index || (getOrNull(end) != '.' && getOrNull(end) != ')')) break
                end++
            }
            if (getOrNull(end) != ' ' && getOrNull(end) != '\t') break
            hasItem = true
            index = end
        }
        return if (hasItem) index else -1
    }

    private fun String.withoutQuotes(depth: Int): String? {
        var index = 0
        repeat(depth) {
            while (getOrNull(index) == ' ') index++
            if (getOrNull(index) != '>') return null
            index++
        }
        return substring(if (depth > 0 && getOrNull(index) == ' ') index + 1 else index)
    }

    /** The last line of the formula on lines of its own that starts at the line [start], or -1. */
    private fun blockEnd(start: Int): Int {
        val line = lines[start]
        val contentStart = line.contentStart()
        val open = BlockDelimiters.keys.firstOrNull { line.startsWith(it, contentStart) } ?: return -1
        val close = BlockDelimiters.getValue(open)
        if (start < (noEndBefore[open] ?: 0)) return -1

        val firstLine = line.substring(contentStart + open.length)
        // The parser reads `$$x$$` on one line.
        if (firstLine.delimiterIndex(close) >= 0) return if (open != "$$" && firstLine.endsWithDelimiter(close)) start else -1

        val quotes = line.take(contentStart).count { it == '>' }
        var index = start + 1
        while (index < lines.size) {
            val text = lines[index].withoutQuotes(quotes)
            if (text.isNullOrBlank()) break
            if (text.delimiterIndex(close) >= 0) {
                if (text.endsWithDelimiter(close)) return index
                break
            }
            index++
        }
        noEndBefore[open] = index
        return -1
    }

    /** Whether the line ends with [delimiter], and has it nowhere else. */
    private fun String.endsWithDelimiter(delimiter: String): Boolean =
        trimEnd().let { it.endsWith(delimiter) && it.delimiterIndex(delimiter) == it.length - delimiter.length }

    private fun takeOutBlock(start: Int, end: Int): String {
        val line = lines[start]
        val contentStart = line.contentStart()
        val quotes = line.take(contentStart).count { it == '>' }
        val content = (start..end).joinToString("\n") { index ->
            if (index == start) line.substring(contentStart)
            else lines[index].withoutQuotes(quotes).orEmpty().let { text ->
                // The indentation of a list item is not part of the formula.
                text.drop(text.take(contentStart).takeWhile { it == ' ' }.length)
            }
        }
        val latex = content.trimEnd().drop(2).dropLast(2).trimFormula()
        if (latex.isEmpty()) return (start..end).joinToString("\n") { lines[it] }
        return line.take(contentStart) + replacement(
            MarkdownFormula(latex, isBlock = true, source = (start..end).joinToString("\n") { lines[it] }.substring(contentStart)),
        )
    }

    private fun takeOutInline(line: String): String {
        if ("\\(" !in line) return line
        return buildString {
            val unpairedBackticks = mutableSetOf<Int>()
            var hasEnd = true
            var index = 0
            while (index < line.length) {
                val char = line[index]
                val end = when {
                    char == '`' -> {
                        var end = index
                        while (end < line.length && line[end] == '`') end++
                        val length = end - index
                        val close = if (length in unpairedBackticks) -1 else line.backtickRunIndex(length, end)
                        if (close < 0) unpairedBackticks += length
                        if (close < 0) end else close + length
                    }
                    char == '\\' && line.getOrNull(index + 1) == '(' && hasEnd -> {
                        val close = inlineEnd(line, index + 2)
                        hasEnd = close >= 0
                        val latex = if (close < 0) "" else line.substring(index + 2, close).trim()
                        if (latex.isNotEmpty()) {
                            append(replacement(MarkdownFormula(latex, isBlock = false, source = line.substring(index, close + 2))))
                            index = close + 2
                            continue
                        }
                        index + 2
                    }
                    char == '\\' -> minOf(index + 2, line.length)
                    else -> index + 1
                }
                append(line, index, end)
                index = end
            }
        }
    }

    private fun replacement(formula: MarkdownFormula): String {
        formulas += formula
        return "$marker${formulas.lastIndex}$marker"
    }

    private companion object {
        const val CheckBoxLength = 3
    }
}

/** What opens a formula on lines of its own, and what closes it. */
internal val BlockDelimiters = mapOf("$$" to "$$", "\\[" to "\\]")

/** Where the text of the line starts, behind list and quote markers. */
internal fun String.contentStart(): Int {
    val start = listContentStart()
    return start + substring(start).indexOfFirst { it != ' ' && it != '\t' && it != '>' }.coerceAtLeast(0)
}

/** Where [delimiter] is first, or -1. The one in `\\]` starts with an escaped backslash. */
internal fun String.delimiterIndex(delimiter: String): Int {
    if (delimiter == "$$") return indexOf(delimiter)
    var index = indexOf('\\')
    while (index >= 0) {
        if (startsWith(delimiter, index)) return index
        index = indexOf('\\', index + 2)
    }
    return -1
}

/** Where the `\)` is that closes the formula whose text starts at [start] in [line], or -1 when there is none before [end]. */
internal fun inlineEnd(line: CharSequence, start: Int, end: Int = line.length): Int {
    var index = start
    while (index < end - 1) {
        if (line[index] == '\\') {
            if (line[index + 1] == ')') return index
            index++
        }
        index++
    }
    return -1
}

/** The next run of exactly [length] backticks, or -1. */
internal fun CharSequence.backtickRunIndex(length: Int, start: Int): Int {
    var index = indexOf('`', start)
    while (index >= 0) {
        var end = index
        while (end < this.length && this[end] == '`') end++
        if (end - index == length) return index
        index = indexOf('`', end)
    }
    return -1
}
