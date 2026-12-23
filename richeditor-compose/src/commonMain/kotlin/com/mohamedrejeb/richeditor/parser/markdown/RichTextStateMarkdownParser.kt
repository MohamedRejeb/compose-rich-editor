package com.mohamedrejeb.richeditor.parser.markdown

import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.fastForEach
import androidx.compose.ui.util.fastForEachIndexed
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.HeadingStyle
import com.mohamedrejeb.richeditor.model.RichSpan
import com.mohamedrejeb.richeditor.model.RichSpanStyle
import com.mohamedrejeb.richeditor.model.RichSpanStyleRegistry
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.paragraph.RichParagraph
import com.mohamedrejeb.richeditor.paragraph.codeBlockGroups
import com.mohamedrejeb.richeditor.paragraph.codeBlockOf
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
import com.mohamedrejeb.richeditor.parser.html.BrElement
import com.mohamedrejeb.richeditor.parser.html.CustomSpanAttrsAttr
import com.mohamedrejeb.richeditor.parser.html.CustomSpanKindAttr
import com.mohamedrejeb.richeditor.parser.html.RichTextStateHtmlParser
import com.mohamedrejeb.richeditor.parser.html.decodeHtmlEntities
import com.mohamedrejeb.richeditor.parser.html.htmlElementsSpanStyleEncodeMap
import com.mohamedrejeb.richeditor.parser.utils.*
import com.mohamedrejeb.richeditor.utils.InlineContentPlaceholder
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.MarkdownTokenTypes
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.ast.findChildOfType
import org.intellij.markdown.ast.getTextInNode
import org.intellij.markdown.flavours.gfm.GFMElementTypes
import org.intellij.markdown.flavours.gfm.GFMTokenTypes

internal object RichTextStateMarkdownParser : RichTextStateParser<String> {

    @OptIn(ExperimentalRichTextApi::class)
    override fun encode(input: String): RichTextState =
        encode(input, RichSpanStyleRegistry())

    /**
     * Parses [input] resolving custom spans in inline HTML through [registry], which should
     * be the target state's [RichTextState.spanStyleRegistry].
     */
    @OptIn(ExperimentalRichTextApi::class)
    fun encode(input: String, registry: RichSpanStyleRegistry): RichTextState {
        val openedNodes = mutableListOf<ASTNode>()
        // Whether each open tag has a span: those past MaxSpanDepth have none.
        val openedHtmlTags = mutableListOf<Boolean>()
        val richParagraphList = mutableListOf(RichParagraph())
        val paragraphsAfterCodeBlocks = mutableListOf<RichParagraph>()
        var brParagraphIndices = mutableListOf<Int>()
        var currentRichSpan: RichSpan? = null
        var currentRichParagraphType: ParagraphType = DefaultParagraph()
        var currentListLevel = 0

        fun onAddLineBreak() {
            val lastParagraph = richParagraphList.lastOrNull()
            val beforeLastParagraph = richParagraphList.getOrNull(richParagraphList.lastIndex - 1)
            val lastBrIndex = brParagraphIndices.lastOrNull()
            val beforeLastBrIndex = brParagraphIndices.getOrNull(brParagraphIndices.lastIndex - 1)

            // We need this for line break to work fine with EOL
            if (
                lastParagraph?.isEmpty() != true ||
                beforeLastParagraph?.isEmpty() != true ||
                lastBrIndex == richParagraphList.lastIndex ||
                beforeLastBrIndex == richParagraphList.lastIndex - 1
            )
                richParagraphList.add(RichParagraph())

            brParagraphIndices.add(richParagraphList.lastIndex)

            currentRichSpan = null
        }

        fun onText(text: String) {
            val text = text.replace('\n', ' ')

            if (text.isEmpty()) return

            if (richParagraphList.isEmpty())
                richParagraphList.add(RichParagraph())

            val currentRichParagraph = richParagraphList.last()
            val safeCurrentRichSpan = currentRichSpan ?: RichSpan(paragraph = currentRichParagraph)

            if (safeCurrentRichSpan.children.isEmpty()) {
                safeCurrentRichSpan.text += text
            } else {
                val newRichSpan = RichSpan(
                    paragraph = currentRichParagraph,
                    parent = safeCurrentRichSpan,
                )
                newRichSpan.text = text
                safeCurrentRichSpan.children.add(newRichSpan)
            }

            if (currentRichSpan == null) {
                currentRichSpan = safeCurrentRichSpan
                currentRichParagraph.children.add(safeCurrentRichSpan)
            }

            val currentRichSpanRichSpanStyle = currentRichSpan?.richSpanStyle
            val lastOpenedNode = openedNodes.lastOrNull()

            if (lastOpenedNode?.type == MarkdownElementTypes.IMAGE && text == "!") {
                currentRichSpan?.text = ""
            }

            if (currentRichSpanRichSpanStyle is RichSpanStyle.Image) {
                currentRichSpan?.richSpanStyle =
                    RichSpanStyle.Image(
                        model = currentRichSpanRichSpanStyle.model,
                        width = currentRichSpanRichSpanStyle.width,
                        height = currentRichSpanRichSpanStyle.height,
                        contentDescription = text
                    )

                // Image owns a single placeholder char in the raw text so span
                // textRanges line up with the rendered annotated string. See #466.
                currentRichSpan?.text = InlineContentPlaceholder
            }
        }

        // Correct the markdown text first so we can use it in callbacks
        // intellij-markdown only reads LF line ends reliably, so normalise CRLF before parsing.
        val document = parseLenientMarkdown(input.replace("\r\n", "\n"))
        val correctedMarkdown = document.text

        encodeMarkdownToRichText(
            document = document,
            onText = { text ->
                onText(text)
            },
            onCodeBlock = { language, lines ->
                // The blank lines before a fence are syntax, not content: each EOL opened a paragraph.
                // A paragraph made by <br> is content the author asked for, so stop there.
                while (
                    richParagraphList.lastIndex !in brParagraphIndices &&
                    richParagraphList.lastOrNull()?.let { it.isBlank() && it.type is DefaultParagraph } == true
                )
                    richParagraphList.removeAt(richParagraphList.lastIndex)
                richParagraphList.addAll(codeBlockOf(language, lines))
                // Text after the block must start a paragraph of its own, never join the last code line.
                val after = RichParagraph()
                richParagraphList.add(after)
                paragraphsAfterCodeBlocks.add(after)
                currentRichSpan = null
            },
            onOpenNode = { node ->
                val lastOpenedNode = openedNodes.lastOrNull()

                openedNodes.add(node)

                if (node.type == MarkdownElementTypes.LIST_ITEM) {
                    currentListLevel++
                }

                val tagSpanStyle = markdownElementsSpanStyleEncodeMap[node.type]
                val tagParagraphStyle = markdownElementsParagraphStyleEncodeMap[node.type]

                if (node.type in markdownBlockElements) {
                    val currentRichParagraph = richParagraphList.last()

                    val isList =
                        lastOpenedNode?.type == MarkdownElementTypes.ORDERED_LIST ||
                                lastOpenedNode?.type == MarkdownElementTypes.UNORDERED_LIST

                    // Get paragraph type from markdown element
                    if (currentRichParagraphType is DefaultParagraph || isList) {
                        val paragraphType = encodeRichParagraphTypeFromMarkdownElement(lastOpenedNode ?: node)
                        currentRichParagraphType = paragraphType
                    }

                    // Set paragraph type if an element is a list item
                    if (node.type == MarkdownElementTypes.LIST_ITEM) {
                        currentRichParagraphType = currentRichParagraphType.getNextParagraphType()

                        if (currentRichParagraphType is ConfigurableListLevel) {
                            (currentRichParagraphType as ConfigurableListLevel).level = currentListLevel
                        }

                        // Interrupted lists parse as separate list nodes; seed the item
                        // with the literal source number so the author's numbering
                        // survives renumbering (#734).
                        val literalNumber = node.children
                            .firstOrNull { it.type == MarkdownTokenTypes.LIST_NUMBER }
                            ?.getTextInNode(correctedMarkdown)
                            ?.toString()
                            ?.takeWhile { char -> char.isDigit() }
                            ?.toIntOrNull()
                        if (literalNumber != null) {
                            currentRichParagraphType = OrderedList(
                                number = literalNumber,
                                initialLevel = currentListLevel,
                                startFrom = literalNumber,
                            )
                        }

                        // "- [ ] " and "1. [x] ": the box is a token of the item, not part of its text.
                        val checkBox = node.children
                            .firstOrNull { it.type == GFMTokenTypes.CHECK_BOX }
                            ?.getTextInNode(correctedMarkdown)
                        val item = currentRichParagraphType
                        if (checkBox != null && item is ConfigurableListLevel)
                            currentRichParagraphType = item.withChecked(checkBox.contains('x', ignoreCase = true))

                        currentRichParagraph.type = currentRichParagraphType
                    }

                    // Apply paragraph style (if applicable)
                    tagParagraphStyle?.let {
                        currentRichParagraph.paragraphStyle = currentRichParagraph.paragraphStyle.merge(it)
                    }
                    // Record heading level so encoding stays semantic instead of fingerprinting.
                    if (node.type in HeadingStyle.markdownHeadingNodes) {
                        currentRichParagraph.headingStyle = when (node.type) {
                            MarkdownElementTypes.ATX_1 -> HeadingStyle.H1
                            MarkdownElementTypes.ATX_2 -> HeadingStyle.H2
                            MarkdownElementTypes.ATX_3 -> HeadingStyle.H3
                            MarkdownElementTypes.ATX_4 -> HeadingStyle.H4
                            MarkdownElementTypes.ATX_5 -> HeadingStyle.H5
                            MarkdownElementTypes.ATX_6 -> HeadingStyle.H6
                            else -> HeadingStyle.Normal
                        }
                    }

                    val newRichSpan = RichSpan(paragraph = currentRichParagraph)
                    newRichSpan.spanStyle =
                        (tagSpanStyle ?: SpanStyle()).withUsableValues(parent = currentRichSpan)

                    if (newRichSpan.spanStyle != SpanStyle()) {
                        currentRichSpan = newRichSpan
                        currentRichParagraph.children.add(newRichSpan)
                    } else {
                        currentRichSpan = null
                    }
                } else if (node.type != MarkdownTokenTypes.EOL) {
                    val richSpanStyle = encodeMarkdownElementToRichSpanStyle(node, correctedMarkdown)

                    if (richParagraphList.isEmpty())
                        richParagraphList.add(RichParagraph())

                    val currentRichParagraph = richParagraphList.last()
                    val newRichSpan = RichSpan(paragraph = currentRichParagraph)
                    newRichSpan.spanStyle =
                        (tagSpanStyle ?: SpanStyle()).withUsableValues(parent = currentRichSpan)
                    newRichSpan.richSpanStyle = richSpanStyle

                    val currentRichSpanParent = currentRichSpan?.parent

                    // Avoid nesting if the current rich span doesn't add a styling
                    if (
                        currentRichSpan?.fullSpanStyle == SpanStyle() &&
                        currentRichSpan?.fullStyle is RichSpanStyle.Default
                    ) {
                        if (currentRichSpan?.isEmpty() == true) {
                            if (currentRichSpanParent != null)
                                currentRichSpanParent.children.removeAt(currentRichSpanParent.children.lastIndex)
                            else
                                currentRichParagraph.children.removeAt(currentRichParagraph.children.lastIndex)
                        }

                        currentRichSpan = null
                    }

                    val newRichSpanParent = currentRichSpan ?: currentRichSpanParent

                    if (newRichSpanParent != null) {
                        newRichSpan.parent = newRichSpanParent
                        newRichSpanParent.children.add(newRichSpan)
                        currentRichSpan = newRichSpan
                    } else {
                        currentRichParagraph.children.add(newRichSpan)
                        currentRichSpan = newRichSpan
                    }

                    if (
                        openedNodes.getOrNull(openedNodes.lastIndex - 1)?.type != GFMElementTypes.INLINE_MATH &&
                        node.type == GFMTokenTypes.DOLLAR
                    )
                        newRichSpan.text = "$".repeat(node.endOffset - node.startOffset)
                }

                if (
                    node.type == GFMTokenTypes.GFM_AUTOLINK ||
                    node.type == MarkdownTokenTypes.CODE_LINE
                ) {
                    onText(node.getTextInNode(correctedMarkdown).toString())
                }
            },
            onCloseNode = { node ->
                openedNodes.removeLastOrNull()

                if (node.type == MarkdownElementTypes.LIST_ITEM) {
                    currentListLevel--
                }

                // Remove empty spans
                if (currentRichSpan?.isEmpty() == true) {
                    val parent = currentRichSpan?.parent
                    if (parent != null)
                        currentRichSpan?.parent?.children?.remove(currentRichSpan)
                    else
                        currentRichSpan?.paragraph?.children?.remove(currentRichSpan)
                }

                // Merge spans with only one child. A span holds one rich span style, so a
                // link around an image or a code span has to stay two nested spans.
                val onlyChild = currentRichSpan?.children?.singleOrNull()
                if (
                    currentRichSpan?.text?.isEmpty() == true &&
                    onlyChild != null &&
                    (currentRichSpan?.richSpanStyle is RichSpanStyle.Default || onlyChild.richSpanStyle is RichSpanStyle.Default)
                ) {
                    onlyChild.let { child ->
                        currentRichSpan?.text = child.text
                        currentRichSpan?.spanStyle =
                            currentRichSpan?.spanStyle?.merge(child.spanStyle) ?: child.spanStyle
                        if (child.richSpanStyle !is RichSpanStyle.Default)
                            currentRichSpan?.richSpanStyle = child.richSpanStyle
                        currentRichSpan?.children?.clear()
                        currentRichSpan?.children?.addAll(child.children)
                        // The grandchildren now belong to the surviving span.
                        currentRichSpan?.children?.fastForEach { it.parent = currentRichSpan }
                    }
                }

                // Add new line if needed.
                // Prevent adding two consecutive new lines
                if (node.type == MarkdownTokenTypes.EOL) {
                    val lastParagraph = richParagraphList.lastOrNull()
                    val beforeLastParagraph = richParagraphList.getOrNull(richParagraphList.lastIndex - 1)
                    val lastBrParagraphIndex = brParagraphIndices.lastOrNull()
                    val beforeLastBrParagraphIndex = brParagraphIndices.getOrNull(brParagraphIndices.lastIndex - 1)
                    // A line end between two list items ends the item above it even when it is empty
                    val parentType = openedNodes.lastOrNull()?.type
                    val endsListItem = lastParagraph?.type is ConfigurableListLevel &&
                        (parentType == MarkdownElementTypes.ORDERED_LIST || parentType == MarkdownElementTypes.UNORDERED_LIST)

                    if (
                        endsListItem ||
                        lastParagraph?.isNotEmpty() == true ||
                        beforeLastParagraph?.isNotEmpty() == true ||
                        lastBrParagraphIndex == richParagraphList.lastIndex ||
                        beforeLastBrParagraphIndex == richParagraphList.lastIndex - 1
                    ) {
                        richParagraphList.add(RichParagraph())
                    }

                    currentRichSpan = null
                }

                val lastOpenedNode = openedNodes.lastOrNull()

                val isList =
                    node.type == MarkdownElementTypes.ORDERED_LIST ||
                            node.type == MarkdownElementTypes.UNORDERED_LIST

                val isLastList =
                    lastOpenedNode != null &&
                            (lastOpenedNode.type == MarkdownElementTypes.ORDERED_LIST ||
                                    lastOpenedNode.type == MarkdownElementTypes.UNORDERED_LIST ||
                                    lastOpenedNode.type == MarkdownElementTypes.LIST_ITEM)

                // Reset paragraph type
                if (isList && !isLastList) {
                    currentRichParagraphType = DefaultParagraph()
                }

                currentRichSpan = currentRichSpan?.parent
            },
            onHtmlTag = { tag ->
                val tagName = tag
                    .substringAfter("</")
                    .substringAfter("<")
                    .substringBefore(">")
                    .substringBefore(" ")
                    .trim()
                    .lowercase()
                    .let { name -> name.removeSuffix("/").takeIf { it == BrElement || it in voidHtmlElements } ?: name }

                // It holds no text, so it opens no span and has none to close. Neither has a comment or `<?x?>`.
                if (tagName in voidHtmlElements || tag[1] == '!' || tag[1] == '?') return@encodeMarkdownToRichText

                val isClosingTag = tag.startsWith("</")

                if (isClosingTag) {
                    val hasSpan = tagName == BrElement || openedHtmlTags.removeLastOrNull() != false

                    if (tagName != BrElement && hasSpan)
                        currentRichSpan = currentRichSpan?.parent
                } else {
                    val isTooDeep = (currentRichSpan?.depth() ?: 0) >= MaxSpanDepth
                    if (tagName != BrElement) {
                        openedHtmlTags.add(!isTooDeep)
                        if (isTooDeep) return@encodeMarkdownToRichText
                    }

                    val tagSpanStyle = htmlElementsSpanStyleEncodeMap[tagName]

                    if (tagName != BrElement) {
                        val currentRichParagraph = richParagraphList.last()
                        val newRichSpan = RichSpan(paragraph = currentRichParagraph)
                        newRichSpan.spanStyle =
                            (tagSpanStyle ?: SpanStyle()).withUsableValues(parent = currentRichSpan)

                        // Inline HTML spans carry custom styles the same way full HTML does.
                        val customKind =
                            if (tagName == "span") inlineHtmlTagAttribute(tag, CustomSpanKindAttr)
                            else null
                        if (customKind != null) {
                            newRichSpan.richSpanStyle = RichTextStateHtmlParser.decodeCustomSpanStyle(
                                kind = customKind,
                                attrsPayload = inlineHtmlTagAttribute(tag, CustomSpanAttrsAttr),
                                registry = registry,
                            )
                        }

                        if (currentRichSpan != null) {
                            newRichSpan.parent = currentRichSpan
                            currentRichSpan?.children?.add(newRichSpan)
                        } else {
                            currentRichParagraph.children.add(newRichSpan)
                        }
                        currentRichSpan = newRichSpan
                    } else {
                        // name == "br"
                        onAddLineBreak()
                    }
                }
            },
            onHtmlBlock = {
                var html = it

                // Export writes an empty paragraph as a line of its own with <br>. The lines below it
                // belong to the HTML block for the parser, but they are Markdown.
                val isLineBreakFirst = html.trimStart().startsWith("<br>")

                while (true) {
                    // `\<br>` is text.
                    var brIndex = html.indexOf("<br>")
                    while (brIndex > 0 && html[brIndex - 1] == '\\') brIndex = html.indexOf("<br>", brIndex + 1)

                    if (brIndex == -1)
                        break

                    html = html.substring(brIndex + 4)

                    onAddLineBreak()
                }

                if (html.isNotBlank())
                    richParagraphList.addAll(
                        if (isLineBreakFirst && !needsHtmlParser(html))
                            encode(html.trim('\n'), registry).richParagraphList.dropWhile { it.type is DefaultParagraph && it.isBlank() }
                        else RichTextStateHtmlParser.encode(html, registry).richParagraphList
                    )

                // Todo: support HTML Block in markdown
            }
        )

        val toDeleteParagraphIndices = mutableListOf<Int>()
        var lastNonEmptyParagraphIndex = -1
        var lastBrParagraphIndex = -1

        richParagraphList.forEachIndexed { i, paragraph ->
            if (paragraph.type !is CodeBlock) paragraph.trim()

            // A blank code line is content, never a gap between line breaks.
            val isEmpty = paragraph.type !is CodeBlock && paragraph.isEmpty()
            val isBr = i in brParagraphIndices

            // Delete empty paragraphs between line breaks to match Markdown rendering
            if (isBr && lastNonEmptyParagraphIndex < lastBrParagraphIndex) {
                val range = (lastBrParagraphIndex + 1)..(i - 1)

                if (!range.isEmpty())
                    toDeleteParagraphIndices.addAll(range)
            }

            if (!isEmpty)
                lastNonEmptyParagraphIndex = i

            if (isBr)
                lastBrParagraphIndex = i
        }

        toDeleteParagraphIndices.reversed().forEach { i ->
            richParagraphList.removeAt(i)
        }

        // A paragraph opened after a code block is only kept when something was written to it.
        richParagraphList.removeAll { paragraph ->
            paragraph.isBlank() && paragraphsAfterCodeBlocks.any { it === paragraph }
        }

        return RichTextState(
            initialRichParagraphList = richParagraphList,
        )
    }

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

            if (isLineBreak)
                builder.append("<br>")

            useLineBreak = isBlank
            isInHtmlBlock = isLineBreak || (isInHtmlBlock && !isBlank)

            if (index < richTextState.richParagraphList.lastIndex) {
                // Append new line
                builder.appendLine()

                // CommonMark requires a list block to be preceded by a blank line when it
                // follows a non-list paragraph; otherwise a lone `-` underneath a non-empty
                // line is parsed as a setext H2 underline (turning the paragraph into a
                // heading and dropping the list). See #441.
                val nextParagraph = richTextState.richParagraphList[index + 1]
                if (
                    !isBlank &&
                    !richParagraph.type.isList() &&
                    nextParagraph.type.isList()
                ) {
                    builder.appendLine()
                    isInHtmlBlock = false
                }
                // A <br> line is an HTML block that would run on into the fence or the list without a blank line.
                if ((!isBlank || isLineBreak) && nextParagraph.type is CodeBlock || isLineBreak && nextParagraph.type.isList()) {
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
                // Text below an empty line ends the list. So does the second empty paragraph in a
                // row, which is written as <br>, and a heading.
                paragraph.headingStyle != HeadingStyle.Normal || (if (isBlank) isAfterBlank else isAfterEmptyLine) ->
                    openItems.clear()
            }
            // Text below a heading does not continue its item.
            isAfterEmptyLine = isBlank || paragraph.headingStyle != HeadingStyle.Normal
            isAfterBlank = isBlank
        }

        var indentBelow = 0
        for (index in paragraphs.indices.reversed()) {
            val paragraph = paragraphs[index]
            when {
                paragraph.type is CodeBlock -> indents[index] = indentBelow
                // An empty line does not end a list.
                paragraph.type.isList() || !paragraph.isBlank() -> indentBelow = indents[index]
            }
        }
        return indents
    }

    /** @property childIndent the indentation of the items nested in this one. */
    private class OpenListItem(val level: Int, val indent: Int, val childIndent: Int)

    // CommonMark nests below `- ` from two spaces and below `1. ` from three.
    private const val ListIndent = 4

    private fun ParagraphType.isList(): Boolean =
        this is OrderedList || this is UnorderedList

    /** Whether [html] has something the Markdown parser drops: a link, an image, code, a token or a style. */
    private fun needsHtmlParser(html: String): Boolean {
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

    /** The next run of exactly [length] backticks, or -1. */
    private fun String.backtickRunIndex(length: Int, start: Int): Int {
        var index = indexOf('`', start)
        while (index >= 0) {
            var end = index
            while (end < this.length && this[end] == '`') end++
            if (end - index == length) return index
            index = indexOf('`', end)
        }
        return -1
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
                Unit
        }
        when ((paragraph.type as? ConfigurableListLevel)?.checked) {
            true -> append("[x] ")
            false -> append("[ ] ")
            null -> Unit
        }
    }

    /**
     * Encodes Markdown elements to [SpanStyle].
     * Some Markdown elements have both an associated SpanStyle and ParagraphStyle.
     * Ensure both the [SpanStyle] (via [markdownElementsSpanStyleEncodeMap] - if applicable) and
     * [androidx.compose.ui.text.ParagraphStyle] (via [markdownElementsParagraphStyleEncodeMap] - if applicable)
     * are applied to the text.
     * @see <a href="https://www.w3schools.com/html/html_formatting.asp">HTML formatting</a>
     */
    private val markdownElementsSpanStyleEncodeMap = mapOf(
        MarkdownElementTypes.STRONG to BoldSpanStyle,
        MarkdownElementTypes.EMPH to ItalicSpanStyle,
        GFMElementTypes.STRIKETHROUGH to StrikethroughSpanStyle,
        MarkdownElementTypes.ATX_1 to H1SpanStyle,
        MarkdownElementTypes.ATX_2 to H2SpanStyle,
        MarkdownElementTypes.ATX_3 to H3SpanStyle,
        MarkdownElementTypes.ATX_4 to H4SpanStyle,
        MarkdownElementTypes.ATX_5 to H5SpanStyle,
        MarkdownElementTypes.ATX_6 to H6SpanStyle,
    )

    /**
     * Encodes the Markdown elements to [androidx.compose.ui.text.ParagraphStyle].
     * Some Markdown elements have both an associated SpanStyle and ParagraphStyle.
     * Ensure both the [SpanStyle] (via [markdownElementsSpanStyleEncodeMap] - if applicable) and
     * [androidx.compose.ui.text.ParagraphStyle] (via [markdownElementsParagraphStyleEncodeMap] if applicable)
     * are applied to the text.
     * @see <a href="https://github.com/chrisalley/markdown-garden/blob/master/source/guides/headers/atx-headers.md">ATX Header formatting</a>
     */
    private val markdownElementsParagraphStyleEncodeMap = mapOf(
        MarkdownElementTypes.ATX_1 to H1ParagraphStyle,
        MarkdownElementTypes.ATX_2 to H2ParagraphStyle,
        MarkdownElementTypes.ATX_3 to H3ParagraphStyle,
        MarkdownElementTypes.ATX_4 to H4ParagraphStyle,
        MarkdownElementTypes.ATX_5 to H5ParagraphStyle,
        MarkdownElementTypes.ATX_6 to H6ParagraphStyle,
    )

    /**
     * Encodes Markdown elements to [RichSpanStyle].
     */
    @OptIn(ExperimentalRichTextApi::class)
    private fun encodeMarkdownElementToRichSpanStyle(
        node: ASTNode,
        markdown: String,
    ): RichSpanStyle {
        val isImage = node.parent?.type == MarkdownElementTypes.IMAGE

        return when (node.type) {
            GFMTokenTypes.GFM_AUTOLINK -> {
                // In `[https://a.b](https://a.b)` the label is no link of its own.
                val isInLabel = generateSequence(node.parent) { it.parent }.take(MaxSpanDepth)
                    .any { it.type == MarkdownElementTypes.LINK_TEXT && it.parent?.type == MarkdownElementTypes.INLINE_LINK }
                if (isInLabel) RichSpanStyle.Default
                else RichSpanStyle.Link(url = node.getTextInNode(markdown).toString())
            }

            MarkdownElementTypes.INLINE_LINK -> {
                val destination = node
                    .findChildOfType(MarkdownElementTypes.LINK_DESTINATION)
                    ?.getTextInNode(markdown)
                    ?.toString()
                    ?.let(::readMarkdownDestination)
                    .orEmpty()

                val linkLabel = node
                    .findChildOfType(MarkdownElementTypes.LINK_TEXT)
                    ?.getTextInNode(markdown)
                    ?.toString()
                    ?.removeSurrounding("[", "]")
                    ?.let(::unescapeMarkdown)
                    .orEmpty()

                val token = parseTokenDestination(destination, linkLabel)

                when {
                    token != null -> token
                    isImage ->
                        RichSpanStyle.Image(
                            model = destination,
                            width = 0.sp,
                            height = 0.sp,
                        )
                    else ->
                        RichSpanStyle.Link(url = destination)
                }
            }

            MarkdownElementTypes.CODE_SPAN ->
                RichSpanStyle.Code()

            else ->
                RichSpanStyle.Default
        }
    }

    /**
     * Encode [ParagraphType] from Markdown [ASTNode].
     */
    private fun encodeRichParagraphTypeFromMarkdownElement(
        node: ASTNode,
    ): ParagraphType {
        return when (node.type) {
            MarkdownElementTypes.UNORDERED_LIST -> UnorderedList()
            MarkdownElementTypes.ORDERED_LIST -> OrderedList(0)
            else -> DefaultParagraph()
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
    private fun parseTokenDestination(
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

    /** HTML elements without a closing tag. */
    private val voidHtmlElements = setOf(
        "area", "base", "col", "embed", "hr", "img", "input", "link", "meta", "param", "source", "track", "wbr",
    )

    /**
     * Markdown block elements.
     *
     * @see <a href="https://www.w3schools.com/html/html_blocks.asp">HTML blocks</a>
     */
    private val markdownBlockElements = setOf(
        MarkdownElementTypes.ATX_1,
        MarkdownElementTypes.ATX_2,
        MarkdownElementTypes.ATX_3,
        MarkdownElementTypes.ATX_4,
        MarkdownElementTypes.ATX_5,
        MarkdownElementTypes.ATX_6,
        MarkdownElementTypes.ORDERED_LIST,
        MarkdownElementTypes.UNORDERED_LIST,
        MarkdownElementTypes.LIST_ITEM,
    )

    /** Extracts a double-quoted attribute value from a raw inline HTML tag string. */
    private fun inlineHtmlTagAttribute(tag: String, name: String): String? =
        Regex("""$name\s*=\s*"([^"]*)"""", RegexOption.IGNORE_CASE)
            .find(tag)
            ?.groupValues
            ?.getOrNull(1)
            ?.let(::decodeHtmlEntities)
}