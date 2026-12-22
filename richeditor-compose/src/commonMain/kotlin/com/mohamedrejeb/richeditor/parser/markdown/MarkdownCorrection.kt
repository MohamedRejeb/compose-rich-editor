package com.mohamedrejeb.richeditor.parser.markdown

import androidx.compose.ui.util.fastForEach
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
internal fun parseLenientMarkdown(text: String): MarkdownDocument =
    moveSpacesOutOfMarkers(parseMarkdown(widenListIndentation(text)))

/** The text [parseLenientMarkdown] reads. */
internal fun correctMarkdownText(text: String): String = parseLenientMarkdown(text).text

/**
 * Moves the spaces in front of a closing marker behind it: `**bold **text` becomes `**bold** text`.
 *
 * It works on the parsed text, so it only sees markers the parser left unpaired, and never code,
 * links, HTML or math.
 */
private fun moveSpacesOutOfMarkers(document: MarkdownDocument): MarkdownDocument {
    val text = document.text
    val moves = mutableListOf<MarkerMove>()
    collectMarkerMoves(document.tree, text, moves)
    if (moves.isEmpty()) return document

    val corrected = StringBuilder(text.length)
    var offset = 0
    moves.sortedBy { it.spacesStart }.fastForEach { move ->
        corrected.append(text, offset, move.spacesStart)
        corrected.append(text, move.markerStart, move.markerEnd)
        corrected.append(text, move.spacesStart, move.markerStart)
        offset = move.markerEnd
    }
    corrected.append(text, offset, text.length)
    return parseMarkdown(corrected.toString())
}

/** The marker from [markerStart] to [markerEnd] goes in front of the spaces from [spacesStart]. */
private class MarkerMove(val spacesStart: Int, val markerStart: Int, val markerEnd: Int)

private const val LongestMarker = 3

/** Elements whose text is not read as emphasis. */
private val literalElements = setOf(
    MarkdownElementTypes.CODE_SPAN,
    MarkdownElementTypes.CODE_FENCE,
    MarkdownElementTypes.CODE_BLOCK,
    MarkdownElementTypes.HTML_BLOCK,
    MarkdownElementTypes.IMAGE,
    MarkdownElementTypes.AUTOLINK,
    MarkdownElementTypes.LINK_DEFINITION,
    MarkdownElementTypes.LINK_DESTINATION,
    MarkdownElementTypes.LINK_LABEL,
    MarkdownElementTypes.LINK_TITLE,
    GFMElementTypes.INLINE_MATH,
    GFMElementTypes.BLOCK_MATH,
)

private fun collectMarkerMoves(node: ASTNode, text: String, moves: MutableList<MarkerMove>) {
    if (node.type in literalElements) return

    // The markers of a paired element are its first and last tokens. They are where they belong.
    val ownMarkers = when (node.type) {
        MarkdownElementTypes.EMPH -> 1
        MarkdownElementTypes.STRONG, GFMElementTypes.STRIKETHROUGH -> 2
        else -> 0
    }
    val scanner = MarkerScanner(text, moves)
    for (index in ownMarkers until node.children.size - ownMarkers) {
        val child = node.children[index]
        when (child.type) {
            MarkdownTokenTypes.EMPH, GFMTokenTypes.TILDE, MarkdownTokenTypes.TEXT ->
                scanner.read(child.startOffset, child.endOffset)
            else -> if (child.children.isNotEmpty()) collectMarkerMoves(child, text, moves)
        }
    }
    scanner.endRun()
}

/** Pairs the markers in the text of one element, where the parser found no pair. */
private class MarkerScanner(
    private val text: String,
    private val moves: MutableList<MarkerMove>,
) {
    // Where the last opening marker of each length starts, or -1. The index is the length.
    private val asterisks = IntArray(LongestMarker + 1) { -1 }
    private val tildes = IntArray(LongestMarker + 1) { -1 }

    private var runStart = -1
    private var runEnd = -1

    fun read(start: Int, end: Int) {
        var offset = start
        while (offset < end) {
            val char = text[offset]
            when {
                char == '\\' -> offset++
                char != '*' && char != '~' -> Unit
                runEnd == offset && text[runStart] == char -> runEnd++
                else -> {
                    endRun()
                    runStart = offset
                    runEnd = offset + 1
                }
            }
            offset++
        }
    }

    fun endRun() {
        if (runStart < 0) return
        val isAsterisk = text[runStart] == '*'
        // One tilde is text here: `cp ~/a ~/b`.
        if (isAsterisk || runEnd - runStart == 2)
            onRun(if (isAsterisk) asterisks else tildes, runStart, runEnd)
        runStart = -1
        runEnd = -1
    }

    private fun onRun(openMarkers: IntArray, start: Int, end: Int) {
        val closed = closingLength(openMarkers, start, end)
        if (closed > 0) {
            var spacesStart = start
            while (text[spacesStart - 1] == ' ') spacesStart--
            moves += MarkerMove(spacesStart, start, start + closed)

            // The markers opened inside the pair stay text.
            val opened = openMarkers[closed]
            for (length in 1..LongestMarker) {
                if (asterisks[length] >= opened) asterisks[length] = -1
                if (tildes[length] >= opened) tildes[length] = -1
            }
        }

        val rest = end - start - closed
        if (rest in 1..LongestMarker && opensAt(start + closed, end, isAfterSpace = closed > 0))
            openMarkers[rest] = start + closed
    }

    /** How many markers of the run close an open one that is followed by spaces, or 0. */
    private fun closingLength(openMarkers: IntArray, start: Int, end: Int): Int {
        if (text.getOrNull(start - 1) != ' ') return 0
        for (length in minOf(end - start, LongestMarker) downTo 1) {
            val opened = openMarkers[length]
            // Two markers never close one: `*a **b` has no pair.
            if (opened < 0 || (length == 1 && end - start == 2)) continue
            // `*args and *more`: a single asterisk that touches the next word opens, it does not close.
            if (length == 1 && text.getOrNull(start + 1)?.isLetterOrDigit() == true) continue
            // Spaces at the start of a line are indentation.
            var spacesStart = start
            while (text[spacesStart - 1] == ' ') spacesStart--
            return if (text[spacesStart - 1] == '\n') 0 else length
        }
        return 0
    }

    /** Whether CommonMark lets the marker open: it touches the text after it. */
    private fun opensAt(start: Int, end: Int, isAfterSpace: Boolean): Boolean {
        val next = text.getOrNull(end) ?: return false
        if (next.isWhitespace()) return false
        val previous = text.getOrNull(start - 1)
        return next.isLetterOrDigit() || isAfterSpace || previous?.isLetterOrDigit() != true
    }
}

/**
 * Doubles the indentation of lists that are nested by two spaces, so that an item also nests below
 * a number, where CommonMark asks for three. Fenced code is left exactly as written.
 */
internal fun widenListIndentation(text: String): String {
    val lines = text.split('\n')
    val widened = ArrayList<String>(lines.size)

    // The first line of a list that is indented decides whether the list is nested by two spaces.
    var isFirstLine = true
    var isIndentFound = false
    var isTwoSpaceIndent = false

    fun addedIndent(line: String): Int {
        val indent = line.indexOfFirst { it != ' ' }
        return when {
            isFirstLine || indent < 0 -> 0
            isIndentFound -> if (isTwoSpaceIndent && indent >= 2) indent else 0
            else -> {
                isIndentFound = indent >= 2
                isTwoSpaceIndent = indent == 2
                if (isTwoSpaceIndent) indent else 0
            }
        }
    }

    var openFence: MarkdownFence? = null
    // The code of a fence that opens on the line of a list marker moves together with that line.
    var codeIndent = 0

    lines.fastForEach { line ->
        val opened = openFence
        if (opened != null && !opened.endsBefore(line)) {
            widened += if (line.isBlank()) line else " ".repeat(codeIndent) + line
            if (opened.isClosedBy(line)) {
                openFence = null
                if (!opened.isAfterListMarker) {
                    isFirstLine = true
                    isIndentFound = false
                    isTwoSpaceIndent = false
                }
            }
            return@fastForEach
        }

        val fence = fenceOpenedBy(line)
        openFence = fence
        val added = if (fence != null && !fence.isAfterListMarker) 0 else addedIndent(line)
        codeIndent = added
        widened += " ".repeat(added) + line
        isFirstLine = false
    }
    return widened.joinToString("\n")
}
