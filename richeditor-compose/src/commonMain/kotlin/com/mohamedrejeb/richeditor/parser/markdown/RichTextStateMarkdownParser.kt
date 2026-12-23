package com.mohamedrejeb.richeditor.parser.markdown

import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.util.fastForEach
import androidx.compose.ui.util.fastForEachIndexed
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextDocumentDecoder
import com.mohamedrejeb.richeditor.model.HeadingStyle
import com.mohamedrejeb.richeditor.model.RichSpan
import com.mohamedrejeb.richeditor.model.RichSpanStyle
import com.mohamedrejeb.richeditor.model.RichSpanStyleRegistry
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.paragraph.DividerText
import com.mohamedrejeb.richeditor.paragraph.isDivider
import com.mohamedrejeb.richeditor.paragraph.isOnlyDivider
import com.mohamedrejeb.richeditor.paragraph.RichParagraph
import com.mohamedrejeb.richeditor.paragraph.codeBlockGroups
import com.mohamedrejeb.richeditor.paragraph.isLineBreakLine
import com.mohamedrejeb.richeditor.paragraph.nesting
import com.mohamedrejeb.richeditor.paragraph.openListDepth
import com.mohamedrejeb.richeditor.paragraph.plainText
import com.mohamedrejeb.richeditor.paragraph.type.CodeBlock
import com.mohamedrejeb.richeditor.paragraph.type.ConfigurableListLevel
import com.mohamedrejeb.richeditor.paragraph.type.DefaultParagraph
import com.mohamedrejeb.richeditor.paragraph.type.OrderedList
import com.mohamedrejeb.richeditor.paragraph.type.ParagraphType
import com.mohamedrejeb.richeditor.paragraph.type.UnorderedList
import com.mohamedrejeb.richeditor.parser.RichTextStateParser
import com.mohamedrejeb.richeditor.parser.html.htmlBlockElements
import com.mohamedrejeb.richeditor.parser.html.skippedHtmlElements

internal object RichTextStateMarkdownParser : RichTextStateParser<String> {

    @OptIn(ExperimentalRichTextApi::class)
    override fun encode(input: String): RichTextState =
        encode(input, RichSpanStyleRegistry())

    /**
     * Parses [input] resolving custom spans in inline HTML through [registry], which should
     * be the target state's [RichTextState.spanStyleRegistry]. [keepAlertTitles] is for the HTML in it,
     * see [RichTextStateHtmlParser.encode].
     */
    @OptIn(ExperimentalRichTextApi::class)
    fun encode(
        input: String,
        registry: RichSpanStyleRegistry,
        keepAlertTitles: Boolean = false,
    ): RichTextState =
        RichTextState(
            initialRichParagraphList = RichTextDocumentDecoder.decode(
                document = MarkdownDocumentReader.read(
                    markdown = input,
                    options = if (keepAlertTitles) MarkdownReaderOptions.EditorWithoutQuotes else MarkdownReaderOptions.Editor,
                    registry = registry,
                ),
                nestSpans = true,
            ),
        )

    override fun decode(richTextState: RichTextState): String {
        val builder = StringBuilder()

        var useLineBreak = false
        // A line with only <br> starts an HTML block, which goes on up to an empty line.
        var isInHtmlBlock = false

        val codeGroups = richTextState.richParagraphList.toList().codeBlockGroups()
        val tagEndsBelow = tagEndsBelow(richTextState.richParagraphList)
        val mathParagraphs = mathParagraphs(richTextState.richParagraphList, tagEndsBelow)
        val listIndents = listIndentation(richTextState.richParagraphList)

        richTextState.richParagraphList.fastForEachIndexed { index, richParagraph ->
            val codeBlock = richParagraph.type as? CodeBlock
            if (codeBlock != null) {
                val paragraphs = richTextState.richParagraphList
                val group = codeGroups.first { index in it }
                if (index == group.first) {
                    val code = group.joinToString("\n") { paragraphs[it].plainText() }
                    val fence = fenceFor(code)
                    val indent = " ".repeat(listIndents[index])
                    builder.append(indent).append(fence).append(codeBlock.language.orEmpty()).append('\n')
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

            if (richParagraph.isOnlyDivider) {
                val above = richTextState.richParagraphList.getOrNull(index - 1)
                // Right below a line of text, dashes would make it a heading. A line that is only a <br> starts an
                // HTML block, which would run on into the divider without a blank line.
                if (isInHtmlBlock) builder.appendLine()
                val isBelowText = above != null && !above.isBlank() && !above.isDivider && above.type !is CodeBlock
                builder.append(" ".repeat(listIndents[index])).append(if (isBelowText) "***" else DividerText)
                if (index < richTextState.richParagraphList.lastIndex) builder.appendLine()
                useLineBreak = false
                isInHtmlBlock = false
                return@fastForEachIndexed
            }

            // Append paragraph start text
            builder.appendParagraphStartText(richParagraph, indent = listIndents[index])

            // Read the heading prefix from the first-class field rather than fingerprinting
            // the first child's SpanStyle.
            if (richParagraph.headingStyle != HeadingStyle.Normal) {
                builder.append(richParagraph.headingStyle.markdownPrefix)
            }

            // Append paragraph children. Inside a heading paragraph the heading defaults already
            // imply bold/font-size/etc., so suppress redundant ** formatting on heading-implied
            // attributes.
            val isHeading = richParagraph.headingStyle != HeadingStyle.Normal
            val escaper = MarkdownTextEscaper(
                text = buildString { richParagraph.children.fastForEach { appendSpanText(it) } },
                isHeading = isHeading,
                isListItem = richParagraph.type.isList(),
                isMath = index in mathParagraphs,
                hasTagEndBelow = tagEndsBelow[index],
                isInHtmlBlock = isInHtmlBlock,
                isOneSpan = richParagraph.children.size == 1 && richParagraph.children[0].children.isEmpty(),
            )
            val isBlank = richParagraph.isBlank()
            val spans = MarkdownSpans()
            richParagraph.children.fastForEach { richSpan ->
                val isLineStart = escaper.isPlainSoFar(spans.text)
                spans.append(decodeRichSpanToMarkdown(richSpan, escaper, isHeading = isHeading, isLineStart = isLineStart, isParagraphBlank = isBlank))
            }
            val content = spans.text
            val text = content.trimStart(' ', '\t')
            // Import drops the spaces a paragraph starts with, but reads four of them as code. Below
            // the first line it can also double two of them. In front of the text of an item they count
            // as its marker, and what is nested in it would have to be indented further.
            val keepsIndent = !richParagraph.type.isList() && (isBlank || content.length - text.length < (if (index == 0) 4 else 2) &&
                '\t' !in content.take(content.length - text.length))
            builder.append(if (keepsIndent) content else text)

            // Append line break if needed
            val isLineBreak = useLineBreak && isBlank

            if (isLineBreak) {
                if (richParagraph.listDepth > 0) builder.append(" ".repeat(listIndents[index]))
                builder.append("<br>")
            }

            // The first paragraph below the marker is the text of the item, so an empty item has to say that it is empty.
            val below = richTextState.richParagraphList.getOrNull(index + 1)
            val isEmptyItem = isBlank && richParagraph.type.isList() && below != null &&
                !below.type.isList() && !below.isLineBreakLine && below.nesting >= richParagraph.openListDepth
            if (isEmptyItem) builder.append("<br>")

            useLineBreak = isBlank
            isInHtmlBlock = isLineBreak || isEmptyItem || (isInHtmlBlock && !isBlank)

            if (index < richTextState.richParagraphList.lastIndex) {
                // Append new line
                builder.appendLine()

                // CommonMark requires a list block to be preceded by a blank line when it
                // follows a non-list paragraph; otherwise a lone `-` underneath a non-empty
                // line is parsed as a setext H2 underline (turning the paragraph into a
                // heading and dropping the list). See #441.
                val nextParagraph = richTextState.richParagraphList[index + 1]
                // An HTML block in an item ends with the item.
                if (nextParagraph.type.isList() && nextParagraph.nesting < richParagraph.listDepth) isInHtmlBlock = false
                val isBreakAboveList = isLineBreak && nextParagraph.type.isList() && nextParagraph.nesting >= richParagraph.listDepth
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
                paragraph.type.isList() || !paragraph.isBlank() -> indentBelow = indents[index]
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

    /** For each paragraph, whether a `>` follows in the lines below it that belong to the same Markdown paragraph. */
    private fun tagEndsBelow(paragraphs: List<RichParagraph>): List<Boolean> {
        var isBelow = false
        return paragraphs.asReversed().map { paragraph ->
            val text = paragraph.plainText()
            if (text.isBlank()) isBelow = false
            isBelow.also { if ('>' in text) isBelow = true }
        }.asReversed()
    }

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

    private fun StringBuilder.appendSpanText(richSpan: RichSpan) {
        append(richSpan.text)
        richSpan.children.fastForEach { appendSpanText(it) }
    }

    /**
     * @property opens the markers that [text] starts with, the outer one first.
     * @property closes the markers that [text] ends with, also the outer one first.
     */
    private class SpanMarkdown(
        val text: String,
        val opens: List<String> = emptyList(),
        val closes: List<String> = emptyList(),
    )

    /** Spans in a row. `**a****b**` is not read as bold, so the same markers do not close and open again between two of them. */
    private class MarkdownSpans(first: String = "") {
        val text = StringBuilder(first)
        var opens = emptyList<String>()
            private set
        var closes = emptyList<String>()
            private set

        fun append(span: SpanMarkdown) {
            if (span.text.isEmpty()) return
            if (text.isEmpty()) opens = span.opens
            var length = 0
            for (i in 0 until minOf(closes.size, span.opens.size)) {
                if (closes[i] != span.opens[i]) break
                length += closes[i].length
            }
            // Two code spans would become one.
            if (length > 0 && text[text.length - length - 1] == '`' && span.text[length] == '`') length = 0
            text.setLength(text.length - length)
            text.append(span.text, length, span.text.length)
            closes = span.closes
        }
    }

    /**
     * @param isLineStart only plain text is written in front of the span on its line.
     * @param openMarkers the markers around the span, which have to end before they can open again.
     */
    @OptIn(ExperimentalRichTextApi::class)
    private fun decodeRichSpanToMarkdown(
        richSpan: RichSpan,
        escaper: MarkdownTextEscaper,
        isHeading: Boolean = false,
        isLineStart: Boolean = false,
        escapeBrackets: Boolean = false,
        openMarkers: List<String> = emptyList(),
        isParentUnderlined: Boolean = false,
        isParagraphBlank: Boolean = false,
    ): SpanMarkdown {
        val start = escaper.position

        // Check if span is empty
        if (richSpan.isEmpty()) {
            escaper.skip(buildString { appendSpanText(richSpan) }.length)
            return SpanMarkdown("")
        }

        // Check if span is blank
        val isBlank = richSpan.isBlank()

        // Convert span style to CSS string
        val markers = mutableListOf<String>()

        // Bold is based off fontWeight. Skip the ** markers inside headings since headings
        // already imply bold; emitting ** would produce `# **Title**` which round-trips back to
        // a double-bold span.
        if (!isHeading && (richSpan.spanStyle.fontWeight?.weight ?: 400) > 400) {
            markers += "**"
        }

        if (richSpan.spanStyle.fontStyle == FontStyle.Italic) {
            markers += "*"
        }

        if (richSpan.spanStyle.textDecoration?.contains(TextDecoration.LineThrough) == true) {
            markers += "~~"
        }

        markers -= openMarkers

        // The tags of a parent already underline its children.
        val isUnderlined = !isParentUnderlined &&
            richSpan.spanStyle.textDecoration?.contains(TextDecoration.Underline) == true

        val richSpanStyle = richSpan.richSpanStyle
        val isLink = richSpanStyle is RichSpanStyle.Link
        val isInMarkers = openMarkers.isNotEmpty() || markers.isNotEmpty() || isUnderlined || isParentUnderlined
        val isTextFirst = isLineStart && !isInMarkers && !isLink
        val hasUnsafeBrackets = escapeBrackets ||
            (isLink && hasUnsafeBrackets(buildString { appendSpanText(richSpan) }))

        if (isLink) escaper.startLink(buildString { appendSpanText(richSpan) }.length)

        // Code and the labels of images and tokens are not written from the text as it is.
        val text =
            if (richSpanStyle is RichSpanStyle.Code || richSpanStyle is RichSpanStyle.Image || richSpanStyle is RichSpanStyle.Token) {
                escaper.skip(richSpan.text.length)
                richSpan.text
            } else {
                escaper.escapeNext(richSpan.text.length, isLineStart = isTextFirst, escapeBrackets = hasUnsafeBrackets, isFormatted = isInMarkers)
            }

        // A link's label is everything inside it, so its children go between the brackets.
        val spans = MarkdownSpans(if (isLink) text else decodeMarkdownElementFromRichSpan(text, richSpanStyle))
        richSpan.children.fastForEach { child ->
            spans.append(
                decodeRichSpanToMarkdown(
                    richSpan = child,
                    escaper = escaper,
                    isHeading = isHeading,
                    isLineStart = isTextFirst && escaper.isPlainSoFar(spans.text, start),
                    escapeBrackets = hasUnsafeBrackets,
                    openMarkers = openMarkers + markers,
                    isParentUnderlined = isParentUnderlined || isUnderlined,
                    isParagraphBlank = isParagraphBlank,
                )
            )
        }

        if (isLink) escaper.endLink()

        val content = spans.text.toString().let { if (isLink) decodeMarkdownElementFromRichSpan(it, richSpanStyle) else it }
        // An image without an address has no Markdown.
        if (content.isEmpty()) return SpanMarkdown("")
        if (isBlank) {
            // A line that only holds underlined spaces is written as an empty line.
            val isVisible = isUnderlined && !isParagraphBlank
            return SpanMarkdown(if (isVisible) "<u>$content</u>" else content)
        }

        // An underline is visible on spaces, so the ones at the edges stay inside of its tags.
        val hasEdgeSpaces = content.first().isWhitespace() || content.last().isWhitespace()
        val open = markers.joinToString(separator = "")
        val close = markers.reversed().joinToString(separator = "")
        val markdown = when {
            !isUnderlined && markers.isEmpty() ->
                return if (isLink) SpanMarkdown(content) else SpanMarkdown(content, spans.opens, spans.closes)
            !isUnderlined -> wrapInMarkers(content, open, close)
            hasEdgeSpaces -> "<u>" + wrapInMarkers(content, open, close) + "</u>"
            else -> "$open<u>$content</u>$close"
        }
        // The markers in a link or an underline are behind its bracket or tag, and not at the edge.
        val areInnerAtEdge = !isLink && !isUnderlined
        val opens = if (areInnerAtEdge) markers + spans.opens else markers
        val closes = if (areInnerAtEdge) markers + spans.closes else markers
        return SpanMarkdown(
            text = markdown,
            // Spaces at the edges are outside the markers.
            opens = if (markdown.startsWith(opens.joinToString(""))) opens else emptyList(),
            closes = if (markdown.endsWith(closes.reversed().joinToString(""))) closes else emptyList(),
        )
    }

    /**
     * Markdown reads a marker as formatting only when it touches the text, so the spaces at the
     * edges of [content] go outside the markers. Spaces that a child underlines keep their tags.
     */
    private fun wrapInMarkers(content: String, open: String, close: String): String {
        if (open.isEmpty()) return content

        var inner = content.trim()
        val innerStart = content.indexOf(inner)
        var before = content.substring(0, innerStart)
        var after = content.substring(innerStart + inner.length)

        if (inner.startsWith("<u>")) {
            val text = inner.removePrefix("<u>")
            val spaces = text.takeWhile { it.isWhitespace() }
            if (spaces.isNotEmpty()) {
                before += "<u>$spaces</u>"
                val rest = text.substring(spaces.length)
                inner = if (rest.startsWith("</u>")) rest.removePrefix("</u>") else "<u>$rest"
                // The parent can have spaces of its own behind the underlined ones.
                before += inner.takeWhile { it.isWhitespace() }
                inner = inner.trimStart()
            }
        }
        if (inner.endsWith("</u>")) {
            val text = inner.removeSuffix("</u>")
            val spaces = text.takeLastWhile { it.isWhitespace() }
            if (spaces.isNotEmpty()) {
                after = "<u>$spaces</u>$after"
                val rest = text.substring(0, text.length - spaces.length)
                inner = if (rest.endsWith("<u>")) rest.removeSuffix("<u>") else "$rest</u>"
                after = inner.takeLastWhile { it.isWhitespace() } + after
                inner = inner.trimEnd()
            }
        }
        if (inner.isEmpty()) return before + after
        return before + open + inner + close + after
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
     * Decodes Markdown elements from [RichSpan].
     */
    @OptIn(ExperimentalRichTextApi::class)
    private fun decodeMarkdownElementFromRichSpan(
        text: String,
        richSpanStyle: RichSpanStyle,
    ): String {
        return when (richSpanStyle) {
            is RichSpanStyle.Link -> "[$text](${escapeMarkdownDestination(richSpanStyle.url)})"
            is RichSpanStyle.Code -> codeSpanFor(text)
            is RichSpanStyle.Token -> {
                // Pseudo-link syntax: [label](trigger:triggerId:id)
                val label = escapeMarkdownLabel(richSpanStyle.label.ifEmpty { text })
                val destination = "$TokenDestinationPrefix${richSpanStyle.triggerId}:${richSpanStyle.id}"
                "[$label](${escapeMarkdownDestination(destination)})"
            }
            is RichSpanStyle.Image -> {
                // Standard Markdown image syntax `![alt](url)`. Only models
                // that are strings (URLs) round-trip to Markdown; other
                // painter models have no representable form and are
                // dropped. The raw `text` at this point is the inline-
                // content placeholder char and must not leak into the
                // output.
                val model = richSpanStyle.model
                if (model is String) {
                    val alt = escapeMarkdownLabel(richSpanStyle.contentDescription.orEmpty())
                    "![$alt](${escapeMarkdownDestination(model)})"
                } else {
                    ""
                }
            }
            else -> text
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

    private const val TokenDestinationPrefix = "trigger:"
}
