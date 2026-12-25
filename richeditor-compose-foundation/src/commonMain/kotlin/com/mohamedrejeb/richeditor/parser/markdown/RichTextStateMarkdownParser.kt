package com.mohamedrejeb.richeditor.parser.markdown

import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.util.fastAll
import androidx.compose.ui.util.fastAny
import androidx.compose.ui.util.fastForEach
import androidx.compose.ui.util.fastForEachIndexed
import androidx.compose.ui.util.fastMap
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextDocument
import com.mohamedrejeb.richeditor.document.RichTextDocumentDecoder
import com.mohamedrejeb.richeditor.document.RichTextDocumentEncoder
import com.mohamedrejeb.richeditor.model.HeadingStyle
import com.mohamedrejeb.richeditor.model.RichSpan
import com.mohamedrejeb.richeditor.model.RichSpanStyle
import com.mohamedrejeb.richeditor.model.RichSpanStyleRegistry
import com.mohamedrejeb.richeditor.model.RichTextConfig
import com.mohamedrejeb.richeditor.model.RichTextFeature
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.paragraph.DividerText
import com.mohamedrejeb.richeditor.paragraph.MaxWrittenQuoteDepth
import com.mohamedrejeb.richeditor.paragraph.QuoteGroup
import com.mohamedrejeb.richeditor.paragraph.isDivider
import com.mohamedrejeb.richeditor.paragraph.isOnlyDivider
import com.mohamedrejeb.richeditor.paragraph.RichParagraph
import com.mohamedrejeb.richeditor.paragraph.codeBlockGroups
import com.mohamedrejeb.richeditor.paragraph.countListDepths
import com.mohamedrejeb.richeditor.paragraph.isLineBreakLine
import com.mohamedrejeb.richeditor.paragraph.nesting
import com.mohamedrejeb.richeditor.paragraph.openListDepth
import com.mohamedrejeb.richeditor.paragraph.plainText
import com.mohamedrejeb.richeditor.paragraph.quoteGroups
import com.mohamedrejeb.richeditor.paragraph.type.CodeBlock
import com.mohamedrejeb.richeditor.paragraph.type.ConfigurableListLevel
import com.mohamedrejeb.richeditor.paragraph.type.DefaultParagraph
import com.mohamedrejeb.richeditor.paragraph.type.OrderedList
import com.mohamedrejeb.richeditor.paragraph.type.ParagraphType
import com.mohamedrejeb.richeditor.paragraph.type.UnorderedList
import com.mohamedrejeb.richeditor.paragraph.updateListItemBlocks
import com.mohamedrejeb.richeditor.parser.RichTextStateParser
import com.mohamedrejeb.richeditor.parser.html.htmlBlockElements
import com.mohamedrejeb.richeditor.parser.html.skippedHtmlElements

internal object RichTextStateMarkdownParser : RichTextStateParser<String> {

    @OptIn(ExperimentalRichTextApi::class)
    override fun encode(input: String): RichTextState =
        encode(input, RichSpanStyleRegistry())

    /**
     * Parses [input] resolving custom spans in inline HTML through [registry], which should
     * be the target state's [RichTextState.spanStyleRegistry]. [features] are the ones of that state.
     */
    @OptIn(ExperimentalRichTextApi::class)
    fun encode(
        input: String,
        registry: RichSpanStyleRegistry,
        features: Set<RichTextFeature> = RichTextFeature.All,
    ): RichTextState =
        RichTextState(
            initialRichParagraphList = RichTextDocumentDecoder.decode(
                document = MarkdownDocumentReader.read(
                    markdown = input,
                    options = MarkdownReaderOptions.forEditor(features),
                    registry = registry,
                ),
                nestSpans = true,
            ),
        )

    @OptIn(ExperimentalRichTextApi::class)
    override fun decode(richTextState: RichTextState): String =
        // By way of the document, which knows one form for spans that look the same but nest in another way.
        write(
            RichTextDocumentDecoder.decode(
                document = RichTextDocument(
                    RichTextDocumentEncoder.encode(
                        paragraphs = richTextState.richParagraphList,
                        keepLinksOfCustomStyles = true,
                        keepUnknownBlocks = false,
                    ).blocks
                        .map { it.copy(spans = MarkdownInlineWriter.writableMarks(it.text, it.spans, isHeading = it.headingLevel > 0)) },
                ),
                nestSpans = true,
            ),
        )

    /** What a quote or a formula is in the paragraphs around it: one block with the [lines] of all that is in it. */
    private class BlockLines(val lines: List<String>) : ParagraphType {
        override fun getStyle(config: RichTextConfig) = ParagraphStyle()
        override val startRichSpan = RichSpan(paragraph = RichParagraph())
        override fun getNextParagraphType(): ParagraphType = DefaultParagraph()
        override fun copy(): ParagraphType = this
    }

    private fun write(paragraphs: List<RichParagraph>): String {
        if (paragraphs.fastAll { it.quote == null }) return writeLines(paragraphs)
        paragraphs.leaveQuotesPastLimit()
        paragraphs.updateListItemBlocks()
        val quotes = paragraphs.quoteGroups(MaxWrittenQuoteDepth)
        quotes.countListDepths(paragraphs)
        // In a quote the levels of its lists start again.
        paragraphs.fastForEachIndexed { index, paragraph ->
            val listDepth = quotes[index].lastOrNull()?.listDepth ?: 0
            paragraph.listDepth = (paragraph.listDepth - listDepth).coerceAtLeast(0)
            (paragraph.type as? ConfigurableListLevel)?.let { it.level = (it.level - listDepth).coerceAtLeast(1) }
        }
        return writeLines(paragraphs.withQuoteLines(quotes, depth = 0))
    }

    /**
     * Each line starts with the marks of all quotes it is in. For many short lines that are deep in them, that would be a
     * hundred times the text, so past a limit the rest is written without quotes.
     */
    private fun List<RichParagraph>.leaveQuotesPastLimit() {
        var room = 1_000_000
        var start = 0
        while (start < size) {
            // The lines of a formula stay together.
            val source = (this[start].type as? CodeBlock)?.source
            var end = start + 1
            while (source != null && end < size && (this[end].type as? CodeBlock).let { it?.source === source && !it.isBlockStart }) end++
            val lines = subList(start, end)
            val depth = minOf(lines.first().quote?.depth ?: 0, MaxWrittenQuoteDepth)
            // Once it is used up it stays so.
            if (depth > 20 && room >= 0) room -= (depth * 2 - 40) * lines.sumOf { it.plainText().lines().size }
            if (room < 0) lines.fastForEach { it.quote = null }
            start = end
        }
    }

    /** These paragraphs, which are in [depth] quotes, with one in place of each quote in them. */
    private fun List<RichParagraph>.withQuoteLines(quotes: List<List<QuoteGroup>>, depth: Int): List<RichParagraph> {
        val result = mutableListOf<RichParagraph>()
        var index = 0
        while (index < size) {
            val quote = quotes[index].getOrNull(depth)
            if (quote == null) {
                result += this[index++]
                continue
            }
            val start = index
            while (index < size && quotes[index].getOrNull(depth) === quote) index++
            val text = writeLines(subList(start, index).withQuoteLines(quotes.subList(start, index), depth + 1), isInQuote = true).lines()
            val title = quote.alert?.markdownTitle()
            val lines = if (title != null) listOf(title) + text else listOf(escapeAlertTitle(text.first())) + text.drop(1)
            result += RichParagraph(
                type = BlockLines(lines.fastMap { if (it.isEmpty()) ">" else "> $it" }),
                listDepth = (quote.listDepth ?: 0) - (quotes[start].getOrNull(depth - 1)?.listDepth ?: 0),
            )
        }
        return result
    }

    /** These paragraphs with one in place of each block that is shown as its source. */
    private fun List<RichParagraph>.withSourceLines(): List<RichParagraph> {
        if (fastAll { (it.type as? CodeBlock)?.source == null }) return this
        val result = mutableListOf<RichParagraph>()
        var index = 0
        codeBlockGroups().fastForEach { group ->
            val source = (this[group.first].type as CodeBlock).source ?: return@fastForEach
            result += subList(index, group.first)
            result += RichParagraph(type = BlockLines(source.markdownLines()), listDepth = this[group.first].listDepth)
            index = group.last + 1
        }
        result += subList(index, size)
        return result
    }

    private fun writeLines(allParagraphs: List<RichParagraph>, isInQuote: Boolean = false): String {
        val paragraphs = allParagraphs.withSourceLines()
        val builder = StringBuilder()
        paragraphs.linesAboveBlocksToBlocks()

        var useLineBreak = false
        // A line with only <br> starts an HTML block, which goes on up to an empty line.
        var isInHtmlBlock = false
        var htmlBlockTextStart = 0
        // How far the line that started it is indented, and so the items it can be in.
        var htmlBlockIndent = 0

        val codeGroups = paragraphs.codeBlockGroups().associateBy { it.first }
        val tagEndsBelow = tagEndsBelow(paragraphs, isInQuote)
        val mathParagraphs = mathParagraphs(paragraphs, tagEndsBelow)
        val hasMath = hasFormulaBelow(paragraphs)
        val hasCode = hasCodeAround(paragraphs)
        val listIndents = listIndentation(paragraphs)

        paragraphs.fastForEachIndexed { index, richParagraph ->
            val codeBlock = richParagraph.type as? CodeBlock
            if (codeBlock != null) {
                val group = codeGroups[index]
                if (group != null) {
                    if (isInHtmlBlock) builder.insert(htmlBlockTextStart, "\n")
                    // A carriage return alone ends a line for Markdown too, and each line needs the indent and the marks of its quotes.
                    val code = group.joinToString("\n") { paragraphs[it].plainText() }.lines().joinToString("\n")
                    val fence = fenceFor(code)
                    val indent = " ".repeat(listIndents[index])
                    builder.append(indent).append(fence).append(codeBlock.language.asFenceLanguage()).append('\n')
                    code.split('\n').fastForEach { line ->
                        if (line.isNotEmpty()) builder.append(indent)
                        builder.append(line).append('\n')
                    }
                    builder.append(indent).append(fence)
                    if (group.last < paragraphs.lastIndex) {
                        builder.appendLine()
                        if (paragraphs[group.last + 1].type !is CodeBlock) builder.appendLine()
                    }
                }
                useLineBreak = false
                isInHtmlBlock = false
                return@fastForEachIndexed
            }

            val block = richParagraph.type as? BlockLines
            if (block != null) {
                // Without an empty line the text below would be a part of the block.
                if (builder.isNotEmpty() && !builder.endsWith("\n\n")) builder.appendLine()
                val indent = " ".repeat(listIndents[index])
                block.lines.joinTo(builder, separator = "\n") { if (it.isEmpty()) it else indent + it }
                if (index < paragraphs.lastIndex) builder.append("\n\n")
                useLineBreak = false
                isInHtmlBlock = false
                return@fastForEachIndexed
            }

            if (richParagraph.isOnlyDivider) {
                val above = paragraphs.getOrNull(index - 1)
                // Right below a line of text, dashes would make it a heading. A line that is only a <br> starts an
                // HTML block, which would run on into the divider without a blank line.
                if (isInHtmlBlock) builder.insert(htmlBlockTextStart, "\n")
                val isBelowText = above != null && !above.isBlank() && !above.isDivider && above.type !is CodeBlock
                builder.append(" ".repeat(listIndents[index])).append(if (isBelowText) "***" else DividerText)
                if (index < paragraphs.lastIndex) builder.appendLine()
                useLineBreak = false
                isInHtmlBlock = false
                return@fastForEachIndexed
            }

            val lineStart = builder.length
            // Append paragraph start text
            builder.appendParagraphStartText(richParagraph, indent = listIndents[index])

            // Read the heading prefix from the first-class field rather than fingerprinting
            // the first child's SpanStyle.
            if (richParagraph.headingStyle != HeadingStyle.Normal) {
                builder.append(richParagraph.headingStyle.markdownPrefix)
            }

            val isHeading = richParagraph.headingStyle != HeadingStyle.Normal
            val isBlank = richParagraph.isBlank()
            val content = MarkdownInlineWriter.write(
                spans = richParagraph.children,
                isHeading = isHeading,
                isListItem = richParagraph.type.isList(),
                isMath = index in mathParagraphs,
                hasTagEndBelow = tagEndsBelow[index],
                isInHtmlBlock = isInHtmlBlock,
                hasMathBelow = hasMath[index],
                hasCodeAround = hasCode[index],
            )
            // Code, labels and addresses are not escaped, so a tag in one would be live in an HTML block. Import reads
            // an empty line right below the <br> as nothing, and it ends the block.
            if (isInHtmlBlock && LiveTagStart.containsMatchIn(content)) {
                builder.insert(htmlBlockTextStart, "\n")
                isInHtmlBlock = false
            }
            val text = content.trimStart(' ', '\t')
            // Import drops the spaces a paragraph starts with, but reads four of them as code. Below
            // the first line it can also double two of them. In front of the text of an item they count
            // as its marker, and what is nested in it would have to be indented further.
            val keepsIndent = !richParagraph.type.isList() && (isBlank || content.length - text.length < (if (index == 0) 4 else 2) &&
                '\t' !in content.take(content.length - text.length))
            // The empty lines around such a block are syntax, and so are those at the start of a quote.
            val isBesideBlock = !richParagraph.type.isList() && (isInQuote && index == 0 ||
                paragraphs.getOrNull(index - 1)?.type is BlockLines || paragraphs.getOrNull(index + 1)?.type is BlockLines)
            val isEmptyLine = isBlank && !isHeading
            val isLineBreak = isEmptyLine && (useLineBreak || isBesideBlock)
            // Behind four spaces a `<br>` would be code.
            if (!isLineBreak) builder.append(if (keepsIndent) content else text)

            // Append line break if needed
            if (isLineBreak) {
                htmlBlockIndent = if (richParagraph.listDepth > 0) listIndents[index] else 0
                builder.append(" ".repeat(htmlBlockIndent)).append("<br>")
            }

            // The first paragraph below the marker is the text of the item, so an empty item has to say that it is empty.
            val below = paragraphs.getOrNull(index + 1)
            val isEmptyItem = isBlank && richParagraph.type.isList() && below != null &&
                !below.type.isList() && !below.isLineBreakLine && below.nesting >= richParagraph.openListDepth
            if (isEmptyItem) {
                // Right behind the marker of the item.
                htmlBlockIndent = listIndents[index] + 1
                if (!isLineBreak) builder.append("<br>")
            }

            useLineBreak = isEmptyLine
            val startsHtmlBlock = (isLineBreak || isEmptyItem) && !isHeading
            // Only spaces and tabs make an empty line, not the marker of an empty item or another kind of space.
            isInHtmlBlock = startsHtmlBlock ||
                (isInHtmlBlock && (lineStart until builder.length).any { builder[it] != ' ' && builder[it] != '\t' })

            if (index < paragraphs.lastIndex) {
                // Append new line
                builder.appendLine()
                if (startsHtmlBlock) htmlBlockTextStart = builder.length

                // CommonMark requires a list block to be preceded by a blank line when it
                // follows a non-list paragraph; otherwise a lone `-` underneath a non-empty
                // line is parsed as a setext H2 underline (turning the paragraph into a
                // heading and dropping the list). See #441.
                val nextParagraph = paragraphs[index + 1]
                // An HTML block in an item ends with the item, but one that is not indented goes on.
                if (
                    nextParagraph.type.isList() && nextParagraph.nesting < richParagraph.listDepth &&
                    listIndents[index + 1] < htmlBlockIndent
                ) isInHtmlBlock = false
                val isBreakAboveList = isLineBreak && isInHtmlBlock && nextParagraph.type.isList()
                if (
                    !isBlank &&
                    !richParagraph.type.isList() &&
                    nextParagraph.type.isList() &&
                    (isInHtmlBlock || !nextParagraph.canFollowBlockInItem(richParagraph))
                ) {
                    builder.appendLine()
                    isInHtmlBlock = false
                }
                // A <br> line is an HTML block that would run on into the fence or the list without a blank line.
                if ((!isBlank || isLineBreak || isEmptyItem) && nextParagraph.type is CodeBlock || isBreakAboveList) {
                    builder.appendLine()
                    isInHtmlBlock = false
                }
            }
        }

        return builder.toString()
    }

    /** A tag other than the ones that export writes itself. */
    private val LiveTagStart = Regex("<(?!/?u>|br>)(?=[A-Za-z/!?])")

    /**
     * How many spaces go in front of each paragraph. A code block between list items is indented like
     * the item below it when that one is nested, or it would end the list the item belongs to.
     */
    private fun listIndentation(paragraphs: List<RichParagraph>): IntArray {
        val indents = IntArray(paragraphs.size)
        // The items the next one can nest in, outermost first.
        val openItems = mutableListOf<OpenListItem>()
        var isAfterEmptyLine = false
        var isAfterBlank = false
        paragraphs.fastForEachIndexed { index, paragraph ->
            val type = paragraph.type
            val isBlank = paragraph.isBlank()
            when {
                // It has an empty line below it.
                type is CodeBlock -> {
                    if (paragraph.listDepth > 0) indents[index] = openItems.indentOfBlock(paragraph)
                    isAfterEmptyLine = true
                    isAfterBlank = false
                    return@fastForEachIndexed
                }
                type is BlockLines -> {
                    indents[index] = openItems.indentOfBlock(paragraph)
                    isAfterEmptyLine = true
                    // An empty paragraph below it is written as <br>.
                    isAfterBlank = true
                    return@fastForEachIndexed
                }
                type is ConfigurableListLevel -> {
                    while (openItems.isNotEmpty() && openItems.last().level > type.level) openItems.removeAt(openItems.lastIndex)
                    val sibling = openItems.lastOrNull()?.takeIf { it.level == type.level }
                    if (sibling != null) openItems.removeAt(openItems.lastIndex)
                    // An item is one step below the one above it, whatever their levels are.
                    val indent = sibling?.indent ?: openItems.lastOrNull()?.childIndent ?: 0
                    val markerLength = if (type is OrderedList) "${type.number}. ".length else 2
                    openItems += OpenListItem(type.level, indent, childIndent = indent + maxOf(ListIndent, markerLength))
                    indents[index] = indent
                }
                paragraph.listDepth > 0 -> indents[index] = openItems.indentOfBlock(paragraph)
                // Text below an empty line ends the list. So does the second empty paragraph in a
                // row, which is written as <br>, a heading and a divider.
                paragraph.headingStyle != HeadingStyle.Normal || paragraph.isDivider || (if (isBlank) isAfterBlank else isAfterEmptyLine) ->
                    openItems.clear()
            }
            // Text below a heading or a divider does not continue its item.
            isAfterEmptyLine = isBlank || paragraph.headingStyle != HeadingStyle.Normal || paragraph.isDivider
            isAfterBlank = isBlank
        }

        var indentBelow = 0
        for (index in paragraphs.indices.reversed()) {
            val paragraph = paragraphs[index]
            when {
                paragraph.type is CodeBlock && paragraph.listDepth == 0 -> indents[index] = indentBelow
                // An empty line does not end a list.
                paragraph.type.isList() || paragraph.type is BlockLines || !paragraph.isBlank() -> indentBelow = indents[index]
            }
        }
        return indents
    }

    /**
     * Whether this item is read as one right below the text of [block], a block in a list item. A marker without
     * text that is indented as far as the block is read as a part of it.
     */
    private fun RichParagraph.canFollowBlockInItem(block: RichParagraph): Boolean =
        block.listDepth > 0 && (nesting < block.listDepth || isNotBlank() && (type as? OrderedList)?.number.let { it == null || it == 1 })

    /** Leaves the items open that the block is in. */
    private fun MutableList<OpenListItem>.indentOfBlock(paragraph: RichParagraph): Int {
        while (isNotEmpty() && last().level > paragraph.listDepth) removeAt(lastIndex)
        return lastOrNull()?.childIndent ?: 0
    }

    /** @property childIndent the indentation of the items nested in this one. */
    private class OpenListItem(val level: Int, val indent: Int, val childIndent: Int)

    // CommonMark nests below `- ` from two spaces and below `1. ` from three.
    private const val ListIndent = 4

    private fun ParagraphType.isList(): Boolean =
        this is OrderedList || this is UnorderedList

    /** Whether [html] has something the Markdown parser drops: a link, an image, code, a token or a style. */
    internal fun needsHtmlParser(html: String): Boolean {
        val unpairedBackticks = mutableSetOf<Int>()
        var isLineStart = true
        var index = 0
        while (index < html.length) {
            when (html[index]) {
                '\n' -> isLineStart = true
                ' ', '\t' -> Unit
                // `\<a ` is text.
                '\\' -> {
                    isLineStart = false
                    index++
                }
                // So is `<a ` in a code span.
                '`' -> {
                    isLineStart = false
                    var end = index
                    while (end < html.length && html[end] == '`') end++
                    val length = end - index
                    val close = if (length in unpairedBackticks) -1 else html.backtickRunIndex(length, end)
                    if (close < 0) unpairedBackticks += length
                    index = if (close < 0) end else close + length
                    continue
                }
                '<' -> {
                    var end = index + 1
                    while (end < html.length && html[end] != '>' && html[end] != '<') end++
                    val tag = html.substring(index, minOf(end + 1, html.length))
                    val isTag = html.getOrNull(end) == '>' && tag[1].isLetter()
                    if (isTag && (HtmlOnlyTag.containsMatchIn(tag) || (!isLineStart && HtmlBlockTag.matchesAt(tag, 0)))) return true
                    isLineStart = false
                }
                else -> isLineStart = false
            }
            index++
        }
        return false
    }

    private val HtmlOnlyTag = Regex("^<(a|img)\\s|^<code|\\s(style|data-trigger)=", RegexOption.IGNORE_CASE)

    // At the start of a line the Markdown parser hands it over itself.
    private val HtmlBlockTag = Regex("<(${(htmlBlockElements + skippedHtmlElements).joinToString("|")})[\\s/>]", RegexOption.IGNORE_CASE)

    /**
     * For each paragraph, whether a `>` follows in the lines below it that belong to the same Markdown paragraph. In a
     * quote each line starts with one.
     */
    private fun tagEndsBelow(paragraphs: List<RichParagraph>, isInQuote: Boolean): List<Boolean> {
        var isBelow = false
        return paragraphs.asReversed().map { paragraph ->
            val text = paragraph.plainText()
            if (text.isBlank()) isBelow = false
            isBelow.also { if ('>' in text || isInQuote && text.isNotBlank()) isBelow = true }
        }.asReversed()
    }

    /**
     * For each paragraph, whether a formula is in it or in the lines below it that belong to the same Markdown paragraph.
     * Then a `$` in its text could start another one.
     */
    private fun hasFormulaBelow(paragraphs: List<RichParagraph>): BooleanArray {
        val result = BooleanArray(paragraphs.size)
        for (index in paragraphs.indices.reversed()) {
            val paragraph = paragraphs[index]
            val isBelow = result.getOrElse(index + 1) { false } && !paragraph.isBlank()
            result[index] = isBelow || paragraph.children.fastAny { it.hasFormula() }
        }
        return result
    }

    /**
     * For each paragraph, whether a code span is in it or in the lines beside it. A reader without formulas could pair a
     * backtick in a formula with one of the code, and the code would be read as Markdown.
     */
    private fun hasCodeAround(paragraphs: List<RichParagraph>): BooleanArray {
        val result = BooleanArray(paragraphs.size)
        var start = 0
        while (start < paragraphs.size) {
            var end = start
            while (end < paragraphs.size && !paragraphs[end].isBlockOfLines()) end++
            result.fill(paragraphs.subList(start, end).fastAny { line -> line.children.fastAny { it.hasCodeSpan() } }, start, end)
            start = end + 1
        }
        return result
    }

    private fun RichParagraph.isBlockOfLines(): Boolean = type is CodeBlock || type is BlockLines || isDivider

    private fun RichSpan.hasCodeSpan(): Boolean = richSpanStyle is RichSpanStyle.Code || children.fastAny { it.hasCodeSpan() }

    private fun RichSpan.hasFormula(): Boolean = richSpanStyle === FormulaStyle || children.fastAny { it.hasFormula() }

    /** The paragraphs of formulas with their `$$` on lines of their own. */
    private fun mathParagraphs(paragraphs: List<RichParagraph>, tagEndsBelow: List<Boolean>): Set<Int> {
        val result = mutableSetOf<Int>()
        var start = -1
        paragraphs.fastForEachIndexed { index, paragraph ->
            val isText = paragraph.type is DefaultParagraph && paragraph.headingStyle == HeadingStyle.Normal
            when {
                !isText || paragraph.isBlank() -> start = -1
                paragraph.plainText().trim() != "$$" -> Unit
                start < 0 -> start = index
                else -> {
                    // Another block or a code span in between ends the formula, and what follows is read as Markdown.
                    val isFormula = (start + 1 until index).all {
                        MarkdownTextEscaper(paragraphs[it].plainText(), hasTagEndBelow = tagEndsBelow[it]).canBeInFormula()
                    }
                    if (isFormula) for (i in start..index) result += i
                    start = -1
                }
            }
        }
        return result
    }

    /**
     * A line below a `<br>` in an item is written without an indent, which ends the item. So one that has a block of
     * the item below it is written as a block too.
     */
    private fun List<RichParagraph>.linesAboveBlocksToBlocks() {
        var level = 0
        var firstLine = -1
        fastForEachIndexed { index, paragraph ->
            val type = paragraph.type
            when {
                type is ConfigurableListLevel -> level = type.level
                paragraph.isLineBreakLine && paragraph.listDepth == 0 && level > 0 -> {
                    if (firstLine == -1) firstLine = index
                    return@fastForEachIndexed
                }
                else -> {
                    if (firstLine != -1 && paragraph.listDepth > 0) subList(firstLine, index).fastForEach {
                        it.isFromLineBreak = false
                        it.listDepth = level
                    }
                    level = 0
                }
            }
            firstLine = -1
        }
    }

    private fun StringBuilder.appendParagraphStartText(paragraph: RichParagraph, indent: Int) {
        when (val type = paragraph.type) {
            is OrderedList ->
                append(" ".repeat(indent) + "${type.number}. ")

            is UnorderedList ->
                append(" ".repeat(indent) + "- ")

            else ->
                if (paragraph.listDepth > 0 && !paragraph.isBlank()) append(" ".repeat(indent))
        }
        when ((paragraph.type as? ConfigurableListLevel)?.checked) {
            true -> append("[x] ")
            false -> append("[ ] ")
            null -> Unit
        }
    }

    /**
     * Parses a link destination of the form `trigger:<triggerId>:<id>` into a [RichSpanStyle.Token].
     * Returns `null` if the destination doesn't match the token shape.
     */
    @OptIn(ExperimentalRichTextApi::class)
    internal fun parseTokenDestination(
        destination: String,
        label: String,
    ): RichSpanStyle.Token? {
        if (!destination.startsWith(TokenDestinationPrefix)) return null
        val payload = destination.removePrefix(TokenDestinationPrefix)
        val separatorIndex = payload.indexOf(':')
        if (separatorIndex <= 0) return null
        val triggerId = payload.substring(0, separatorIndex)
        val id = payload.substring(separatorIndex + 1)
        if (triggerId.isEmpty() || id.isEmpty()) return null
        return RichSpanStyle.Token(
            triggerId = triggerId,
            id = id,
            label = label,
        )
    }

    internal const val TokenDestinationPrefix = "trigger:"
}
