package com.mohamedrejeb.richeditor.parser.markdown

import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.util.fastForEach
import androidx.compose.ui.util.fastForEachIndexed
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextAlert
import com.mohamedrejeb.richeditor.document.RichTextBlock
import com.mohamedrejeb.richeditor.document.RichTextBlockType
import com.mohamedrejeb.richeditor.document.RichTextDocument
import com.mohamedrejeb.richeditor.document.RichTextDocumentEncoder
import com.mohamedrejeb.richeditor.document.RichTextTable
import com.mohamedrejeb.richeditor.document.RichTextTableCell
import com.mohamedrejeb.richeditor.document.fitsRichTextTable
import com.mohamedrejeb.richeditor.document.withShiftedRange
import com.mohamedrejeb.richeditor.model.HeadingStyle
import com.mohamedrejeb.richeditor.model.RichSpan
import com.mohamedrejeb.richeditor.model.RichSpanStyleRegistry
import com.mohamedrejeb.richeditor.model.withRange
import com.mohamedrejeb.richeditor.parser.html.RichTextStateHtmlParser
import com.mohamedrejeb.richeditor.parser.utils.MaxSpanDepth
import com.mohamedrejeb.richeditor.parser.utils.within
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.MarkdownTokenTypes
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.ast.findChildOfType
import org.intellij.markdown.ast.getTextInNode
import org.intellij.markdown.flavours.gfm.GFMElementTypes
import org.intellij.markdown.flavours.gfm.GFMTokenTypes

/**
 * Reads Markdown into a document. The editor and every document read Markdown here.
 */
@OptIn(ExperimentalRichTextApi::class)
internal object MarkdownDocumentReader {

    /** @param registry resolves the custom spans in inline HTML. */
    fun read(
        markdown: String,
        options: MarkdownReaderOptions = MarkdownReaderOptions.Document,
        registry: RichSpanStyleRegistry = RichSpanStyleRegistry(),
    ): RichTextDocument {
        val blocks = MarkdownBlocks(options)
        // The parser only reads LF line ends reliably.
        read(markdown.replace("\r\n", "\n"), BlockContext(), blocks, options, registry)
        return RichTextDocument(blocks.toBlocks().ifEmpty { listOf(RichTextBlock()) })
    }

    /**
     * @param htmlDepth how many HTML blocks with Markdown in them the text is in.
     * @param referencesAround the addresses of links in the Markdown around those blocks.
     */
    internal fun read(
        markdown: String,
        context: BlockContext,
        blocks: MarkdownBlocks,
        options: MarkdownReaderOptions,
        registry: RichSpanStyleRegistry,
        htmlDepth: Int = 0,
        referencesAround: MarkdownReferences? = null,
    ) {
        val (text, formulas) = MarkdownFormulas.takeOut(markdown, options.readMath)
        val document = parseLenientMarkdown(text)
        val references = MarkdownReferences.read(document, formulas, referencesAround)
        MarkdownBlockReader(document, blocks, options, formulas, registry, htmlDepth, references).read(document.tree.children, context)
    }
}

/** Reads the [document] into [blocks]. */
@OptIn(ExperimentalRichTextApi::class)
internal class MarkdownBlockReader(
    private val document: MarkdownDocument,
    private val blocks: MarkdownBlocks,
    private val options: MarkdownReaderOptions,
    private val formulas: MarkdownFormulas,
    private val registry: RichSpanStyleRegistry,
    private val htmlDepth: Int,
    private val references: MarkdownReferences,
) {
    private val inline = MarkdownInlineReader(document, options, references, formulas, registry)
    private val cellInline = MarkdownInlineReader(document, options, references, formulas, registry, isInCell = true)

    /** What is left to read: a [node], or the end of the list item [item] or of a quote when the node is null. */
    private class Step(val node: ASTNode?, val context: BlockContext, val item: ItemScope? = null)

    // Not recursive: quotes and lists can nest as deep as the text is long.
    private val steps = mutableListOf<Step>()

    /** The item around the HTML block that the Markdown is in. */
    private var itemAround: ItemScope? = null

    fun read(nodes: List<ASTNode>, context: BlockContext) {
        itemAround = context.item
        readLater(nodes, context)
        while (steps.isNotEmpty()) {
            val step = steps.removeAt(steps.lastIndex)
            if (step.node != null) readNode(step.node, step.context)
            else if (step.item != null) blocks.writeEmptyItem(step.item)
            else blocks.endQuote(step.context)
        }
    }

    private fun readLater(nodes: List<ASTNode>, context: BlockContext) {
        for (index in nodes.indices.reversed()) steps += Step(nodes[index], context)
    }

    private fun readNode(node: ASTNode, context: BlockContext) {
        when (node.type) {
            // `-` with its text on the line below is one item.
            MarkdownTokenTypes.EOL -> if (context.item?.isWritten != false) {
                val parent = node.parent?.type
                blocks.endLine(
                    context = context,
                    endsItem = blocks.endsWithItem() &&
                        (parent == MarkdownElementTypes.ORDERED_LIST || parent == MarkdownElementTypes.UNORDERED_LIST),
                )
            }
            MarkdownElementTypes.PARAGRAPH -> readText(node.children, context)
            MarkdownElementTypes.ATX_1 -> readHeading(node, level = 1, context)
            MarkdownElementTypes.ATX_2 -> readHeading(node, level = 2, context)
            MarkdownElementTypes.ATX_3 -> readHeading(node, level = 3, context)
            MarkdownElementTypes.ATX_4 -> readHeading(node, level = 4, context)
            MarkdownElementTypes.ATX_5 -> readHeading(node, level = 5, context)
            MarkdownElementTypes.ATX_6 -> readHeading(node, level = 6, context)
            MarkdownElementTypes.SETEXT_1 -> readHeading(node, level = 1, context)
            MarkdownElementTypes.SETEXT_2 -> if (node.isUnderlinedOnce()) readTextAboveItem(node, context) else readHeading(node, level = 2, context)
            MarkdownElementTypes.ORDERED_LIST, MarkdownElementTypes.UNORDERED_LIST -> readLater(node.children, context)
            MarkdownElementTypes.LIST_ITEM -> readItem(node, context)
            MarkdownElementTypes.BLOCK_QUOTE, GFMElementTypes.ALERT -> readQuote(node, context)
            MarkdownElementTypes.CODE_FENCE -> readFence(node, context)
            MarkdownElementTypes.CODE_BLOCK -> readIndentedCode(node, context)
            MarkdownElementTypes.HTML_BLOCK -> readHtml(node, context)
            GFMElementTypes.TABLE -> readTable(node, context)
            MarkdownTokenTypes.HORIZONTAL_RULE ->
                if (options.readDividers) blocks.add(RichTextBlock(type = RichTextBlockType.Divider), context)
            // The parser takes the footnote `[^1]: text` for the address of a link.
            MarkdownElementTypes.LINK_DEFINITION -> if (node.isTextInDocument()) readPlain(unescapeMarkdown(node.source()), context)
            in markerTokens -> Unit
            else -> when {
                node.children.isNotEmpty() -> readLater(node.children, context)
                node.source().isNotBlank() -> readPlain(unescapeMarkdown(node.source()), context)
            }
        }
    }

    private fun ASTNode.source(): String = formulas.restore(getTextInNode(document.text).toString())

    private fun readPlain(source: String, context: BlockContext) {
        val text = source.replace('\n', ' ').trim()
        if (text.isNotEmpty()) blocks.add(RichTextBlock(text = text), context)
    }

    private fun readText(nodes: List<ASTNode>, context: BlockContext, headingLevel: Int = 0) {
        val lines = inline.read(
            nodes = nodes,
            depth = context.listDepth + (context.quote?.depth ?: 0),
            quoteDepth = context.quote?.depth ?: 0,
            hasFormulaLines = headingLevel == 0,
        )
        lines.forEachIndexed { index, line ->
            val context = if (options.keepBlankLines && line.column != null) context.ofLineAt(line.column, itemAround) else context
            when {
                index == 0 -> Unit
                line.above == LineEnd.Break && options.keepBlankLines -> blocks.addEmptyParagraph(context)
                else -> blocks.endLine(context)
            }
            val block =
                if (line.formula != null) RichTextBlock(type = RichTextBlockType.Math(line.formula))
                else RichTextBlock(
                    text = line.text,
                    spans = line.spans,
                    headingLevel = headingLevel,
                    isLineBreak = index > 0 && !options.keepBlankLines && !line.isBelowFormula,
                )
            // The editor made the paragraph already.
            if (options.keepBlankLines && index > 0 && line.text.isEmpty() && line.formula == null) return@forEachIndexed
            blocks.add(block, context)
        }
    }

    private fun textColumnOf(item: ASTNode, markerLength: Int): Int {
        var start = item.startOffset
        while (document.text.getOrNull(start).let { it == ' ' || it == '\t' }) start++
        val lineStart = document.text.lastIndexOf('\n', startIndex = start) + 1
        return document.text.columnOf(lineStart, start) + markerLength + 1
    }

    private fun readHeading(node: ASTNode, level: Int, context: BlockContext) {
        val content = node.findChildOfType(MarkdownTokenTypes.ATX_CONTENT) ?: node.findChildOfType(MarkdownTokenTypes.SETEXT_CONTENT)
        readText(content?.children.orEmpty(), context, headingLevel = level)
    }

    private fun ASTNode.isTextInDocument(): Boolean {
        val label = findChildOfType(MarkdownElementTypes.LINK_LABEL)?.source() ?: return true
        return label.startsWith("[^") || (options.keepUnusedReferences && !references.isUsed(label))
    }

    /** `-` below a text is the start of a list that is still being written, and for the parser an underline. */
    private fun ASTNode.isUnderlinedOnce(): Boolean =
        findChildOfType(MarkdownTokenTypes.SETEXT_2)?.source()?.trim()?.length == 1

    private fun readTextAboveItem(node: ASTNode, context: BlockContext) {
        readText(node.findChildOfType(MarkdownTokenTypes.SETEXT_CONTENT)?.children.orEmpty(), context)
        blocks.endLine(context)
        if (context.listDepth >= MaxSpanDepth) return
        val type = RichTextBlockType.ListItem(ordered = false, indent = context.listDepth)
        blocks.writeEmptyItem(ItemScope(type, number = null, context))
    }

    private fun readItem(node: ASTNode, context: BlockContext) {
        if (context.listDepth >= MaxSpanDepth) {
            readLater(node.children, context)
            return
        }
        val number = node.children.firstOrNull { it.type == MarkdownTokenTypes.LIST_NUMBER }
            ?.source()?.trimStart()?.takeWhile { it in '0'..'9' }
        val isFirst = node.parent?.children?.firstOrNull { it.type == MarkdownElementTypes.LIST_ITEM } === node
        val checkBox = node.children.firstOrNull { it.type == GFMTokenTypes.CHECK_BOX }?.source()
        val item = ItemScope(
            type = RichTextBlockType.ListItem(
                ordered = number != null,
                indent = context.listDepth,
                checked = checkBox?.let { 'x' in it || 'X' in it },
            ),
            number = if (isFirst || options.keepNumbers) number?.toIntOrNull() else null,
            context = context,
            textColumn = textColumnOf(node, markerLength = if (number != null) number.length + 1 else 1),
        )
        steps += Step(node = null, context, item)
        readLater(node.children, BlockContext(context.quote, item, context.listDepth + 1))
    }

    private fun readQuote(node: ASTNode, context: BlockContext) {
        val parent = context.quote
        if (parent != null && parent.depth >= MaxSpanDepth) {
            readLater(node.children, context)
            return
        }
        val alert = node.findChildOfType(GFMTokenTypes.ALERT_TITLE)
            ?.source()?.trim()?.removePrefix("[!")?.removeSuffix("]")?.takeIf { it.isNotBlank() }
            ?.let(::RichTextAlert)
        val inQuote = BlockContext(QuoteScope(parent, alert), context.item, context.listDepth)
        blocks.startQuote(context)
        steps += Step(node = null, context)
        val isEmpty = node.children.all { it.type in markerTokens || it.type == MarkdownTokenTypes.EOL }
        if (isEmpty && alert != null) blocks.add(RichTextBlock(), inQuote)
        // The title of an alert is a line of its own, and not an empty one.
        else readLater(node.children.dropWhile { it.type in markerTokens || it.type == MarkdownTokenTypes.EOL }, inQuote)
    }

    private fun readFence(node: ASTNode, context: BlockContext) {
        val language = node.findChildOfType(MarkdownTokenTypes.FENCE_LANG)?.source()?.trim()?.ifEmpty { null }
        val lines = codeFenceLines(node, document.text).map(formulas::restore)
        if (options.readMath && language.equals("math", ignoreCase = true)) {
            blocks.add(RichTextBlock(type = RichTextBlockType.Math(lines.joinToString("\n").trimFormula())), context)
        } else {
            blocks.addCode(language, lines, context)
        }
    }

    private fun readIndentedCode(node: ASTNode, context: BlockContext) {
        if (!options.readIndentedCode) {
            node.children.fastForEach {
                when (it.type) {
                    MarkdownTokenTypes.EOL -> blocks.endLine(context)
                    MarkdownTokenTypes.BLOCK_QUOTE -> Unit
                    else -> readPlain(it.source(), context)
                }
            }
            return
        }
        val lines = mutableListOf<String>()
        var line = ""
        node.children.fastForEach {
            when (it.type) {
                MarkdownTokenTypes.CODE_LINE -> {
                    // A formula in the code was taken out with all of its lines.
                    val source = it.source().split('\n').map { part -> part.withoutCodeIndent() }
                    lines += source.dropLast(1)
                    line = source.last()
                }
                MarkdownTokenTypes.EOL -> {
                    lines += line
                    line = ""
                }
            }
        }
        blocks.addCode(language = null, lines + line, context)
    }

    private fun String.withoutCodeIndent(): String {
        val spaces = take(CodeIndent).takeWhile { it == ' ' }.length
        return if (spaces < CodeIndent && getOrNull(spaces) == '\t') drop(spaces + 1) else drop(spaces)
    }

    private fun readHtml(node: ASTNode, context: BlockContext) {
        val html = buildString {
            node.children.fastForEach { if (it.type != MarkdownTokenTypes.BLOCK_QUOTE) append(it.source()) }
        }
        if (html.lineBreakEnd() > 0 && htmlDepth < MaxSpanDepth) {
            readLineBreaks(if (context.item != null) withoutIndentation(html) else html, context)
        } else {
            readHtml(html, context)
        }
    }

    /** [html] without the indentation of the lines below its first one, which would make code of them. */
    private fun withoutIndentation(html: String): String {
        val lines = html.split('\n')
        val indent = lines.drop(1).filter { it.isNotBlank() }.minOfOrNull { line -> line.indexOfFirst { it != ' ' && it != '\t' } }
        if (indent == null || indent == 0) return html
        return lines.mapIndexed { index, line -> if (index == 0) line else line.drop(indent) }.joinToString("\n")
    }

    /**
     * Export writes an empty paragraph as a line of its own with `<br>`. The lines below it belong to the HTML block
     * for the parser, but they are Markdown.
     */
    private fun readLineBreaks(html: String, context: BlockContext) {
        val part = StringBuilder()
        // A `<br>` with nothing after it on its line.
        var isBelowBreak = false

        fun readPart() {
            val markdown = part.toString().trim('\n')
            part.clear()
            if (markdown.isBlank()) return
            if (isBelowBreak) blocks.endLine(context)
            if (RichTextStateMarkdownParser.needsHtmlParser(markdown)) readHtml(markdown, context)
            else MarkdownDocumentReader.read(markdown, context, blocks, options, registry, htmlDepth + 1, references)
        }

        var fence: MarkdownFence? = null
        html.lineSequence().forEach { line ->
            val openFence = fence?.takeIf { !it.endsBefore(line) }
            fence = if (openFence == null) fenceOpenedBy(line) else openFence.takeIf { !it.isClosedBy(line) }
            var text = line
            var breakEnd = if (openFence == null) line.lineBreakEnd() else 0
            if (breakEnd > 0) {
                readPart()
                var textStart = 0
                while (breakEnd > 0) {
                    textStart = breakEnd
                    blocks.addEmptyParagraph(context)
                    breakEnd = line.lineBreakEnd(breakEnd)
                }
                text = line.substring(textStart)
                isBelowBreak = text.isBlank()
            }
            part.append(text).append('\n')
        }
        readPart()
    }

    private fun readHtml(html: String, context: BlockContext) {
        val paragraphs = RichTextStateHtmlParser.encode(html, registry, options.keepAlertTitles).richParagraphList
        paragraphs.fastForEach { paragraph ->
            // The size of a heading is not one of its text.
            val headingSize = paragraph.headingStyle.defaultSpanStyle.fontSize
            val (headings, spans) = paragraph.children.partition { it.spanStyle.fontSize.isSpecified && it.spanStyle.fontSize == headingSize }
            headings.fastForEach { resolveRelativeSizes(it.children, TextUnit.Unspecified) }
            resolveRelativeSizes(spans, TextUnit.Unspecified)
        }
        val blocksOfHtml = RichTextDocumentEncoder.encode(paragraphs, keepLinksOfCustomStyles = true).blocks
        // Nothing is left of a tag alone, such as `</div>`.
        if (blocksOfHtml.all { it.isEmptyParagraph() } && !EmptyParagraphTag.containsMatchIn(html)) return
        val startedLists = mutableSetOf<Int>()
        blocksOfHtml.fastForEachIndexed { index, block ->
            when {
                block.isEmptyParagraph() -> blocks.addEmptyParagraph(context, block.quote)
                else -> {
                    if (index > 0) blocks.endLine(context, endsItem = true)
                    blocks.add(block.trimmed().withLimitedDepth().withListStart(startedLists), context)
                }
            }
        }
    }

    /** A block has no spans around it, so the size `0.8.em` in a text of 20 sp has to be 16 sp. */
    private fun resolveRelativeSizes(spans: List<RichSpan>, around: TextUnit) {
        spans.fastForEach { span ->
            span.spanStyle = span.spanStyle.copy(fontSize = span.spanStyle.fontSize.within(around))
            resolveRelativeSizes(span.children, span.spanStyle.fontSize.takeIf { it.isSpecified } ?: around)
        }
    }

    /** HTML can open more lists than there are items. */
    private fun RichTextBlock.withLimitedDepth(): RichTextBlock {
        val item = type as? RichTextBlockType.ListItem ?: return copy(listDepth = minOf(listDepth, MaxSpanDepth))
        return if (item.indent < MaxSpanDepth) this else copy(type = item.copy(indent = MaxSpanDepth - 1))
    }

    /** The first item of a list says its number, or it would go on with the list above the HTML. */
    private fun RichTextBlock.withListStart(started: MutableSet<Int>): RichTextBlock {
        val item = type as? RichTextBlockType.ListItem
        started.removeAll { it >= (if (item?.ordered == true) item.indent + 1 else item?.indent ?: listDepth) }
        if (item?.ordered != true || !started.add(item.indent) || item.startNumber != null) return this
        return copy(type = item.copy(startNumber = 1))
    }

    private fun RichTextBlock.trimmed(): RichTextBlock {
        if (type is RichTextBlockType.CodeBlock) return this
        val start = text.indexOfFirst { !it.isWhitespace() }.coerceAtLeast(0)
        val end = text.indexOfLast { !it.isWhitespace() } + 1
        if (start == 0 && end == text.length) return this
        return copy(
            text = text.substring(start, maxOf(start, end)),
            spans = spans.mapNotNull { mark ->
                val first = maxOf(mark.range.first, start)
                val last = minOf(mark.range.last, end - 1)
                if (first <= last) mark.withRange(first - start..last - start) else null
            },
        )
    }

    private fun RichTextBlock.isEmptyParagraph() = type is RichTextBlockType.Paragraph && headingLevel == 0 && text.isEmpty()

    private fun readTable(node: ASTNode, context: BlockContext) {
        val header = node.findChildOfType(GFMElementTypes.HEADER)?.cells().orEmpty()
        val rows = node.children.filter { it.type == GFMElementTypes.ROW }.map { it.cells().take(header.size) }
        val alignments = node.children.firstOrNull { it.type == GFMTokenTypes.TABLE_SEPARATOR }?.source().orEmpty()
            .trim().trim('|').split('|').take(header.size)
            .map { column ->
                val line = column.trim()
                when {
                    line.length > 1 && line.startsWith(':') && line.endsWith(':') -> TextAlign.Center
                    line.startsWith(':') -> TextAlign.Start
                    line.endsWith(':') -> TextAlign.End
                    else -> TextAlign.Unspecified
                }
            }
        if (header.isNotEmpty() && fitsRichTextTable(header.size, rows)) {
            blocks.add(RichTextBlock(type = RichTextBlockType.Table(RichTextTable(header, rows, alignments))), context)
            return
        }
        // Text for a table that is mostly missing cells.
        (listOf(header) + rows).forEachIndexed { index, row ->
            if (index > 0) blocks.endLine(context)
            blocks.add(RichTextBlock(text = row.joinToString(" | ") { it.text.replace('\n', ' ') }), context)
        }
    }

    private fun ASTNode.cells(): List<RichTextTableCell> =
        children.filter { it.type == GFMTokenTypes.CELL }.map { cell ->
            val text = StringBuilder()
            val spans = cellInline.read(cell.children).flatMapIndexed { index, line ->
                if (index > 0) text.append('\n')
                val offset = text.length
                text.append(line.text)
                line.spans.map { it.withShiftedRange(offset) }
            }
            RichTextTableCell(text.toString(), spans)
        }
}

private const val CodeIndent = 4

private val LineBreakTag = Regex("\\s*<br\\s*/?>", RegexOption.IGNORE_CASE)
private val EmptyParagraphTag = Regex("<(?:p|br)[\\s/>]", RegexOption.IGNORE_CASE)

/** Where the `<br>` ends that is the next thing from [start], or 0. */
internal fun String.lineBreakEnd(start: Int = 0): Int = LineBreakTag.matchAt(this, start)?.range?.last?.plus(1) ?: 0

/** What only marks the structure around it. */
private val markerTokens = setOf(
    MarkdownTokenTypes.WHITE_SPACE,
    MarkdownTokenTypes.BLOCK_QUOTE,
    MarkdownTokenTypes.LIST_BULLET,
    MarkdownTokenTypes.LIST_NUMBER,
    GFMTokenTypes.CHECK_BOX,
    GFMTokenTypes.ALERT_TITLE,
)
