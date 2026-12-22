package com.mohamedrejeb.richeditor.parser.markdown

import androidx.compose.ui.util.fastForEach
import com.mohamedrejeb.richeditor.parser.utils.MaxSpanDepth
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.MarkdownTokenTypes
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.ast.findChildOfType
import org.intellij.markdown.ast.getTextInNode
import org.intellij.markdown.flavours.gfm.GFMElementTypes
import org.intellij.markdown.flavours.gfm.GFMTokenTypes

internal fun encodeMarkdownToRichText(
    document: MarkdownDocument,
    onOpenNode: (node: ASTNode) -> Unit,
    onCloseNode: (node: ASTNode) -> Unit,
    onText: (text: String) -> Unit,
    onHtmlTag: (tag: String) -> Unit,
    onHtmlBlock: (html: String) -> Unit,
    onCodeBlock: (language: String?, lines: List<String>) -> Unit,
) {
    val markdown = document.text
    document.tree.children.fastForEach { node ->
        encodeMarkdownNodeToRichText(
            node = node,
            markdown = markdown,
            onOpenNode = onOpenNode,
            onCloseNode = onCloseNode,
            onText = onText,
            onHtmlTag = onHtmlTag,
            onHtmlBlock = onHtmlBlock,
            onCodeBlock = onCodeBlock,
        )
    }
}

private fun encodeMarkdownNodeToRichText(
    node: ASTNode,
    markdown: String,
    onOpenNode: (node: ASTNode) -> Unit,
    onCloseNode: (node: ASTNode) -> Unit,
    onText: (text: String) -> Unit,
    onHtmlTag: (tag: String) -> Unit,
    onHtmlBlock: (html: String) -> Unit,
    onCodeBlock: (language: String?, lines: List<String>) -> Unit,
    depth: Int = 0,
) {
    // A paragraph and a list only hold what counts.
    val childDepth = when (node.type) {
        MarkdownElementTypes.PARAGRAPH, MarkdownElementTypes.ORDERED_LIST, MarkdownElementTypes.UNORDERED_LIST -> depth
        else -> depth + 1
    }
    if (depth >= MaxSpanDepth && node.children.isNotEmpty() && node.type !in flatElements &&
        node.parent?.type != MarkdownElementTypes.IMAGE
    ) {
        forEachFlatNode(node) { child ->
            encodeMarkdownNodeToRichText(
                node = child,
                markdown = markdown,
                onOpenNode = onOpenNode,
                onCloseNode = onCloseNode,
                onText = onText,
                onHtmlTag = onHtmlTag,
                onHtmlBlock = onHtmlBlock,
                onCodeBlock = onCodeBlock,
                depth = depth,
            )
        }
        return
    }

    when (node.type) {
        MarkdownTokenTypes.TEXT -> {
            val text = node.getTextInNode(markdown).toString()
            // A backslash belongs to the formula in math.
            onText(if (node.isInMath()) text else unescapeMarkdown(text))
        }
        MarkdownTokenTypes.WHITE_SPACE ->
            onText(if (isAtUnderlineEdge(node, markdown)) node.getTextInNode(markdown).toString() else " ")
        MarkdownTokenTypes.SINGLE_QUOTE -> onText("'")
        MarkdownTokenTypes.DOUBLE_QUOTE -> onText("\"")
        MarkdownTokenTypes.LPAREN -> onText("(")
        MarkdownTokenTypes.RPAREN -> onText(")")
        MarkdownTokenTypes.LBRACKET -> onText("[")
        MarkdownTokenTypes.RBRACKET -> onText("]")
        MarkdownTokenTypes.LT -> onText("<")
        MarkdownTokenTypes.GT -> onText(">")
        MarkdownTokenTypes.COLON -> onText(":")
        MarkdownTokenTypes.EXCLAMATION_MARK -> onText("!")
        MarkdownTokenTypes.EMPH -> onText(node.getTextInNode(markdown).toString())
        GFMTokenTypes.TILDE -> onText("~")
        GFMTokenTypes.EQUALS -> onText("=")
        MarkdownElementTypes.STRONG, GFMElementTypes.STRIKETHROUGH -> {
            val isText = node.hasSingleTildes()
            if (!isText) onOpenNode(node)
            val children = node.children.toMutableList()
            if (!isText) {
                children.removeFirstOrNull()
                children.removeFirstOrNull()
                children.removeLastOrNull()
                children.removeLastOrNull()
            }
            children.fastForEach { child ->
                encodeMarkdownNodeToRichText(
                    node = child,
                    markdown = markdown,
                    onOpenNode = onOpenNode,
                    onCloseNode = onCloseNode,
                    onText = onText,
                    onHtmlTag = onHtmlTag,
                    onHtmlBlock = onHtmlBlock,
                    onCodeBlock = onCodeBlock,
                    depth = childDepth,
                )
            }
            if (!isText) onCloseNode(node)
        }

        MarkdownElementTypes.EMPH -> {
            onOpenNode(node)
            val children = node.children.toMutableList()
            children.removeFirstOrNull()
            children.removeLastOrNull()
            children.fastForEach { child ->
                encodeMarkdownNodeToRichText(
                    node = child,
                    markdown = markdown,
                    onOpenNode = onOpenNode,
                    onCloseNode = onCloseNode,
                    onText = onText,
                    onHtmlTag = onHtmlTag,
                    onHtmlBlock = onHtmlBlock,
                    onCodeBlock = onCodeBlock,
                    depth = childDepth,
                )
            }
            onCloseNode(node)
        }

        MarkdownElementTypes.CODE_SPAN -> {
            onOpenNode(node)
            onText(node.getTextInNode(markdown).removeSurrounding("`").toString())
            onCloseNode(node)
        }

        MarkdownElementTypes.INLINE_LINK -> {
            onOpenNode(node)
            val linkText = node.findChildOfType(MarkdownElementTypes.LINK_TEXT)
            if (node.parent?.type == MarkdownElementTypes.IMAGE) {
                // The label of an image is its alt text, without formatting.
                onText(unescapeMarkdown(linkText?.getTextInNode(markdown)?.drop(1)?.dropLast(1)?.toString().orEmpty()))
            } else {
                // The label of a link is inline content: an image, bold, code and so on.
                val children = linkText?.children.orEmpty().toMutableList()
                children.removeFirstOrNull()
                children.removeLastOrNull()
                children.fastForEach { child ->
                    encodeMarkdownNodeToRichText(
                        node = child,
                        markdown = markdown,
                        onOpenNode = onOpenNode,
                        onCloseNode = onCloseNode,
                        onText = onText,
                        onHtmlTag = onHtmlTag,
                        onHtmlBlock = onHtmlBlock,
                        onCodeBlock = onCodeBlock,
                        depth = childDepth,
                    )
                }
            }
            onCloseNode(node)
        }

        MarkdownTokenTypes.HTML_TAG -> {
            val tag = node.getTextInNode(markdown).toString()
            // `$$a <b> c$$` has no tag.
            if (node.isInMath()) onText(tag) else onHtmlTag(tag)
        }

        MarkdownElementTypes.HTML_BLOCK -> {
            onHtmlBlock(node.getTextInNode(markdown).toString())
        }

        MarkdownElementTypes.CODE_FENCE -> {
            val language = node.findChildOfType(MarkdownTokenTypes.FENCE_LANG)
                ?.getTextInNode(markdown)?.toString()?.trim()?.ifEmpty { null }
            onCodeBlock(language, codeFenceLines(node, markdown))
        }

        else -> {
            onOpenNode(node)
            node.children.fastForEach { child ->
                encodeMarkdownNodeToRichText(
                    node = child,
                    markdown = markdown,
                    onOpenNode = onOpenNode,
                    onCloseNode = onCloseNode,
                    onText = onText,
                    onHtmlTag = onHtmlTag,
                    onHtmlBlock = onHtmlBlock,
                    onCodeBlock = onCodeBlock,
                    depth = childDepth,
                )
            }
            onCloseNode(node)
        }
    }
}

private fun ASTNode.isInMath(): Boolean =
    parent?.type == GFMElementTypes.INLINE_MATH || parent?.type == GFMElementTypes.BLOCK_MATH

/** Whether the spaces touch a `<u>` or `</u>`. They are visible there, so all of them count. */
private fun isAtUnderlineEdge(node: ASTNode, markdown: String): Boolean =
    markdown.startsWith("<u>", node.startOffset - 3) || markdown.startsWith("</u>", node.endOffset)

/** Elements that are read without reading into them, so they stay whole at any depth. */
private val flatElements = setOf(
    MarkdownElementTypes.CODE_SPAN,
    MarkdownElementTypes.CODE_FENCE,
    MarkdownElementTypes.HTML_BLOCK,
    MarkdownElementTypes.IMAGE,
)

/**
 * Calls [action] for the text in a [root] that is nested too deep, without the formatting and lists
 * around it. The tree can be as deep as the text is long, so this is not recursive.
 */
private inline fun forEachFlatNode(root: ASTNode, action: (ASTNode) -> Unit) {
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

/**
 * The lines of a fenced block. Each line of code is one CODE_FENCE_CONTENT token and each line
 * end is one EOL token, so two EOL tokens in a row are an empty line.
 */
private fun codeFenceLines(node: ASTNode, markdown: String): List<String> {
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