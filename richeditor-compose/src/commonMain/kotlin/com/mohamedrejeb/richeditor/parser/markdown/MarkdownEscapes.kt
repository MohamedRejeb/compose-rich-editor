package com.mohamedrejeb.richeditor.parser.markdown

import com.mohamedrejeb.ksoup.entities.KsoupEntities
import com.mohamedrejeb.richeditor.utils.InlineContentPlaceholder

/** The characters a backslash can escape in Markdown. */
private const val Punctuation = "!\"#$%&'()*+,-./:;<=>?@[\\]^_`{|}~"

private const val LongestEntityName = 32

/** Reads the escapes and entities in Markdown text: `\*` is `*` and `&amp;` is `&`. */
internal fun unescapeMarkdown(text: String): String {
    if ('\\' !in text && '&' !in text) return text

    return buildString(text.length) {
        var index = 0
        while (index < text.length) {
            val char = text[index]
            val next = text.getOrNull(index + 1)
            if (char == '\\' && next != null && next in Punctuation) {
                append(next)
                index += 2
                continue
            }
            val entity = if (char == '&') text.entityAt(index) else null
            if (entity != null) {
                append(KsoupEntities.decodeHtml(entity))
                index += entity.length
            } else {
                append(char)
                index++
            }
        }
    }
}

/** The address in a link: `<a b>` is `a b`. */
internal fun readMarkdownDestination(text: String): String =
    unescapeMarkdown(if (text.length > 1 && text.startsWith('<') && text.endsWith('>')) text.substring(1, text.length - 1) else text)

/** The entity that starts at [start], such as `&amp;` or `&#38;`, or null when there is none. */
private fun String.entityAt(start: Int): String? {
    var end = start + 1
    val last = minOf(length - 1, start + 1 + LongestEntityName)
    while (end <= last && (this[end].isAsciiLetterOrDigit() || (this[end] == '#' && end == start + 1))) end++
    if (end > last || this[end] != ';' || end < start + 3) return null

    val entity = substring(start, end + 1)
    if (entity[1] == '#') {
        val isHex = entity[2] == 'x' || entity[2] == 'X'
        val code = entity.substring(if (isHex) 3 else 2, entity.length - 1).toIntOrNull(if (isHex) 16 else 10) ?: return null
        // The decoder throws above the last character, and half of a pair is not a character.
        if (code !in 1..0x10FFFF || code in 0xD800..0xDFFF) return null
    }
    val decoded = KsoupEntities.decodeHtml(entity)
    // An unknown name can start with a known one: `&notit;` reads as `¬it;`.
    return entity.takeIf { decoded != entity && decoded.length <= 2 }
}

private fun Char.isAsciiLetterOrDigit(): Boolean =
    this in 'a'..'z' || this in 'A'..'Z' || this in '0'..'9'

/** Escapes what would end a link destination, or be read as something else in it. */
internal fun escapeMarkdownDestination(url: String): String {
    // The parser does not count all parentheses of a web address, so only one plain pair is safe.
    val escapeParentheses = ']' in url || url.count { it == '(' } > 1 || !hasPairedParentheses(url)
    return buildString(url.length) {
        url.forEachIndexed { index, char ->
            when {
                // The parser ends the address at `)` also with a backslash in front of it, and a code span or
                // formula that starts in the address goes before the link.
                char <= ' ' || char in "<>`$" || (escapeParentheses && (char == '(' || char == ')')) ||
                    // An image goes before the link around it.
                    (char == '[' && url.getOrNull(index - 1) == '!') ->
                    append("&#").append(char.code).append(';')
                // What comes after it can be written as an entity.
                char == '\\' && url.getOrNull(index + 1)?.let { it <= ' ' || it in Punctuation } != false -> append("\\\\")
                char == '&' && url.entityAt(index) != null -> append("\\&")
                else -> append(char)
            }
        }
    }
}

private fun hasPairedParentheses(text: String): Boolean {
    var depth = 0
    text.forEach { char ->
        if (char == '(') depth++
        if (char == ')') depth--
        if (depth < 0) return false
    }
    return depth == 0
}

/**
 * Escapes the text of one paragraph where Markdown would read it as syntax, and only there, so that
 * `2 * 3`, `snake_case` and `cp ~/a ~/b` stay readable.
 *
 * The text is given piece by piece, in order, because each span writes its own part of it.
 *
 * @param text the plain text of the whole paragraph.
 * @param isMath the paragraph is a line of a formula, which import takes as written.
 * @param isOneSpan no marker can stand inside the text.
 * @param isInHtmlBlock other apps read the paragraph as HTML, where a backslash does not escape a tag.
 * @param readsMath the reader knows formulas, so `$$x$$` as text is escaped too.
 * @param hasMathBelow a `$` or a formula in the paragraph could end a formula that starts here.
 * @param isBelowBreak a `<br>` is directly in front of the text, where a marker could close.
 * @param isAboveBreak a `<br>` directly follows the text, where a marker could open.
 * @property isInCell the text is in a cell of a table.
 * @property hasCodeAround code is in this paragraph, and a backtick in a formula could pair up with its first one.
 * @param hasTagEndBelow a `>` in the lines below could end a tag that starts in this paragraph.
 */
internal class MarkdownTextEscaper(
    private val text: String,
    isHeading: Boolean = false,
    isListItem: Boolean = false,
    private val isMath: Boolean = false,
    private val hasTagEndBelow: Boolean = false,
    val hasCodeAround: Boolean = false,
    val isInCell: Boolean = false,
    private val isInHtmlBlock: Boolean = false,
    isOneSpan: Boolean = true,
    private val readsMath: Boolean = false,
    private val hasMathBelow: Boolean = false,
    private val isBelowBreak: Boolean = false,
    private val isAboveBreak: Boolean = false,
) {
    /** The character that would start a block, such as the `#` in `# title`, or -1. */
    private val blockMarker = if (isHeading) headingQuoteIndex() else blockMarkerIndex(isListItem)

    /** The start of the run of `#` that would close the heading, or -1. */
    private val closingHeadingMarker = if (isHeading) closingHeadingMarkerIndex() else -1

    /** The last `$` that could end a formula, or -1. */
    private val lastMathEnd = run {
        var index = text.lastIndexOf('$')
        while (index > 0 && isOneSpan && text[index - 1] == ' ') index = text.lastIndexOf('$', index - 1)
        if (index > 0) index else -1
    }

    /** The last place where a tag could end. */
    private val lastTagEnd = if (hasTagEndBelow) text.length else text.lastIndexOf('>')

    // The word read last, and the last place in it where an address could end or that has to be
    // escaped. A long word is only searched once.
    private var wordEnd = 0
    private var lastUnsafe = -1

    // The last `@`, bracket and character that could need an escape in the word.
    private var lastAt = -1
    private var lastBracket = -1
    private var lastSpecial = -1

    // Where the host of the address read last ends, without and with its port. Also only searched once.
    private var hostEnd = 0
    private var portEnd = 0

    // What is known of the word that goes on behind a link, whose label is read by itself.
    private var wordBeforeLink = emptyList<Int>()

    // Where the link label ends that is read, or the paragraph.
    private var partEnd = text.length

    // HTML can hold a link in a link. Only the outer one is written around its label.
    private var linkDepth = 0
    private val isInLink get() = linkDepth > 0

    // Where the web address read last ends, which can be in a later piece.
    private var addressEnd = 0

    // The `:` or `.` that has to be escaped to break up an address, which can be in a later piece.
    private var addressBreak = -1

    /** How much of the text is written. */
    var position = 0
        private set

    /** Whether only the plain text up to here is [written], and a block could still start. */
    fun isPlainSoFar(written: CharSequence, start: Int = 0): Boolean =
        position <= blockMarker && written.length == position - start && text.startsWith(written.toString(), start)

    /** Whether spaces, or the end of a sentence, are around the text from [start] to [end]. */
    fun isWord(start: Int, end: Int): Boolean =
        text.getOrNull(start - 1)?.isWhitespace() != false && text.getOrNull(end)?.let { it.isWhitespace() || it in ".,;:!?" } != false

    /** Whether a letter, or another character that is no space and no punctuation, touches the text from [start] to [end]. */
    fun touchesLetter(start: Int, end: Int): Boolean {
        fun isLetter(char: Char?) = char != null && !char.isWhitespace() && char !in Punctuation
        return isLetter(text.getOrNull(start - 1)) || isLetter(text.getOrNull(end))
    }

    /** Passes over text that is written in another way. */
    fun skip(length: Int) {
        position += length
    }

    /**
     * Escapes the next [length] characters.
     *
     * @param isLineStart nothing is written in front of this piece on its line.
     * @param escapeBrackets the piece is a link label whose brackets do not pair up.
     * @param isFormatted the piece is inside markers, which move past the spaces at its edges.
     */
    fun escapeNext(length: Int, isLineStart: Boolean, escapeBrackets: Boolean = false, isFormatted: Boolean = false): String {
        val start = position
        val end = start + length
        position = end
        if (isMath) return text.substring(start, end)

        // The spaces at the edges of formatted text move out of its markers.
        val markerStart = if (isFormatted) (start until end).firstOrNull { !text[it].isWhitespace() } ?: end else -1
        val markerEnd = if (isFormatted) ((start until end).lastOrNull { !text[it].isWhitespace() } ?: start) + 1 else Int.MAX_VALUE

        val looseBrackets = if (isFormatted) looseBrackets(start, end) else emptySet()

        return buildString(length) {
            var index = start
            // The address from the piece before goes on.
            if (addressEnd > start && !escapeBrackets) {
                index = minOf(addressEnd, end)
                append(text, start, index)
            }
            while (index < end) {
                if (index == addressBreak) {
                    append('\\').append(text[index++])
                    continue
                }
                // The parser opens no formula next to a marker or a bracket.
                val mathEnd = if (isFormatted || isInLink || readsMath) index else blockMathEnd(index, end)
                if (mathEnd > index) {
                    append(text, index, mathEnd)
                    index = mathEnd
                    continue
                }

                val address = addressAt(index, start, escapeBrackets)
                if (address != null && address.isBrokenUp) {
                    // `https\://` and `www\.` start no address, so that the escapes in it are read.
                    val markEnd = text.indexOfAny(charArrayOf(':', '.'), index)
                    append(text, index, minOf(markEnd, end))
                    addressBreak = markEnd
                    index = minOf(markEnd, end)
                    continue
                }
                if (address != null) {
                    addressEnd = address.end
                    val addressEndHere = minOf(address.end, end)
                    append(text, index, addressEndHere)
                    index = addressEndHere
                    continue
                }

                val char = text[index]
                var runEnd = index + 1
                if (char == '*' || char == '_' || char == '~')
                    while (runEnd < end && text[runEnd] == char) runEnd++

                val isEscaped = when (char) {
                    '`' -> true
                    '*', '_', '~' -> (char == '~' && index == blockMarker) || isFormatting(index, runEnd, start, end, markerStart, markerEnd)
                    '\\' -> index + 1 >= end || text[index + 1] in Punctuation || index + 1 >= markerEnd
                    '&' -> text.entityAt(index) != null
                    '<' -> text.getOrNull(index + 1)?.let { it.isAsciiLetterOrDigit() || it in "/!?" || it == InlineContentPlaceholder[0] } == true
                    // A link can follow this piece, and `![` starts an image.
                    '!' -> index + 1 < text.length && (index + 1 == end || text[index + 1] == '[')
                    '$' -> if (readsMath) index < lastMathEnd || hasMathBelow else hasMathBelow || index < lastMathEnd && (text[index + 1] != ' ' || index + 1 >= markerEnd)
                    '[' -> escapeBrackets || index in looseBrackets
                    ']' -> escapeBrackets || index in looseBrackets || text.getOrNull(index + 1) == '('
                    else -> false
                }
                // The parser does not close formatting behind the same character, also when that is escaped.
                val isAtMarker = (char == '*' || char == '~') && runEnd >= markerEnd
                for (i in index until runEnd) {
                    if (isAtMarker && i == runEnd - 1) {
                        append("&#").append(char.code).append(';')
                        continue
                    }
                    if (char == '<' && isEscaped && isInHtmlBlock) {
                        append("&lt;")
                        continue
                    }
                    if (isEscaped || (i == blockMarker && isLineStart) || i == closingHeadingMarker) append('\\')
                    append(text[i])
                }
                index = runEnd
            }
        }
    }

    /** The brackets from [start] to [end] without their other half. The parser pairs them before the markers around them. */
    private fun looseBrackets(start: Int, end: Int): Set<Int> {
        val loose = mutableSetOf<Int>()
        val open = mutableListOf<Int>()
        for (index in start until end) {
            if (text[index] == '[') open += index
            // The one in front of a `(` is escaped.
            if (text[index] == ']' && (text.getOrNull(index + 1) == '(' || open.removeLastOrNull() == null)) loose += index
        }
        return loose + open
    }

    /** Whether the run of `*`, `_` or `~` could open or close formatting. */
    private fun isFormatting(runStart: Int, runEnd: Int, start: Int, end: Int, markerStart: Int, markerEnd: Int): Boolean {
        val marker = text[runStart]
        // A single `~` can only end formatting around it, or join the `~~` next to it.
        if (marker == '~' && runEnd - runStart == 1)
            return markerStart >= 0 || (runStart == start && start > 0) || (runEnd == end && end < text.length)

        // Other markers can stand at the edges of a piece, so only the edges of the paragraph are safe.
        val before = when {
            runStart <= markerStart -> '*'
            runStart > start -> text[runStart - 1]
            else -> if (runStart == 0 && !isBelowBreak) ' ' else '*'
        }
        val after = when {
            runEnd >= markerEnd -> '*'
            runEnd < end -> text[runEnd]
            else -> if (runEnd == text.length && !isAboveBreak) ' ' else '*'
        }
        return when {
            before.isWhitespace() && after.isWhitespace() -> false
            marker == '_' -> !before.isLetterOrDigit() || !after.isLetterOrDigit()
            else -> true
        }
    }

    /** @property isBrokenUp the address needs an escape in it, but escapes are not read there. */
    private class Address(val end: Int, val isBrokenUp: Boolean)

    /** The web address the parser finds at [index], or null. It only finds one in lowercase. */
    private fun addressAt(index: Int, start: Int, escapeBrackets: Boolean): Address? {
        if (text[index] !in "hfw") return null
        if (index > start && text[index - 1].isLetterOrDigit()) return null
        val urlStart = UrlStarts.firstOrNull { text.startsWith(it, index) } ?: return null
        readWord(index)

        val hostStart = index + urlStart.length
        readHost(hostStart)
        val hasPath = hostEnd > hostStart && portEnd < wordEnd && text[portEnd] == '/'
        // What stands in front of an `@` can be a user name with any of these characters.
        if (!hasPath && lastAt > index) return Address(wordEnd, isBrokenUp = lastSpecial > index || text.getOrNull(wordEnd) == '<')
        if (hostEnd <= hostStart) return null
        // `https://x.y*a*`: only an address with a path goes on to the end of the word.
        if (!hasPath) return Address(portEnd, isBrokenUp = false)

        // Behind a `_` or `]` the parser finds an address only sometimes.
        val isBrokenUp = lastUnsafe > index || (escapeBrackets && lastBracket > index) || (lastSpecial > index && index > 0 && text[index - 1] in "_]") ||
            text.getOrNull(wordEnd) == '<'
        return Address(wordEnd, isBrokenUp)
    }

    /** The next [length] characters are the label of a link, where an address ends. */
    fun startLink(length: Int) {
        if (linkDepth++ > 0) return
        wordBeforeLink = listOf(wordEnd, lastUnsafe, hostEnd, portEnd, lastAt, lastBracket, lastSpecial)
        startPart(end = position + length)
    }

    fun endLink() {
        if (--linkDepth > 0) return
        startPart(end = text.length)
        if (wordBeforeLink[0] <= position) return
        wordEnd = wordBeforeLink[0]
        lastUnsafe = wordBeforeLink[1]
        hostEnd = wordBeforeLink[2]
        portEnd = wordBeforeLink[3]
        lastAt = wordBeforeLink[4]
        lastBracket = wordBeforeLink[5]
        lastSpecial = wordBeforeLink[6]
    }

    private fun startPart(end: Int) {
        partEnd = end
        wordEnd = position
        addressEnd = position
        hostEnd = position
        portEnd = position
    }

    private fun readHost(start: Int) {
        if (start < hostEnd) return
        hostEnd = start
        // Each part between two dots starts and ends with a letter or a digit.
        var partStart = start
        while (partStart < wordEnd && text[partStart].isLetterOrDigit()) {
            var runEnd = partStart
            while (runEnd < wordEnd && (text[runEnd].isLetterOrDigit() || text[runEnd] in "-_")) runEnd++
            hostEnd = runEnd
            while (text[hostEnd - 1] in "-_") hostEnd--
            if (hostEnd < runEnd || runEnd >= wordEnd || text[runEnd] != '.') break
            partStart = runEnd + 1
        }
        portEnd = hostEnd
        if (hostEnd >= wordEnd || text[hostEnd] != ':') return
        var end = hostEnd + 1
        while (end < wordEnd && text[end] in '0'..'9') end++
        if (end > hostEnd + 1) portEnd = end
    }

    private fun readWord(index: Int) {
        if (index < wordEnd) return
        wordEnd = index
        lastUnsafe = -1
        lastAt = -1
        lastBracket = -1
        lastSpecial = -1
        var lastAddressEnd = -1
        var openParentheses = 0
        while (wordEnd < partEnd && !text[wordEnd].isWhitespace() && text[wordEnd] != '<') {
            if (text[wordEnd] == '@') lastAt = wordEnd
            if (text[wordEnd] in "[]") lastBracket = wordEnd
            if (text[wordEnd] in "*_~`$[]\\&!") lastSpecial = wordEnd
            if (text[wordEnd] == '(') openParentheses++
            if (text[wordEnd] == ')' && --openParentheses == -1) findMarkersAtAddressEnd(index, wordEnd)
            when (text[wordEnd]) {
                '`', '\\' -> lastUnsafe = wordEnd
                ']' -> if (text.getOrNull(wordEnd + 1) == '(') lastUnsafe = wordEnd
                '&' -> if (text.entityAt(wordEnd) != null) lastUnsafe = wordEnd
                // An address ends at a parenthesis that it does not open, and at a bracket.
                ')', '[' -> lastAddressEnd = wordEnd
                '*', '_', '~', '$' -> if (lastAddressEnd >= 0) lastUnsafe = wordEnd
            }
            wordEnd++
        }
        // Behind a `]` the parser takes a space into the address, and the next word with it.
        if (wordEnd > index && text[wordEnd - 1] == ']') lastUnsafe = wordEnd - 1
        findMarkersAtAddressEnd(index, wordEnd)
    }

    /** The parser leaves these characters at the [end] of an address out of it, where they could be markers. */
    private fun findMarkersAtAddressEnd(start: Int, end: Int) {
        var last = end - 1
        while (last > start && text[last] in "*_~!?.,:;\"']") {
            if (text[last] in "*_~") lastUnsafe = maxOf(lastUnsafe, last)
            last--
        }
    }

    /** Where the formula `$$x$$` that starts at [index] ends, or [index]. Import takes it as written. */
    private fun blockMathEnd(index: Int, end: Int): Int {
        if (index >= lastMathEnd || !text.startsWith("$$", index) || text.getOrNull(index + 2) == '$') return index
        // The parser only opens a formula at the start of a word.
        if (index > 0 && !text[index - 1].isWhitespace()) return index
        val close = text.indexOf("$$", index + 2)
        if (close < 0 || close + 2 > end || text[close - 1] == '\\') return index
        // And only ends it at the end of a word.
        if (text.getOrNull(close + 2)?.let { it == '$' || it.isLetterOrDigit() } == true) return index
        return if (isFormulaText(index + 2, close)) close + 2 else index
    }

    /** Whether the text can be a line inside a formula, and cannot end it or be read as something else in it. */
    fun canBeInFormula(): Boolean = blockMarker < 0 && isFormulaText(0, text.length)

    /**
     * Whether the parser takes the text from [from] to [to], between two `$$`, as a formula. Code spans, tags
     * and addresses go before it, and could end it early or turn a part of it into a link.
     */
    private fun isFormulaText(from: Int, to: Int): Boolean {
        val part = text.substring(from, to)
        if (part.any { it == '`' || it == '$' } || "](" in part) return false
        if (part.contains("://") || part.contains("www.", ignoreCase = true)) return false
        return (from until minOf(to, lastTagEnd)).none {
            text[it] == '<' && text.getOrNull(it + 1)?.let { next -> next.isAsciiLetterOrDigit() || next in "/!?" } == true
        }
    }

    /** The parser drops a `>` at the start of a heading. */
    private fun headingQuoteIndex(): Int = text.indexOfFirst { it != ' ' && it != '\t' }.takeIf { it >= 0 && text[it] == '>' } ?: -1

    private fun blockMarkerIndex(isListItem: Boolean): Int {
        val start = text.indexOfFirst { it != ' ' && it != '\t' }
        if (start < 0) return -1

        fun endsAt(index: Int) = text.getOrNull(index)?.isWhitespace() != false
        fun runEnd(isInRun: (Char) -> Boolean): Int {
            var end = start
            while (end < text.length && isInRun(text[end])) end++
            return end
        }

        // The line below the header of a table, such as `-|-`.
        if ((start until text.length).all { text[it] in "-|: " } && '-' in text) return start

        val char = text[start]
        val isBlock = when (char) {
            '>' -> true
            '#' -> runEnd { it == '#' }.let { it - start <= 6 && endsAt(it) }
            // The parser also reads `-[ ]` as a list item.
            '-', '+', '*' -> endsAt(start + 1) || text[start + 1] == '[' || isRule(start)
            // The label of a link definition can start on the line above.
            ']' -> text.getOrNull(start + 1) == ':'
            '=', '_' -> isRule(start)
            '~' -> runEnd { it == '~' } - start >= 3
            '[' -> {
                val close = text.indexOf(']', start)
                // Without its end, the label of a link definition can go on in the line below.
                close < 0 || (
                    text.getOrNull(close + 1) == ':' ||
                        (isListItem && close == start + 2 && text[start + 1] in " xX")
                    )
            }
            in '0'..'9' -> {
                val end = runEnd { it in '0'..'9' }
                // The parser also reads `1.[ ]` as a list item.
                val isNumber = end - start <= 9 && (text.getOrNull(end) == '.' || text.getOrNull(end) == ')') &&
                    (endsAt(end + 1) || text.getOrNull(end + 1) == '[')
                // The digit cannot be escaped, the character after it can.
                return if (isNumber) end else -1
            }
            else -> false
        }
        return if (isBlock) start else -1
    }

    /** Whether the text is only a line, such as `---` or `* * *`. */
    private fun isRule(start: Int): Boolean =
        (start until text.length).all { text[it] == text[start] || text[it].isWhitespace() }

    private fun closingHeadingMarkerIndex(): Int {
        val end = text.trimEnd().length
        var start = end
        while (start > 0 && text[start - 1] == '#') start--
        return if (start < end && (start == 0 || text[start - 1].isWhitespace())) start else -1
    }

    private companion object {
        val UrlStarts = listOf("http://", "https://", "ftp://", "file://", "www.")
    }
}

/** Whether the brackets in a link label have to be escaped for the label to end where it should. */
internal fun hasUnsafeBrackets(label: String): Boolean {
    var depth = 0
    label.forEachIndexed { index, char ->
        if (char == '[') depth++
        if (char == ']') depth--
        if (depth < 0 || (char == ']' && label.getOrNull(index + 1) == '(')) return true
    }
    return depth != 0
}

/** Escapes a whole link label, such as the alt text of an image. A `>` in it cannot end a tag in front of it. */
internal fun escapeMarkdownLabel(label: String): String {
    val line = label.replace('\n', ' ').replace('\r', ' ')
    return MarkdownTextEscaper(line).apply { startLink(line.length) }.escapeNext(
        length = line.length,
        isLineStart = false,
        escapeBrackets = hasUnsafeBrackets(line),
    ).replace(">", "&gt;")
}
