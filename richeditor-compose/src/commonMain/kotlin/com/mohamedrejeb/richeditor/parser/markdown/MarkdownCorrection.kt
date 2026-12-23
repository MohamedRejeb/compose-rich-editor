package com.mohamedrejeb.richeditor.parser.markdown

import androidx.compose.ui.util.fastForEach
import androidx.compose.ui.util.fastForEachIndexed
import com.mohamedrejeb.richeditor.parser.utils.MaxSpanDepth
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.MarkdownTokenTypes
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.flavours.gfm.GFMElementTypes
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.flavours.gfm.GFMTokenTypes
import org.intellij.markdown.parser.MarkdownParser

/** A Markdown [text] and the [tree] it parses to. */
internal class MarkdownDocument(val text: String, val tree: ASTNode)

private fun parseMarkdown(text: String): MarkdownDocument =
    MarkdownDocument(text, MarkdownParser(GFMFlavourDescriptor()).buildMarkdownTreeFromString(text))

/**
 * Parses Markdown as people write it, which is more lenient than CommonMark: list items may be
 * indented by two spaces below a number, and `**bold **text` is bold.
 */
internal fun parseLenientMarkdown(
    text: String,
    start: ListIndentation = ListIndentation.Start,
    onLine: (ListIndentation?) -> Unit = {},
): MarkdownDocument = moveSpacesOutOfMarkers(parseMarkdown(widenListIndentation(text, start, onLine)))

/** The text [parseLenientMarkdown] reads. */
internal fun correctMarkdownText(text: String): String = parseLenientMarkdown(text).text

/**
 * Moves the spaces at the inner edges of formatted text out of its markers: `**bold **text` becomes
 * `**bold** text`, and `text** bold**` becomes `text **bold**`.
 *
 * It works on the parsed text, so it only pairs markers the parser left unpaired, and never reads
 * code, link destinations, HTML or math.
 */
private fun moveSpacesOutOfMarkers(document: MarkdownDocument): MarkdownDocument {
    val chars = document.text.toCharArray()
    correctInlineText(document.tree, chars)
    val corrected = chars.concatToString()
    return if (corrected == document.text) document else parseMarkdown(corrected)
}

/** The elements that hold inline text of their own. */
private val inlineTextElements = setOf(
    MarkdownElementTypes.PARAGRAPH,
    MarkdownTokenTypes.ATX_CONTENT,
    MarkdownTokenTypes.SETEXT_CONTENT,
    MarkdownElementTypes.LINK_TEXT,
    MarkdownElementTypes.LINK_LABEL,
    GFMTokenTypes.CELL,
)

/** Elements whose text is not read as formatting. */
private val literalElements = setOf(
    MarkdownElementTypes.CODE_FENCE,
    MarkdownElementTypes.CODE_BLOCK,
    MarkdownElementTypes.HTML_BLOCK,
    MarkdownElementTypes.IMAGE,
    MarkdownElementTypes.LINK_DEFINITION,
)

private fun correctInlineText(tree: ASTNode, chars: CharArray) {
    // Not recursive: quotes and lists can nest as deep as the text is long.
    val nodes = mutableListOf(tree)
    while (nodes.isNotEmpty()) {
        val node = nodes.removeAt(nodes.lastIndex)
        if (node.type in literalElements) continue
        if (node.type in inlineTextElements) MarkerCorrector(chars).correct(node)
        node.children.fastForEach { if (it.children.isNotEmpty()) nodes += it }
    }
}

/** The number of markers on each side of an element the parser paired, or 0 for other elements. */
private fun ASTNode.markerLength(): Int =
    when (type) {
        MarkdownElementTypes.EMPH -> 1
        MarkdownElementTypes.STRONG -> 2
        GFMElementTypes.STRIKETHROUGH -> if (hasSingleTildes()) 0 else 2
        else -> 0
    }

/**
 * Whether a strikethrough element has one tilde on a side. The parser makes one of `b` in `~~b~` but
 * not in `~b~`. One tilde is always text here.
 */
internal fun ASTNode.hasSingleTildes(): Boolean =
    type == GFMElementTypes.STRIKETHROUGH &&
        (children.size < 4 || children[1].type != GFMTokenTypes.TILDE ||
            children[children.size - 2].type != GFMTokenTypes.TILDE)

/** Moves the spaces out of the markers in one inline text, in place: the length never changes. */
private class MarkerCorrector(private val chars: CharArray) {

    /**
     * @property start where the marker is.
     * @property isPaired the parser found its closing marker, so no other one closes it.
     * @property isRefused CommonMark does not open here, so the marker only waits for its other half.
     * @property spaces how many spaces are between the marker and its text.
     */
    private class OpenMarker(
        val marker: Char,
        val length: Int,
        val start: Int,
        val isPaired: Boolean = false,
        val isRefused: Boolean = false,
        val spaces: Int = 0,
    )

    private val openMarkers = mutableListOf<OpenMarker>()

    // How many elements are open around the text.
    private var depth = 0

    // The spaces read last, while only markers follow them. Closing markers go in front of them.
    private var spacesStart = 0
    private var spacesEnd = 0
    private var hasClosedSinceSpaces = false

    // Where something other than spaces and markers was read last.
    private var lastText = -1

    // Spaces at the start of a line are indentation.
    private var isLineStart = true

    // The unpaired markers read last.
    private var runStart = -1
    private var runEnd = -1

    // Where the last marker of each kind is that the parser left unpaired.
    private val lastUnpairedMarkers = mutableMapOf<Char, Int>()

    // Whether an HTML tag that ends the text, `</u>` or `<br>`, follows the run.
    private var isBeforeEndingTag = false

    // Where the inline text ends: in front of the `]` of a link label.
    private var textEnd = 0

    fun correct(node: ASTNode) {
        textEnd = node.children.lastOrNull { it.type == MarkdownTokenTypes.RBRACKET }
            ?.takeIf { node.type == MarkdownElementTypes.LINK_TEXT }?.startOffset ?: node.endOffset
        node.children.fastForEach {
            if (it.type == MarkdownTokenTypes.EMPH || it.type == GFMTokenTypes.TILDE) {
                lastUnpairedMarkers[chars[it.startOffset]] = it.startOffset
            }
        }
        readChildren(node, from = 0, to = node.children.size)
        endRun()
    }

    private fun readChildren(node: ASTNode, from: Int, to: Int) {
        for (index in from until to) {
            val child = node.children[index]
            val markers = child.markerLength()
            when {
                markers > 0 && child.children.size >= markers * 2 && depth < MaxSpanDepth ->
                    if (isBetweenPaddedPhrases(child, markers)) readUnpaired(child, markers) else readPaired(child, markers)
                child.hasSingleTildes() && depth < MaxSpanDepth -> {
                    depth++
                    readChildren(child, from = 0, to = child.children.size)
                    depth--
                }
                child.type == MarkdownTokenTypes.EMPH || child.type == GFMTokenTypes.TILDE ||
                    child.type == MarkdownTokenTypes.TEXT || child.type == MarkdownTokenTypes.WHITE_SPACE ->
                    readText(child.startOffset, child.endOffset)
                else -> {
                    isBeforeEndingTag = child.type == MarkdownTokenTypes.HTML_TAG && endsText(child.startOffset)
                    endRun()
                    isBeforeEndingTag = false
                    onText()
                    lastText = child.startOffset
                    isLineStart = child.type == MarkdownTokenTypes.EOL || child.type == MarkdownTokenTypes.BLOCK_QUOTE
                }
            }
        }
    }

    private fun readPaired(node: ASTNode, length: Int) {
        endRun()
        openMarkers += OpenMarker(chars[node.startOffset], length, node.startOffset, isPaired = true)
        onText()
        depth++
        readChildren(node, from = length, to = node.children.size - length)
        depth--
        endRun()
        while (!openMarkers.removeAt(openMarkers.lastIndex).isPaired) Unit
        moveInFrontOfSpaces(node.endOffset - length, length)
    }

    /**
     * Whether the parser paired the wrong markers: in `a** b **c** d **e`, the ones around `c` close
     * one phrase and open the next. Formatting inside the same formatting has no meaning otherwise.
     */
    private fun isBetweenPaddedPhrases(node: ASTNode, length: Int): Boolean {
        val marker = chars[node.startOffset]
        if (length == 1 || marker == '_') return false
        val holdsPhraseEnds = node.children.any {
            it.type == node.type && chars[it.startOffset] == marker && it.markerLength() == length && it.isPadded()
        }
        if (holdsPhraseEnds) return true
        val open = openMarkers.lastOrNull { !it.isRefused } ?: return false
        return node.isPadded() && !open.isPaired && open.marker == marker && open.length == length &&
            (lastUnpairedMarkers[marker] ?: -1) >= node.endOffset
    }

    private fun ASTNode.isPadded(): Boolean =
        chars.getOrNull(startOffset - 1) == ' ' && chars.getOrNull(endOffset) == ' '

    private fun readUnpaired(node: ASTNode, length: Int) {
        endRun()
        val marker = chars[node.startOffset]
        lastUnpairedMarkers[marker] = maxOf(lastUnpairedMarkers[marker] ?: -1, node.endOffset - length)
        runStart = node.startOffset
        runEnd = runStart + length
        endRun()
        depth++
        readChildren(node, from = length, to = node.children.size - length)
        depth--
        endRun()
        runStart = node.endOffset - length
        runEnd = node.endOffset
        endRun()
    }

    private fun readText(start: Int, end: Int) {
        var offset = start
        while (offset < end) {
            val char = chars[offset]
            when {
                char == '*' || char == '~' ->
                    if (runEnd == offset && chars[runStart] == char) {
                        runEnd++
                    } else {
                        endRun()
                        runStart = offset
                        runEnd = offset + 1
                    }
                char == ' ' -> {
                    endRun()
                    if (!isLineStart) {
                        if (spacesEnd != offset) spacesStart = offset
                        spacesEnd = offset + 1
                        hasClosedSinceSpaces = false
                    }
                }
                else -> {
                    endRun()
                    onText()
                    lastText = offset
                    if (char == '\\') offset++
                }
            }
            offset++
        }
    }

    private fun onText() {
        spacesStart = 0
        spacesEnd = 0
        hasClosedSinceSpaces = false
        isLineStart = false
    }

    private fun endRun() {
        val start = runStart
        val end = runEnd
        if (start < 0) return
        runStart = -1
        runEnd = -1

        // One tilde is text here: `cp ~/a ~/b`.
        if (chars[start] == '~' && (end - start) % 2 != 0) return onText()

        val opening = closeMarkers(start, end)
        if (opening < end && !openMarker(opening, end)) onText()
        isLineStart = false
    }

    /** Closes the open markers the run matches, innermost first, and returns where the rest of it starts. */
    private fun closeMarkers(start: Int, end: Int): Int {
        var offset = start
        while (offset < end) {
            val index = closedMarkerIndex(offset, end)
            if (index < 0) break
            val closed = openMarkers[index]
            // The markers opened inside the pair stay text.
            while (openMarkers.size > index) openMarkers.removeAt(openMarkers.lastIndex)
            if (closed.spaces > 0) swap(closed.start, closed.start + closed.length, closed.start + closed.length + closed.spaces)
            moveInFrontOfSpaces(offset, closed.length)
            hasClosedSinceSpaces = true
            offset += closed.length
        }
        return offset
    }

    private fun closedMarkerIndex(start: Int, end: Int): Int {
        // Only the innermost marker closes: in `**kwargs, *args, **more` nothing does.
        val index = openMarkers.indexOfLast { !it.isRefused }
        val open = openMarkers.getOrNull(index) ?: return -1
        if (open.isPaired || open.marker != chars[start] || open.length > end - start) return -1
        // The parser pairs a closing marker that touches the text, unless the opening one does not.
        if (spacesEnd == 0 && open.spaces == 0) return -1
        // There is no text between them: `4*** **** **** 12`.
        if (lastText < open.start) return -1
        if (open.length == 1) {
            // Two markers never close one: `*a **b` has no pair.
            if (end - start == 2) return -1
            // `*args and *more`, `*.txt *.md`: a single asterisk that touches the next text opens.
            if (!hasClosedSinceSpaces && isTextAt(start + 1)) return -1
        }
        return index
    }

    /** Whether text starts at [offset], and not a space, a marker or the end. */
    private fun isTextAt(offset: Int): Boolean {
        if (offset >= textEnd || isBeforeEndingTag) return false
        val char = chars[offset]
        // One tilde is text: `rm *.bak *~`.
        if (char == '~') return chars.getOrNull(offset + 1) != '~'
        return !char.isWhitespace() && char != '*'
    }

    /** Whether the HTML tag at [offset] ends the text in front of it. */
    private fun endsText(offset: Int): Boolean =
        chars.getOrNull(offset + 1) == '/' ||
            (chars.getOrNull(offset + 1)?.lowercaseChar() == 'b' && chars.getOrNull(offset + 2)?.lowercaseChar() == 'r')

    /** Opens the markers from [start] to [end] when they can format what follows. */
    private fun openMarker(start: Int, end: Int): Boolean {
        val length = end - start
        val next = chars.getOrNull(end)
        if (length > (if (chars[start] == '~') 2 else LongestMarker) || next == null) return false
        val isAfterText = spacesEnd == 0 && chars.getOrNull(start - 1)?.isWhitespace() == false

        // Only the last open marker of a kind can be closed.
        val sameMarker = openMarkers.indexOfLast { it.isPaired || (it.marker == chars[start] && it.length == length) }
        val previous = openMarkers.getOrNull(sameMarker)?.takeIf { !it.isPaired }
        if (previous != null) {
            openMarkers.removeAt(sameMarker)
            // `**Name:**John` and `f**(x)** and`: this is the other half of a marker that CommonMark
            // does not pair up next to punctuation. Both stay text, and this one opens nothing.
            val isOtherHalf = previous.isRefused || (previous.spaces == 0 && chars[start - 1].endsText())
            if (isAfterText && isOtherHalf) return false
        }

        var spaces = 0
        var isRefused = false
        if (next == ' ') {
            // `text** bold**`: only a marker that touches the text before it, and not a single one,
            // because `5* and 6*` are footnotes.
            if (!isAfterText || length == 1) return false
            while (chars.getOrNull(end + spaces) == ' ') spaces++
            if (chars.getOrNull(end + spaces)?.isWhitespace() != false) return false
        } else if (next.isWhitespace()) {
            return false
        } else {
            // `a**(b`
            isRefused = isAfterText && next.isPunctuation() && !chars[start - 1].isPunctuation()
        }

        openMarkers += OpenMarker(chars[start], length, start, isRefused = isRefused, spaces = spaces)
        onText()
        return true
    }

    /** Whether formatted text can end with this punctuation. A bracket that opens starts a new text. */
    private fun Char.endsText(): Boolean = isPunctuation() && this !in "([{<"

    // Half of an emoji is not punctuation.
    private fun Char.isPunctuation(): Boolean = !isLetterOrDigit() && !isWhitespace() && !isSurrogate()

    private fun moveInFrontOfSpaces(start: Int, length: Int) {
        if (spacesEnd == 0) return
        swap(spacesStart, spacesEnd, start + length)
        spacesStart += length
        spacesEnd += length
    }

    /** Swaps the characters from [start] to [middle] with the ones from [middle] to [end]. */
    private fun swap(start: Int, middle: Int, end: Int) {
        val moved = chars.copyOfRange(middle, end)
        chars.copyInto(chars, start + end - middle, start, middle)
        moved.copyInto(chars, start)
    }
}

private const val LongestMarker = 3

/**
 * What [widenListIndentation] knows from the lines above a line.
 *
 * @property isFirstLine there are none, or a code block ended right above.
 * @property isIndentFound a line above was indented.
 * @property isTwoSpaceIndent the lists are nested by two spaces.
 * @property isAssumed no list said so yet, see [isListIndentation].
 */
internal data class ListIndentation(
    val isFirstLine: Boolean,
    val isIndentFound: Boolean,
    val isTwoSpaceIndent: Boolean,
    val isAssumed: Boolean = false,
) {
    companion object {
        val Start = ListIndentation(isFirstLine = true, isIndentFound = false, isTwoSpaceIndent = false)
    }
}

/**
 * Whether lists are nested by two spaces according to this line, or null when it does not say. Text indented by two
 * spaces is treated like such a list until the first line that says something, and always when a code block comes first.
 */
private fun String.isListIndentation(): Boolean? {
    val fence = fenceOpenedBy(this)
    if (fence != null && !fence.isAfterListMarker) return true
    val indent = indexOfFirst { it != ' ' }
    return if (indent >= 2 && listContentStart() > 0) indent == 2 else null
}

/** Whether [text] says that what [ListIndentation.isAssumed] in the lines above it is wrong. */
internal fun isListIndentationWrong(text: String): Boolean =
    text.lineSequence().firstNotNullOfOrNull { it.isListIndentation() } == false

/**
 * Doubles the indentation of lists that are nested by two spaces, so that an item also nests below
 * a number, where CommonMark asks for three. Fenced code is left as written, except that a fence on
 * the line of a list marker moves together with that line.
 *
 * @param start what is known from the text above, when [text] is the end of a longer one.
 * @param onLine is called in front of each line with what the lines above it say. It is null where the lines above cannot
 * be read on their own: inside of a code block, and up to the line that decided how one above it is read.
 */
internal fun widenListIndentation(
    text: String,
    start: ListIndentation = ListIndentation.Start,
    onLine: (ListIndentation?) -> Unit = {},
): String {
    val lines = text.split('\n')
    val widened = ArrayList<String>(lines.size)

    // The first line of a list that is indented decides whether the list is nested by two spaces.
    var state = start
    // The lines up to this one are read together.
    var decidingLine = -1

    /** The state behind the first indented line, at [start], when it is indented by two spaces. */
    fun stateBehindTwoSpaces(start: Int): ListIndentation {
        for (index in start until lines.size) {
            val isTwoSpaceIndent = lines[index].isListIndentation() ?: continue
            if (!isTwoSpaceIndent) decidingLine = index
            // More text can still come on the last line, and then it can say nothing.
            val isAssumed = isTwoSpaceIndent && index == lines.lastIndex
            return ListIndentation(isFirstLine = false, isIndentFound = true, isTwoSpaceIndent, isAssumed)
        }
        return ListIndentation(isFirstLine = false, isIndentFound = true, isTwoSpaceIndent = true, isAssumed = true)
    }

    fun addedIndent(line: String, index: Int): Int {
        val indent = line.indexOfFirst { it != ' ' }
        return when {
            state.isFirstLine || indent < 0 -> 0
            state.isIndentFound -> if (state.isTwoSpaceIndent && indent >= 2) indent else 0
            else -> {
                // `  text` above a list says nothing about the list.
                state = if (indent == 2) stateBehindTwoSpaces(index) else state.copy(isIndentFound = indent > 2)
                if (state.isTwoSpaceIndent) indent else 0
            }
        }
    }

    var openFence: MarkdownFence? = null
    // The code of a fence that opens on the line of a list marker moves together with that line.
    var codeIndent = 0

    lines.fastForEachIndexed { index, line ->
        val opened = openFence
        onLine(state.takeIf { opened == null && index > decidingLine })
        if (state.isAssumed && index < lines.lastIndex && line.isListIndentation() == true) state = state.copy(isAssumed = false)
        if (opened != null && !opened.endsBefore(line)) {
            // Never more than the line has, so that the text at most doubles.
            widened += " ".repeat(minOf(codeIndent, line.indexOfFirst { it != ' ' }.coerceAtLeast(0))) + line
            if (opened.isClosedBy(line)) {
                openFence = null
                if (!opened.isAfterListMarker) state = ListIndentation.Start
            }
            return@fastForEachIndexed
        }

        val fence = fenceOpenedBy(line)
        openFence = fence
        val added = if (fence != null && !fence.isAfterListMarker) 0 else addedIndent(line, index)
        codeIndent = added
        widened += " ".repeat(added) + line
        if (state.isFirstLine) state = state.copy(isFirstLine = false)
    }
    return widened.joinToString("\n")
}
