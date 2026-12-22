package com.mohamedrejeb.richeditor.parser.markdown

import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.util.fastForEach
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
import com.mohamedrejeb.richeditor.model.RichSpanStyleRegistry
import com.mohamedrejeb.richeditor.model.withRange
import com.mohamedrejeb.richeditor.parser.html.RichTextStateHtmlParser
import com.mohamedrejeb.richeditor.parser.utils.MaxSpanDepth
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
     * @param references the addresses of links by their name, from the Markdown around those blocks.
     */
    internal fun read(
        markdown: String,
        context: BlockContext,
        blocks: MarkdownBlocks,
        options: MarkdownReaderOptions,
        registry: RichSpanStyleRegistry,
        htmlDepth: Int = 0,
        references: Map<String, String> = emptyMap(),
    ) {
        val (text, formulas) = if (options.readMath) MarkdownFormulas.takeOut(markdown) else markdown to MarkdownFormulas.None
        val document = parseLenientMarkdown(text)
        MarkdownBlockReader(document, blocks, options, formulas, registry, htmlDepth, references).read(document.tree.children, context)
    }
}

@OptIn(ExperimentalRichTextApi::class)
private class MarkdownBlockReader(
    private val document: MarkdownDocument,
    private val blocks: MarkdownBlocks,
    private val options: MarkdownReaderOptions,
    private val formulas: MarkdownFormulas,
    private val registry: RichSpanStyleRegistry,
    private val htmlDepth: Int,
    referencesAround: Map<String, String>,
) {
    private val references = readReferences(document, referencesAround)
    private val inline = MarkdownInlineReader(document, options, references.urls, formulas, registry)
    private val cellInline = MarkdownInlineReader(document, options, references.urls, formulas, registry, isInCell = true)

    /** What is left to read: a [node], or the end of the list item [item] when the node is null. */
    private class Step(val node: ASTNode?, val context: BlockContext, val item: ItemScope? = null)

    // Not recursive: quotes and lists can nest as deep as the text is long.
    private val steps = mutableListOf<Step>()

    fun read(nodes: List<ASTNode>, context: BlockContext) {
        readLater(nodes, context)
        while (steps.isNotEmpty()) {
            val step = steps.removeAt(steps.lastIndex)
            if (step.node != null) readNode(step.node, step.context)
            else if (step.item != null) blocks.writeEmptyItem(step.item)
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
            if (options.keepBlankLines && index > 0 && line.text.isEmpty()) return@forEachIndexed
            blocks.add(block, context)
        }
    }

    private fun readHeading(node: ASTNode, level: Int, context: BlockContext) {
        val content = node.findChildOfType(MarkdownTokenTypes.ATX_CONTENT) ?: node.findChildOfType(MarkdownTokenTypes.SETEXT_CONTENT)
        readText(content?.children.orEmpty(), context, headingLevel = level)
    }

    private fun ASTNode.isTextInDocument(): Boolean {
        val label = referenceLabel(document) ?: return true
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
                if (it.type == MarkdownTokenTypes.EOL) blocks.endLine(context) else readPlain(it.source(), context)
            }
            return
        }
        val lines = mutableListOf<String>()
        var line = ""
        node.children.fastForEach {
            when (it.type) {
                MarkdownTokenTypes.CODE_LINE -> line = it.source().withoutCodeIndent()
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
        if (html.trimStart().startsWith(LineBreakTag) && htmlDepth < MaxSpanDepth) readLineBreaks(html, context)
        else readHtml(html, context)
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
            else MarkdownDocumentReader.read(markdown, context, blocks, options, registry, htmlDepth + 1, references.urls)
        }

        var fence: MarkdownFence? = null
        html.lineSequence().forEach { line ->
            val openFence = fence?.takeIf { !it.endsBefore(line) }
            fence = if (openFence == null) fenceOpenedBy(line) else openFence.takeIf { !it.isClosedBy(line) }
            var text = line
            if (openFence == null && line.trimStart().startsWith(LineBreakTag)) {
                readPart()
                while (text.trimStart().startsWith(LineBreakTag)) {
                    text = text.trimStart().removePrefix(LineBreakTag)
                    blocks.addEmptyParagraph(context)
                }
                isBelowBreak = text.isBlank()
            }
            part.append(text).append('\n')
        }
        readPart()
    }

    private fun readHtml(html: String, context: BlockContext) {
        val paragraphs = RichTextStateHtmlParser.encode(html, registry).richParagraphList
        RichTextDocumentEncoder.encode(paragraphs).blocks
            .dropWhile { it.isEmptyParagraph() }
            .dropLastWhile { it.isEmptyParagraph() }
            .forEachIndexed { index, block ->
                if (index > 0) blocks.endLine(context, endsItem = true)
                blocks.add(block.trimmed(), context)
            }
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

    private fun RichTextBlock.isEmptyParagraph() = type is RichTextBlockType.Paragraph && text.isEmpty()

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
private const val LineBreakTag = "<br>"

/** What only marks the structure around it. */
private val markerTokens = setOf(
    MarkdownTokenTypes.WHITE_SPACE,
    MarkdownTokenTypes.BLOCK_QUOTE,
    MarkdownTokenTypes.LIST_BULLET,
    MarkdownTokenTypes.LIST_NUMBER,
    GFMTokenTypes.CHECK_BOX,
    GFMTokenTypes.ALERT_TITLE,
)

/**
 * The addresses of links that stand apart from them, such as `[name]: https://example.com`.
 *
 * @property urls the addresses by their name.
 * @property used the names that a link has.
 */
private class MarkdownReferences(val urls: Map<String, String>, private val used: Set<String>) {
    fun isUsed(label: String): Boolean = referenceKey(label) in used
}

/** @param around the addresses of the document that this one is a part of. */
private fun readReferences(document: MarkdownDocument, around: Map<String, String>): MarkdownReferences {
    val urls = mutableMapOf<String, String>()
    val used = mutableSetOf<String>()
    val nodes = mutableListOf(document.tree)
    while (nodes.isNotEmpty()) {
        val node = nodes.removeAt(nodes.lastIndex)
        when (node.type) {
            MarkdownElementTypes.LINK_DEFINITION -> {
                val label = node.referenceLabel(document) ?: continue
                val url = node.findChildOfType(MarkdownElementTypes.LINK_DESTINATION)?.getTextInNode(document.text)?.toString() ?: continue
                // The first of two counts.
                if (!label.startsWith("[^")) urls.getOrPut(referenceKey(label)) { readMarkdownDestination(url) }
                continue
            }
            MarkdownElementTypes.FULL_REFERENCE_LINK, MarkdownElementTypes.SHORT_REFERENCE_LINK ->
                node.referenceLabel(document)?.let { used += referenceKey(it) }
        }
        for (index in node.children.indices.reversed()) nodes += node.children[index]
    }
    return MarkdownReferences(if (around.isEmpty()) urls else around + urls, used)
}

private fun ASTNode.referenceLabel(document: MarkdownDocument): String? =
    findChildOfType(MarkdownElementTypes.LINK_LABEL)?.getTextInNode(document.text)?.toString()
