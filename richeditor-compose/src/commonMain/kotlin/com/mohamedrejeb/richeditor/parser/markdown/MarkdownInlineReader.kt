package com.mohamedrejeb.richeditor.parser.markdown

import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.fastForEach
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.InlineImagePlaceholder
import com.mohamedrejeb.richeditor.document.RichTextDocumentEncoder
import com.mohamedrejeb.richeditor.document.RichTextSpanMark
import com.mohamedrejeb.richeditor.document.StyledText
import com.mohamedrejeb.richeditor.model.HeadingStyle
import com.mohamedrejeb.richeditor.model.RichSpanStyle
import com.mohamedrejeb.richeditor.model.RichSpanStyleRegistry
import com.mohamedrejeb.richeditor.parser.html.BrElement
import com.mohamedrejeb.richeditor.parser.html.CustomSpanAttrsAttr
import com.mohamedrejeb.richeditor.parser.html.CustomSpanKindAttr
import com.mohamedrejeb.richeditor.parser.html.RichTextStateHtmlParser
import com.mohamedrejeb.richeditor.parser.html.decodeHtmlEntities
import com.mohamedrejeb.richeditor.parser.html.htmlElementsSpanStyleEncodeMap
import com.mohamedrejeb.richeditor.parser.utils.BoldSpanStyle
import com.mohamedrejeb.richeditor.parser.utils.ItalicSpanStyle
import com.mohamedrejeb.richeditor.parser.utils.MaxSpanDepth
import com.mohamedrejeb.richeditor.parser.utils.StrikethroughSpanStyle
import com.mohamedrejeb.richeditor.parser.utils.within
import com.mohamedrejeb.richeditor.utils.customMerge
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.MarkdownTokenTypes
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.ast.findChildOfType
import org.intellij.markdown.ast.getTextInNode
import org.intellij.markdown.flavours.gfm.GFMElementTypes
import org.intellij.markdown.flavours.gfm.GFMTokenTypes

/** What ends the line of text above. */
internal enum class LineEnd { None, NewLine, Break }

/**
 * One line of a paragraph, or a formula on lines of its own when [formula] is not null.
 *
 * @property above what ended the line above.
 * @property isBelowFormula the line above is a formula.
 * @property column where the text starts on its line, or null when the line is not the start of one in the Markdown.
 */
@OptIn(ExperimentalRichTextApi::class)
internal class InlineLine(
    val text: String,
    val spans: List<RichTextSpanMark>,
    val above: LineEnd,
    val formula: String? = null,
    val isBelowFormula: Boolean = false,
    val column: Int? = null,
)

/**
 * Reads the text of a paragraph, a heading or a table cell in [document].
 *
 * @param isInCell the text is in a table cell.
 */
@OptIn(ExperimentalRichTextApi::class)
internal class MarkdownInlineReader(
    private val document: MarkdownDocument,
    private val options: MarkdownReaderOptions,
    private val references: MarkdownReferences,
    private val formulas: MarkdownFormulas,
    private val registry: RichSpanStyleRegistry,
    private val isInCell: Boolean = false,
) {
    private val markdown = document.text

    /** The formatting at a place in the text. */
    private class Style(
        val spanStyle: SpanStyle = SpanStyle(),
        val richSpanStyle: RichSpanStyle = RichSpanStyle.Default,
        val linkUrl: String? = null,
    ) {
        fun with(
            spanStyle: SpanStyle? = null,
            richSpanStyle: RichSpanStyle = this.richSpanStyle,
            linkUrl: String? = this.linkUrl,
        ): Style {
            if (spanStyle == null) return Style(this.spanStyle, richSpanStyle, linkUrl)
            // `<small>` in `<small>` is smaller.
            val resolved = spanStyle.copy(fontSize = spanStyle.fontSize.within(this.spanStyle.fontSize))
            return Style(this.spanStyle.customMerge(resolved), richSpanStyle, linkUrl)
        }
    }

    /** Something that is open around the text: an HTML [tag], or an element of the Markdown when it is null. */
    private class Open(val tag: String?, val change: (Style) -> Style, val style: Style)

    private val open = mutableListOf<Open>()
    private val style get() = open.lastOrNull()?.style ?: PlainStyle

    // How many tags of each name are open past MaxSpanDepth. They format nothing, but their closing tags are theirs.
    private val tooDeepTags = mutableMapOf<String, Int>()

    private val lines = mutableListOf<InlineLine>()
    private val text = StringBuilder()
    private val leaves = mutableListOf<StyledText>()
    private var above = LineEnd.None
    private var hasFormulaLines = false
    private var column: Int? = null

    private var quoteDepth = 0

    // How many `>` can still come at the start of this line for the quotes around the text.
    private var quoteMarkersLeft = 0

    /**
     * @param depth how many quotes and list items the text is in.
     * @param quoteDepth how many of them are quotes.
     * @param hasFormulaLines a formula can have a line of its own. A heading and a cell only have formulas in the text.
     */
    fun read(nodes: List<ASTNode>, depth: Int = 0, quoteDepth: Int = 0, hasFormulaLines: Boolean = !isInCell): List<InlineLine> {
        this.quoteDepth = quoteDepth
        quoteMarkersLeft = 0
        this.hasFormulaLines = hasFormulaLines
        lines.clear()
        open.clear()
        tooDeepTags.clear()
        above = LineEnd.None
        column = null
        readNodes(nodes, depth)
        endLine(LineEnd.None)
        return lines.toList()
    }

    private fun readNodes(nodes: List<ASTNode>, depth: Int) {
        var end = -1
        nodes.forEachIndexed { index, node ->
            if (index <= end) return@forEachIndexed
            // The parser finds no formula in brackets, or next to one or to a marker.
            if (options.readMath && node.type == GFMTokenTypes.DOLLAR) {
                end = formulaEnd(nodes, index)
                if (end > index) {
                    appendFormula(formulas.restore(markdown.substring(node.endOffset, nodes[end].startOffset)))
                    return@forEachIndexed
                }
            }
            // `<a@b.c>` is three tokens.
            val isMailBracket = (node.type == MarkdownTokenTypes.LT && nodes.getOrNull(index + 1)?.type == MarkdownTokenTypes.EMAIL_AUTOLINK) ||
                (node.type == MarkdownTokenTypes.GT && nodes.getOrNull(index - 1)?.type == MarkdownTokenTypes.EMAIL_AUTOLINK)
            if (!isMailBracket) readNode(node, depth, endsLine = node.type == GFMElementTypes.BLOCK_MATH && isLineEnd(nodes, index + 1))
        }
    }

    /** Whether only spaces are left on the line from the node at [start]. */
    private fun isLineEnd(nodes: List<ASTNode>, start: Int): Boolean {
        var index = start
        while (nodes.getOrNull(index)?.type.let { it == MarkdownTokenTypes.WHITE_SPACE || it == MarkdownTokenTypes.HARD_LINE_BREAK }) index++
        return index >= nodes.size || nodes[index].type == MarkdownTokenTypes.EOL
    }

    /** Where the formula ends that the dollar sign at [start] opens, or -1. "It costs $5 and $10" has none. */
    private fun formulaEnd(nodes: List<ASTNode>, start: Int): Int {
        fun isWordAt(index: Int) = markdown.getOrNull(index)?.isLetterOrDigit() == true

        var end = start + 1
        while (end < nodes.size && nodes[end].type != GFMTokenTypes.DOLLAR && nodes[end].type != MarkdownTokenTypes.EOL) end++
        if (end >= nodes.size || nodes[end].type != GFMTokenTypes.DOLLAR) return -1
        val latex = markdown.substring(nodes[start].endOffset, nodes[end].startOffset)
        val isFormula = latex.isNotBlank() && !latex.first().isWhitespace() && !latex.last().isWhitespace() && '$' !in latex &&
            !isWordAt(nodes[start].startOffset - 1) && !isWordAt(nodes[end].endOffset)
        return if (isFormula) end else -1
    }

    private fun readNode(node: ASTNode, depth: Int, endsLine: Boolean = false) {
        if (depth >= MaxSpanDepth && node.children.isNotEmpty() && node.type !in flatElements) {
            forEachFlatNode(node) { readNode(it, depth) }
            return
        }
        if (quoteMarkersLeft > 0 && isQuoteMarker(node)) return
        when (node.type) {
            MarkdownTokenTypes.EOL -> {
                endLine(LineEnd.NewLine)
                quoteMarkersLeft = quoteDepth
                column = markdown.textColumn(lineStart = node.endOffset, quoteDepth)
            }
            // The line end after it breaks the line.
            MarkdownTokenTypes.HARD_LINE_BREAK -> Unit
            // A cell cannot start a quote, although the parser says so.
            MarkdownTokenTypes.BLOCK_QUOTE -> if (isInCell) append(">")
            MarkdownTokenTypes.WHITE_SPACE -> append(if (isAtUnderlineEdge(node, markdown)) node.source() else " ")
            MarkdownTokenTypes.HTML_TAG -> readTag(node.source())
            MarkdownElementTypes.STRONG -> readFormatted(node, markers = 2, BoldSpanStyle, depth)
            MarkdownElementTypes.EMPH -> readFormatted(node, markers = 1, ItalicSpanStyle, depth)
            GFMElementTypes.STRIKETHROUGH ->
                if (node.hasSingleTildes()) readNodes(node.children, depth + 1)
                else readFormatted(node, markers = 2, StrikethroughSpanStyle, depth)
            MarkdownElementTypes.CODE_SPAN -> readCode(node)
            MarkdownElementTypes.INLINE_LINK, MarkdownElementTypes.FULL_REFERENCE_LINK, MarkdownElementTypes.SHORT_REFERENCE_LINK ->
                readLink(node, depth)
            MarkdownElementTypes.IMAGE -> readImage(node, depth)
            MarkdownElementTypes.AUTOLINK -> {
                val url = node.source().removeSurrounding("<", ">")
                append(url, style.with(linkUrl = style.linkUrl ?: url))
            }
            MarkdownTokenTypes.EMAIL_AUTOLINK -> append(node.source(), style.with(linkUrl = style.linkUrl ?: "mailto:${node.source()}"))
            // In `[https://a.b](https://a.b)` the label is no link of its own.
            GFMTokenTypes.GFM_AUTOLINK -> append(node.source(), style.with(linkUrl = style.linkUrl ?: node.source()))
            GFMElementTypes.INLINE_MATH, GFMElementTypes.BLOCK_MATH -> readMath(node, endsLine, depth)
            else ->
                if (node.children.isNotEmpty()) readNodes(node.children, depth + 1)
                else appendText(node.getTextInNode(markdown).toString())
        }
    }

    /** The parser takes the `>` of a quote in a list item for text when four spaces are in front of it. */
    private fun isQuoteMarker(node: ASTNode): Boolean {
        when (node.type) {
            MarkdownTokenTypes.WHITE_SPACE -> return false
            MarkdownTokenTypes.BLOCK_QUOTE -> quoteMarkersLeft -= node.source().count { it == '>' }
            MarkdownTokenTypes.GT -> quoteMarkersLeft--
            else -> {
                quoteMarkersLeft = 0
                return false
            }
        }
        return true
    }

    private fun append(text: String, style: Style = this.style, isMath: Boolean = false) {
        if (text.isEmpty()) return
        val start = this.text.length
        // An entity such as `&#10;` can be a line end, and a block has none in its text.
        text.forEach { this.text.append(if (it == '\n' || it == '\r') ' ' else it) }
        leaves += StyledText(start, this.text.length, style.spanStyle, style.richSpanStyle, style.linkUrl, isMath)
    }

    /**
     * Appends Markdown text that can hold formulas taken out before it was parsed. They are put back before the entities
     * are read, because an entity can be the character that marks their places.
     */
    private fun appendText(text: String) {
        formulas.split(text) { part, formula ->
            when {
                formula == null -> append(unescapeMarkdown(part))
                formula.isBlock && hasFormulaLines -> addFormula(formula.latex)
                else -> appendFormula(formula.latex)
            }
        }
    }

    private fun appendFormula(latex: String) {
        val text = latex.replace('\n', ' ').trim()
        // A cell ends at a bar, also in a formula, so it is escaped there.
        append(if (isInCell) text.replace("\\|", "|") else text, isMath = true)
    }

    private fun endLine(end: LineEnd) {
        val isBelowFormula = lines.lastOrNull()?.formula != null
        if ((!options.keepBlankLines || isBelowFormula) && end != LineEnd.Break && text.isBlank() && lines.isNotEmpty()) {
            // `a<br>` at the end of a line breaks it once, and nothing is left of the line of a formula.
            text.clear()
            leaves.clear()
            return
        }
        val line = line()
        if (end != LineEnd.None || line.text.isNotEmpty() || above != LineEnd.None || lines.isEmpty()) lines += line
        above = end
    }

    private fun line(): InlineLine {
        val start = text.indexOfFirst { !it.isWhitespace() }.let { if (it < 0) text.length else it }
        val end = text.indexOfLast { !it.isWhitespace() } + 1
        val trimmed = if (end <= start) "" else text.substring(start, end)
        val spans = RichTextDocumentEncoder.extractMarks(
            leaves = leaves.mapNotNull { leaf ->
                val leafStart = maxOf(leaf.start, start) - start
                val leafEnd = minOf(leaf.endExclusive, end) - start
                if (leafStart < leafEnd) leaf.copy(start = leafStart, endExclusive = leafEnd) else null
            },
            headingStyle = HeadingStyle.Normal,
        )
        text.clear()
        leaves.clear()
        return InlineLine(trimmed, spans, above, isBelowFormula = lines.lastOrNull()?.formula != null, column = column)
            .also { column = null }
    }

    private fun addFormula(latex: String) {
        val column = column
        if (text.isNotBlank()) endLine(LineEnd.NewLine)
        text.clear()
        leaves.clear()
        lines += InlineLine(text = "", spans = emptyList(), above = LineEnd.NewLine, formula = latex, column = column)
        this.column = null
        above = LineEnd.NewLine
    }

    private fun ASTNode.source(): String = formulas.restore(getTextInNode(markdown).toString())

    /** The characters of this node, without the `>` of a quote that starts each of its lines. */
    private fun ASTNode.sourceInQuote(): String = buildString {
        val nodes = mutableListOf(this@sourceInQuote)
        while (nodes.isNotEmpty()) {
            val node = nodes.removeAt(nodes.lastIndex)
            if (node.type == MarkdownTokenTypes.BLOCK_QUOTE) continue
            if (node.children.isEmpty()) append(node.source())
            for (index in node.children.indices.reversed()) nodes += node.children[index]
        }
    }

    /** Reads what is in an element of the Markdown. A tag that opens in it ends with it. */
    private inline fun readInside(noinline change: (Style) -> Style, read: () -> Unit) {
        open += Open(tag = null, change = change, style = change(style))
        read()
        // Not by the size: a tag from outside of the element can have closed in it.
        val index = open.indexOfLast { it.tag == null }
        while (open.size > index) open.removeAt(open.lastIndex)
    }

    private fun readFormatted(node: ASTNode, markers: Int, spanStyle: SpanStyle, depth: Int) {
        readInside(change = { it.with(spanStyle) }) {
            readNodes(node.children.drop(markers).dropLast(markers), depth + 1)
        }
    }

    private fun readCode(node: ASTNode) {
        val code = readCodeSpan(node.sourceInQuote().replace('\n', ' '))
        // A cell ends at a bar, also in code, so it is escaped there.
        append(if (isInCell) code.replace("\\|", "|") else code, style.with(richSpanStyle = RichSpanStyle.Code()))
    }

    private fun readLink(node: ASTNode, depth: Int) {
        val label = node.findChildOfType(MarkdownElementTypes.LINK_TEXT) ?: node.findChildOfType(MarkdownElementTypes.LINK_LABEL)
        val url = node.linkUrl()
        if (label == null || url == null) {
            readNodes(node.children, depth + 1)
            return
        }
        val token = RichTextStateMarkdownParser.parseTokenDestination(url, unescapeMarkdown(label.labelSource()))
        if (token != null) {
            append(token.label, style.with(richSpanStyle = token))
        } else {
            readInside(change = { it.with(linkUrl = url) }) { readNodes(label.children.drop(1).dropLast(1), depth + 1) }
        }
    }

    private fun readImage(node: ASTNode, depth: Int) {
        val link = node.children.lastOrNull { it.children.isNotEmpty() }
        val label = link?.let { it.findChildOfType(MarkdownElementTypes.LINK_TEXT) ?: it.findChildOfType(MarkdownElementTypes.LINK_LABEL) }
        val url = link?.linkUrl()
        if ((label == null || url == null) && depth >= MaxSpanDepth) {
            append(unescapeMarkdown(node.sourceInQuote().replace('\n', ' ')))
            return
        }
        if (label == null || url == null) {
            readNodes(node.children, depth + 1)
            return
        }
        // The label is the description, without formatting.
        val image = RichSpanStyle.Image(
            model = url,
            width = 0.sp,
            height = 0.sp,
            contentDescription = unescapeMarkdown(label.labelSource()),
        )
        append(InlineImagePlaceholder.toString(), style.with(richSpanStyle = image))
    }

    private fun ASTNode.labelSource(): String = sourceInQuote().replace('\n', ' ').removeSurrounding("[", "]")

    /** The address of a link, or null when it refers to one that the document does not have. */
    private fun ASTNode.linkUrl(): String? =
        if (type == MarkdownElementTypes.INLINE_LINK) {
            readMarkdownDestination(findChildOfType(MarkdownElementTypes.LINK_DESTINATION)?.source().orEmpty())
        } else {
            findChildOfType(MarkdownElementTypes.LINK_LABEL)?.let { references.urlOf(it.source()) }
        }

    /** @param endsLine nothing follows the formula on its line. */
    private fun readMath(node: ASTNode, endsLine: Boolean, depth: Int) {
        if (!options.readMath) {
            node.children.fastForEach { child ->
                when {
                    // The editor has always dropped single dollar signs.
                    child.type == GFMTokenTypes.DOLLAR && node.type == GFMElementTypes.INLINE_MATH -> Unit
                    child.children.isNotEmpty() || child.type in structuralTokens -> readNode(child, depth + 1)
                    // A backslash and a tag are part of the formula.
                    else -> append(child.source())
                }
            }
            return
        }
        val source = node.sourceInQuote()
        if (options.keepBlankLines && node.type == GFMElementTypes.INLINE_MATH && '\n' in source) {
            // Each line is a paragraph in the editor, and a formula in a text is in one paragraph.
            readNodes(node.children, depth + 1)
            return
        }
        val content = node.children.drop(1).dropLast(1)
        if (content.any { it.type == GFMTokenTypes.DOLLAR }) {
            // `$5 and $6 or $7$`: the parser takes the first one, and none of them is for sure a formula.
            readNodes(node.children, depth + 1)
            return
        }
        val latex = source.trim('$')
        if (hasFormulaLines && node.type == GFMElementTypes.BLOCK_MATH && ('\n' in latex || (endsLine && text.isBlank()))) {
            addFormula(latex.trimFormula())
        } else {
            appendFormula(latex)
        }
    }

    private fun readTag(tag: String) {
        // A comment or `<?x?>` formats nothing.
        if (tag[1] == '!' || tag[1] == '?') return
        val isClosing = tag.startsWith("</")
        val name = tag.substring(if (isClosing) 2 else 1)
            .takeWhile { !it.isWhitespace() && it != '>' && it != '/' }
            .lowercase()
        when {
            name == BrElement -> if (!isClosing) endLine(LineEnd.Break)
            name in voidHtmlElements -> Unit
            isClosing -> closeTag(name)
            open.size >= MaxSpanDepth -> tooDeepTags[name] = (tooDeepTags[name] ?: 0) + 1
            else -> openTag(name, tag)
        }
    }

    private fun openTag(name: String, tag: String) {
        val spanStyle = htmlElementsSpanStyleEncodeMap[name]
        // Inline HTML carries custom styles the same way full HTML does.
        val customKind = if (name == "span") tagAttribute(tag, CustomSpanKindAttr) else null
        val customStyle = customKind?.let {
            RichTextStateHtmlParser.decodeCustomSpanStyle(
                kind = it,
                attrsPayload = tagAttribute(tag, CustomSpanAttrsAttr),
                registry = registry,
            )
        }
        val change = { style: Style -> style.with(spanStyle, customStyle ?: style.richSpanStyle) }
        open += Open(tag = name, change = change, style = change(style))
    }

    private fun closeTag(name: String) {
        val tooDeep = tooDeepTags[name] ?: 0
        if (tooDeep > 0) {
            tooDeepTags[name] = tooDeep - 1
            return
        }
        val index = open.indexOfLast { it.tag == name }
        if (index < 0) return
        // What was opened inside of it stays open.
        val inside = open.subList(index + 1, open.size).toList()
        while (open.size > index) open.removeAt(open.lastIndex)
        inside.fastForEach { open += Open(it.tag, it.change, it.change(style)) }
    }

    private companion object {
        val PlainStyle = Style()
    }
}

/** The formula without the empty lines around it. */
internal fun String.trimFormula(): String = trim('\n', ' ', '\t', '\r')

/** Tokens in a formula that are not its text. */
private val structuralTokens = setOf(
    MarkdownTokenTypes.EOL,
    MarkdownTokenTypes.BLOCK_QUOTE,
    MarkdownTokenTypes.WHITE_SPACE,
    MarkdownTokenTypes.HARD_LINE_BREAK,
    GFMTokenTypes.GFM_AUTOLINK,
)

/** HTML elements without a closing tag, besides `<br>`. */
private val voidHtmlElements = setOf(
    "area", "base", "col", "embed", "hr", "img", "input", "link", "meta", "param", "source", "track", "wbr",
)

/** The value in double quotes of an attribute of [tag]. */
private fun tagAttribute(tag: String, name: String): String? =
    Regex("""$name\s*=\s*"([^"]*)"""", RegexOption.IGNORE_CASE)
        .find(tag)
        ?.groupValues
        ?.getOrNull(1)
        ?.let(::decodeHtmlEntities)

/** Whether the spaces touch a `<u>` or `</u>`. They are visible there, so all of them count. */
private fun isAtUnderlineEdge(node: ASTNode, markdown: String): Boolean =
    markdown.startsWith("<u>", node.startOffset - 3) || markdown.startsWith("</u>", node.endOffset)
