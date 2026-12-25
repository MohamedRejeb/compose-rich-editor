package com.mohamedrejeb.richeditor.parser.markdown

import androidx.compose.ui.util.fastForEach
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.MarkdownTokenTypes
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.ast.findChildOfType
import org.intellij.markdown.ast.getTextInNode
import org.intellij.markdown.flavours.gfm.GFMElementTypes

/** Elements that are read without reading into them, so they stay whole at any depth. */
internal val flatElements = setOf(
    MarkdownElementTypes.CODE_SPAN,
    MarkdownElementTypes.CODE_FENCE,
    MarkdownElementTypes.HTML_BLOCK,
    MarkdownElementTypes.IMAGE,
)

/**
 * Calls [action] for the text in a [root] that is nested too deep, without the formatting around it.
 * The tree can be as deep as the text is long, so this is not recursive.
 */
internal inline fun forEachFlatNode(root: ASTNode, action: (ASTNode) -> Unit) {
    val nodes = mutableListOf(root)
    while (nodes.isNotEmpty()) {
        val node = nodes.removeAt(nodes.lastIndex)
        if (node.children.isEmpty() || node.type in flatElements) {
            action(node)
            continue
        }
        val markers = when (node.type) {
            MarkdownElementTypes.EMPH -> 1
            // The brackets of `[a][1]` are text.
            MarkdownElementTypes.LINK_TEXT -> if (node.parent?.type == MarkdownElementTypes.INLINE_LINK) 1 else 0
            MarkdownElementTypes.STRONG -> 2
            GFMElementTypes.STRIKETHROUGH -> if (node.hasSingleTildes()) 0 else 2
            else -> 0
        }
        val children = when (node.type) {
            MarkdownElementTypes.INLINE_LINK -> listOfNotNull(node.findChildOfType(MarkdownElementTypes.LINK_TEXT))
            else -> node.children.drop(markers).dropLast(markers)
        }
        for (index in children.indices.reversed()) nodes += children[index]
    }
}

/** The key two spellings of a reference such as `[My Link]` share. */
internal fun referenceKey(label: String): String =
    label.removeSurrounding("[", "]").trim().split(Whitespace).joinToString(" ").lowercase()

private val Whitespace = Regex("\\s+")

/**
 * The lines of a fenced block. Each line of code is one CODE_FENCE_CONTENT token and each line
 * end is one EOL token, so two EOL tokens in a row are an empty line.
 */
internal fun codeFenceLines(node: ASTNode, markdown: String): List<String> {
    fun columnOf(offset: Int): Int = offset - (markdown.lastIndexOf('\n', offset - 1) + 1)

    // CommonMark takes the indentation of the opening fence off every line of its code.
    val fenceColumn = node.children.firstOrNull { it.type == MarkdownTokenTypes.CODE_FENCE_START }
        ?.let { fence ->
            var offset = fence.startOffset
            while (offset < fence.endOffset && markdown[offset] == ' ') offset++
            columnOf(offset)
        } ?: 0

    val lines = mutableListOf<String>()
    var current: StringBuilder? = null
    var started = false
    var ended = false
    node.children.fastForEach { child ->
        if (ended) return@fastForEach
        when (child.type) {
            MarkdownTokenTypes.CODE_FENCE_END -> ended = true
            MarkdownTokenTypes.EOL -> {
                if (started) current?.let { lines += it.toString() }
                started = true
                current = StringBuilder()
            }
            MarkdownTokenTypes.CODE_FENCE_CONTENT ->
                if (started) {
                    val text = child.getTextInNode(markdown)
                    val indent = (fenceColumn - columnOf(child.startOffset)).coerceAtLeast(0)
                    current?.append(text.drop(text.take(indent).takeWhile { it == ' ' }.length))
                }
        }
    }
    // The line that was open when the block ended: the closing fence's own line for a closed
    // block (empty, dropped), or the last line of code for an unclosed one.
    current?.toString()?.takeIf { it.isNotEmpty() }?.let { lines += it }
    return lines
}