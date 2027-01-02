package com.mohamedrejeb.richeditor.parser.html

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.mohamedrejeb.richeditor.paragraph.updateListItemBlocks
import com.mohamedrejeb.richeditor.paragraph.nesting
import com.mohamedrejeb.richeditor.paragraph.quoteGroups
import com.mohamedrejeb.richeditor.paragraph.QuoteGroup
import com.mohamedrejeb.richeditor.paragraph.MaxWrittenQuoteDepth
import com.mohamedrejeb.richeditor.paragraph.DividerText
import com.mohamedrejeb.richeditor.paragraph.dividerParagraph
import com.mohamedrejeb.richeditor.paragraph.isOnlyDivider
import com.mohamedrejeb.richeditor.paragraph.isQuoteEdge
import com.mohamedrejeb.richeditor.ui.QuoteStyle
import com.mohamedrejeb.richeditor.document.RichTextAlert
import com.mohamedrejeb.ksoup.html.parser.KsoupHtmlHandler
import com.mohamedrejeb.ksoup.html.parser.KsoupHtmlParser
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.*
import com.mohamedrejeb.richeditor.paragraph.RichParagraph
import com.mohamedrejeb.richeditor.paragraph.codeBlockGroups
import com.mohamedrejeb.richeditor.paragraph.codeBlockOf
import com.mohamedrejeb.richeditor.paragraph.plainText
import com.mohamedrejeb.richeditor.paragraph.type.CodeBlock
import com.mohamedrejeb.richeditor.paragraph.type.DefaultParagraph
import com.mohamedrejeb.richeditor.paragraph.type.ListStyleTypeKeywords
import com.mohamedrejeb.richeditor.paragraph.type.OrderedList
import com.mohamedrejeb.richeditor.paragraph.type.ParagraphType
import com.mohamedrejeb.richeditor.paragraph.type.UnorderedList
import com.mohamedrejeb.richeditor.paragraph.type.isTask
import com.mohamedrejeb.richeditor.parser.RichTextStateParser
import com.mohamedrejeb.richeditor.parser.utils.*
import com.mohamedrejeb.richeditor.utils.InlineContentPlaceholder
import com.mohamedrejeb.richeditor.utils.customMerge
import androidx.compose.ui.util.fastForEach
import androidx.compose.ui.util.fastForEachIndexed
import com.mohamedrejeb.richeditor.paragraph.isLineBreakLine
import com.mohamedrejeb.richeditor.document.RichTextBlock
import com.mohamedrejeb.richeditor.document.RichTextBlockType
import com.mohamedrejeb.richeditor.document.RichTextDocument
import com.mohamedrejeb.richeditor.document.RichTextDocumentDecoder
import com.mohamedrejeb.richeditor.document.RichTextDocumentEncoder
import com.mohamedrejeb.richeditor.document.RichTextSpanMark
import com.mohamedrejeb.richeditor.document.RichTextTable
import com.mohamedrejeb.richeditor.document.RichTextTableCell
import com.mohamedrejeb.richeditor.parser.markdown.MarkdownDocumentWriter
import com.mohamedrejeb.richeditor.parser.markdown.MarkdownDocumentWriter.withoutCarriageReturns
import com.mohamedrejeb.richeditor.parser.markdown.RepeatedAddresses
import com.mohamedrejeb.richeditor.model.FormulaDelimiter
import com.mohamedrejeb.richeditor.model.FormulaSource
import com.mohamedrejeb.richeditor.model.latexOfSource
import com.mohamedrejeb.richeditor.model.sourceText
import com.mohamedrejeb.richeditor.paragraph.BlockSource
import com.mohamedrejeb.richeditor.paragraph.withReadSources
import com.mohamedrejeb.richeditor.paragraph.type.ConfigurableListLevel
import com.mohamedrejeb.richeditor.utils.diff
import kotlin.math.roundToInt

/** The style writes the alpha with two decimals. A mark below this would be written as transparent, and load as yellow. */
private const val MinMarkAlpha = 0.005f

internal object RichTextStateHtmlParser : RichTextStateParser<String> {

    @OptIn(ExperimentalRichTextApi::class)
    override fun encode(input: String): RichTextState =
        encode(input, RichSpanStyleRegistry())

    /**
     * Parses [input] resolving custom spans (`data-richeditor-kind`) through [registry],
     * which should be the target state's [RichTextState.spanStyleRegistry].
     *
     * The title of an alert is left out when it only repeats the kind, unless [keepAlertTitles]. Without [readTables]
     * the content of a table is read as if its tags were not there.
     */
    @OptIn(ExperimentalRichTextApi::class)
    fun encode(
        input: String,
        registry: RichSpanStyleRegistry,
        keepAlertTitles: Boolean = false,
        readTables: Boolean = true,
    ): RichTextState =
        try {
            RichTextState(
                initialRichParagraphList = readParagraphs(registry, keepAlertTitles, readTables) { handler ->
                    val parser = KsoupHtmlParser(handler = handler)
                    parser.write(input.withoutCutClosingTag())
                    parser.end()
                },
            )
        } catch (exception: Exception) {
            // Ksoup throws for a few broken texts, such as `<script></script></1 x`. Then the source is shown, which has no
            // tags any more and so cannot come here again.
            if ('<' !in input) throw exception
            encode(escapeCodeText(input), registry, keepAlertTitles)
        }

    /** The paragraphs of what [send] sends to the handler. */
    @OptIn(ExperimentalRichTextApi::class)
    private fun readParagraphs(
        registry: RichSpanStyleRegistry,
        keepAlertTitles: Boolean,
        readTables: Boolean,
        send: (KsoupHtmlHandler) -> Unit,
    ): List<RichParagraph> {
        val openedTags = mutableListOf<OpenedTag>()
        val stringBuilder = StringBuilder()
        val richParagraphList = mutableListOf(RichParagraph())
        val lineBreakParagraphIndexSet = mutableSetOf<Int>()
        val toKeepEmptyParagraphIndexSet = mutableSetOf<Int>()
        // Blank-looking paragraphs that are real content (empty <li>, entity-encoded
        // whitespace) and must survive recycling and the blank-paragraph cleanup.
        val preservedBlankParagraphs = mutableSetOf<RichParagraph>()
        // Whether each currently open <p>/heading came from an explicit tag; implied
        // opens (Ksoup normalizing invalid nesting) must not preserve blank
        // paragraphs on close. See #779.
        val explicitParagraphOpens = mutableListOf<Boolean>()
        var currentRichSpan: RichSpan? = null
        // The open tags that add formatting: a <br> opens their spans again on the new line. Kept
        // apart, so that a <br> does not walk every open tag.
        val openedFormattingTags = mutableListOf<OpenedTag>()
        // The open tags with a span of their own. Closing any other tag must not leave the span
        // that is open: those past MaxSpanDepth, and after a <br> those that add no formatting.
        val openedTagsWithSpan = mutableListOf<OpenedTag>()
        // The open lists and list items, so that a checkbox does not walk every open tag.
        val openedListTags = mutableListOf<OpenedTag>()
        // The levels of the open items, and that of the innermost one when each paragraph began.
        val openItems = mutableListOf<Int>()
        val listDepths = mutableMapOf<RichParagraph, Int>()
        var currentListLevel = 0
        // Tracks the next item number per list nesting level for ordered lists.
        // Key = list level (1-based), Value = next number to assign.
        val orderedListCounters = mutableMapOf<Int, Int>()
        // Tracks the explicit start value per list level (from <ol start="N">).
        // Only set when start != 1. Used to propagate startFrom to the first OrderedList item.
        val orderedListStartValues = mutableMapOf<Int, Int>()
        // The `list-style-type` keyword of the open list per level, from <ol>/<ul style>.
        val listStyleKeywords = mutableMapOf<Int, String>()
        // Text of the <pre> being read, or null outside one. Code is collected whole and turned
        // into code block paragraphs when the element closes.
        var preText: StringBuilder? = null
        var preLanguage: String? = null
        // The innermost open quote, the tags that opened one, and the quote of each paragraph.
        var currentQuote: HtmlQuote? = null
        val openedQuoteTags = mutableListOf<OpenedTag>()
        val quotes = mutableMapOf<RichParagraph, HtmlQuote>()
        // The titles of alerts, with the alert each belongs to.
        val alertTitles = mutableMapOf<RichParagraph, RichTextAlert>()

        // How many tags are open in the formula being read, itself included. What is in it repeats its attribute.
        var formulaDepth = 0

        fun RichParagraph.setQuote(quote: HtmlQuote?) {
            if (quote == null) quotes.remove(this) else quotes[this] = quote
            listDepths[this] = openItems.lastOrNull() ?: 0
        }

        /** Adds the lines of a code block or a formula, with a spare line below them. */
        fun addBlock(lines: List<RichParagraph>) {
            val last = richParagraphList.lastOrNull()
            if (last != null && last.isBlank() && last !in preservedBlankParagraphs && last.type is DefaultParagraph) {
                toKeepEmptyParagraphIndexSet.remove(richParagraphList.lastIndex)
                richParagraphList.removeAt(richParagraphList.lastIndex)
            }
            // Code as the first content of an item leaves the text of the item empty.
            if (last != null && last.isBlank() && last.type is ConfigurableListLevel) preservedBlankParagraphs += last
            lines.fastForEach { it.setQuote(currentQuote) }
            richParagraphList.addAll(lines)
            // An empty code line is content: keep it through the blank paragraph sweep.
            preservedBlankParagraphs.addAll(lines)
            stringBuilder.append(' ')
            richParagraphList.add(RichParagraph().also { it.setQuote(currentQuote) })
            toKeepEmptyParagraphIndexSet.add(richParagraphList.lastIndex)
            currentRichSpan = null
        }

        fun addInlineFormula(latex: String, css: String?) {
            val spanStyle = css?.let { CssEncoder.parseCssStyleMapToSpanStyle(CssEncoder.parseCssStyle(it)) } ?: SpanStyle()
            val source = "$FormulaDelimiter$latex$FormulaDelimiter"
            val paragraph = richParagraphList.last()
            val parent = currentRichSpan
            (parent?.children ?: paragraph.children) +=
                RichSpan(
                    paragraph = paragraph,
                    parent = parent,
                    text = source,
                    spanStyle = spanStyle.withUsableValues(parent = parent),
                    richSpanStyle = FormulaSource(),
                )
            stringBuilder.append(source)
        }

        // The table being read. Only at its end is it known whether it is one.
        var openTable: OpenHtmlTable? = null
        lateinit var handler: KsoupHtmlHandler

        var isSendingAgain = false
        // For all tables together.
        val repeats = RepeatedAddresses(textLength = 0)

        fun sendAgain(table: OpenHtmlTable) {
            isSendingAgain = true
            table.open.sendTo(handler)
            isSendingAgain = false
            table.events.fastForEach { it.sendTo(handler) }
        }

        handler = KsoupHtmlHandler
            .Builder()
            .onText {
                openTable?.let { table ->
                    table.events += HtmlEvent.Text(it)
                    return@onText
                }
                if (formulaDepth > 0) return@onText
                preText?.let { buffer ->
                    buffer.append(decodeHtmlEntities(it))
                    return@onText
                }

                // In html text inside ul/ol tags is skipped
                val lastOpenedTag = openedTags.lastOrNull()?.name
                if (lastOpenedTag == "ul" || lastOpenedTag == "ol") return@onText

                if (lastOpenedTag in skippedHtmlElements) return@onText

                val addedText = decodeHtmlEntities(
                    removeHtmlTextExtraSpaces(
                        input = it,
                        // Only trim leading ASCII whitespace if the buffer already ends in a
                        // collapsible whitespace run. Non-breaking spaces (U+00A0) are preserved
                        // and must not trigger a trim, otherwise an `&nbsp;` followed by a real
                        // space would lose the space (issue #388).
                        trimStart = stringBuilder.lastOrNull()?.let(::isCollapsibleHtmlWhitespace) ?: true,
                    )
                )

                if (addedText.isEmpty()) return@onText

                stringBuilder.append(addedText)

                val currentRichParagraph = richParagraphList.last()
                val safeCurrentRichSpan = currentRichSpan ?: RichSpan(paragraph = currentRichParagraph)

                if (safeCurrentRichSpan.children.isEmpty()) {
                    safeCurrentRichSpan.text += addedText
                } else {
                    val newRichSpan = RichSpan(paragraph = currentRichParagraph)
                    newRichSpan.text = addedText
                    newRichSpan.parent = safeCurrentRichSpan
                    safeCurrentRichSpan.children.add(newRichSpan)
                }

                if (currentRichSpan == null) {
                    currentRichSpan = safeCurrentRichSpan
                    currentRichParagraph.children.add(safeCurrentRichSpan)
                }

                // Entity-encoded whitespace is real content even when the paragraph
                // looks blank ("<p>&#32;</p>", "<p>&#x20;</p>").
                if (SpaceEntityRegex.containsMatchIn(it)) {
                    preservedBlankParagraphs.add(currentRichParagraph)
                }
            }
            .onOpenTag { name, attributes, isImplied ->
                openTable?.let { table ->
                    if (name != TableTagName) {
                        table.events += HtmlEvent.Open(name, attributes.toMap(), isImplied)
                        return@onOpenTag
                    }
                    // A table with one in it only places its content.
                    openTable = null
                    sendAgain(table)
                }
                if (formulaDepth > 0) {
                    formulaDepth++
                    return@onOpenTag
                }
                val isBlockFormula = attributes["data-type"] == BlockMathType || name in htmlBlockElements
                // Without a formula in the attribute, the content is all there is. An image of a formula stays an image.
                val latex = if (preText == null && name != "img") attributes[LatexAttr]?.takeIf { it.isNotBlank() || attributes["data-type"] == BlockMathType } else null
                if (latex != null) {
                    formulaDepth = 1
                    if (isBlockFormula)
                        addBlock(paragraphsOf(RichTextBlockType.Math(latex), repeats))
                    else
                        addInlineFormula(latex.replace(LineEndRegex, " "), attributes["style"])
                    return@onOpenTag
                }
                if (name == TableTagName && readTables && preText == null && !isSendingAgain) {
                    openTable = OpenHtmlTable(HtmlEvent.Open(name, attributes.toMap(), isImplied))
                    return@onOpenTag
                }
                val lastOpenedTag = openedTags.lastOrNull()?.name

                // The paragraph style of the blocks around this tag. Not that of the block before it (#989).
                val inheritedParagraphStyle = openedTags.lastOrNull()?.paragraphStyle ?: RichParagraph.DefaultParagraphStyle

                val openedTag = OpenedTag(name, attributes, paragraphStyle = inheritedParagraphStyle)
                openedTags.add(openedTag)
                openedTagsWithSpan.add(openedTag)
                if (name in ListElements) openedListTags.add(openedTag)
                if (name == "li") openItems += currentListLevel

                // Pair paragraph-like opens with their closes so an explicitly empty
                // element can be told apart from Ksoup's browser-style normalization
                // of invalid nesting (implied opens/closes). See #779.
                if (name == "p" || name in HeadingStyle.headingTags)
                    explicitParagraphOpens.add(!isImplied)

                val openPre = preText
                if (openPre != null) {
                    if (name == BrElement) openPre.append('\n')
                    if (name == CodeSpanTagName && preLanguage == null) {
                        preLanguage = attributes["class"]
                            ?.split(' ')
                            ?.firstOrNull { it.startsWith(CodeLanguageClassPrefix) }
                            ?.removePrefix(CodeLanguageClassPrefix)
                            ?.ifEmpty { null }
                    }
                    return@onOpenTag
                }
                if (name == PreTagName) {
                    preText = StringBuilder()
                    preLanguage = null
                    return@onOpenTag
                }

                if (name in skippedHtmlElements) {
                    return@onOpenTag
                }

                // A checkbox before the text of an item makes the item a task, the form GitHub
                // renders: <li class="task-list-item"><input type="checkbox" checked> text</li>
                if (name == "input" && attributes["type"]?.lowercase() == "checkbox") {
                    openedTagsWithSpan.removeLastOrNull()
                    val paragraph = richParagraphList.lastOrNull()
                    val item = paragraph?.type as? ConfigurableListLevel
                    if (item != null && item.checked == null && paragraph.isBlank() &&
                        openedListTags.lastOrNull()?.name == "li"
                    )
                        paragraph.type = item.withChecked("checked" in attributes)
                    return@onOpenTag
                }

                val alert = if (name == "div") alertOf(attributes) else null
                if (name == BlockquoteTagName || alert != null) {
                    openedQuoteTags.add(openedTag)
                    if ((currentQuote?.depth ?: 0) < MaxWrittenQuoteDepth) {
                        val quote = HtmlQuote(parent = currentQuote, alert = alert)
                        openedTag.quote = quote
                        currentQuote = quote
                    }
                }

                val cssStyleMap = attributes["style"]?.let { CssEncoder.parseCssStyle(it) } ?: emptyMap()
                val cssSpanStyle = CssEncoder.parseCssStyleMapToSpanStyle(cssStyleMap)
                val tagSpanStyle = htmlElementsSpanStyleEncodeMap[name]
                val markColor = resolveMarkColor(name, attributes, cssSpanStyle)
                openedTag.markColor = markColor
                openedTag.spanStyle = cssSpanStyle.customMerge(tagSpanStyle).withMarkColor(markColor)
                val richSpanStyle = encodeMarkOrElementToRichSpanStyle(name, attributes, markColor, registry)
                if (openedTag.spanStyle != SpanStyle() || richSpanStyle !is RichSpanStyle.Default)
                    openedFormattingTags.add(openedTag)

                if (name == "ul" || name == "ol") {
                    // An empty <li> hosting a nested list is visible content; don't let
                    // the first nested item recycle it.
                    richParagraphList.lastOrNull()?.let { paragraph ->
                        if (paragraph.isBlank() && paragraph.type is ConfigurableListLevel) {
                            preservedBlankParagraphs.add(paragraph)
                        }
                    }

                    currentListLevel += 1
                    if (name == "ol") {
                        val startAttr = attributes["start"]?.toIntOrNull() ?: 1
                        orderedListCounters[currentListLevel] = startAttr
                        if (startAttr != 1) {
                            orderedListStartValues[currentListLevel] = startAttr
                        }
                    }
                    cssStyleMap[ListStyleTypeCssProperty]
                        ?.let { listStyleKeywords[currentListLevel] = it }
                    return@onOpenTag
                }

                val tagParagraphStyle = htmlElementsParagraphStyleEncodeMap[name]

                val currentRichParagraph = richParagraphList.lastOrNull()
                val isCurrentRichParagraphBlank = currentRichParagraph?.isBlank() == true &&
                    currentRichParagraph !in preservedBlankParagraphs
                val isCurrentTagBlockElement = name in htmlBlockElements
                val isLastOpenedTagBlockElement = lastOpenedTag in htmlBlockElements

                // Handle <li value="N"> attribute - overrides the counter for this item
                if (name == "li" && lastOpenedTag == "ol") {
                    val valueAttr = attributes["value"]?.toIntOrNull()
                    if (valueAttr != null) {
                        orderedListCounters[currentListLevel] = valueAttr
                        orderedListStartValues[currentListLevel] = valueAttr
                    }
                }

                // Browsers and Google Docs put the list style on the <li> as well as on the list
                val listStyleKeyword = cssStyleMap[ListStyleTypeCssProperty] ?: listStyleKeywords[currentListLevel]

                // For <li> tags inside <ul> or <ol> tags - reuse blank current paragraph
                val isFirstLiInBlankParagraph =
                    lastOpenedTag != null &&
                    isCurrentTagBlockElement &&
                    isLastOpenedTagBlockElement &&
                    name == "li" &&
                    currentRichParagraph != null &&
                    currentRichParagraph.type is DefaultParagraph &&
                    isCurrentRichParagraphBlank

                if (isFirstLiInBlankParagraph) {
                    val paragraphType = encodeHtmlElementToRichParagraphType(lastOpenedTag!!, currentListLevel, orderedListCounters, orderedListStartValues, listStyleKeyword)
                    currentRichParagraph.type = paragraphType
                }

                if (isCurrentTagBlockElement) {
                    val newRichParagraph =
                        if (isCurrentRichParagraphBlank)
                            currentRichParagraph
                        else
                            RichParagraph()

                    newRichParagraph.setQuote(currentQuote)
                    currentQuote?.alert?.let { alert ->
                        if (AlertTitleClass in attributes["class"].orEmpty().split(' '))
                            alertTitles[newRichParagraph] = alert
                    }

                    // A recycled paragraph stops being the spare added after the
                    // previous block close; forget its spare bookkeeping so an
                    // explicitly empty element closing on it can be detected (#779).
                    if (isCurrentRichParagraphBlank)
                        toKeepEmptyParagraphIndexSet.remove(richParagraphList.lastIndex)

                    // Only assign paragraph type if not already handled above
                    val paragraphType: ParagraphType =
                        if (isFirstLiInBlankParagraph)
                            currentRichParagraph.type
                        else if (name == "li" && lastOpenedTag != null)
                            encodeHtmlElementToRichParagraphType(lastOpenedTag, currentListLevel, orderedListCounters, orderedListStartValues, listStyleKeyword)
                        // The block that opens an item's content (<li><p>x</p></li>) is the item itself.
                        else if (name !in HeadingStyle.headingTags && newRichParagraph.type is ConfigurableListLevel)
                            newRichParagraph.type
                        else
                            DefaultParagraph()

                    val cssParagraphStyle = CssEncoder.parseCssStyleMapToParagraphStyle(cssStyleMap, attributes)

                    // A recycled paragraph can still have the style of a block that is closed.
                    newRichParagraph.paragraphStyle = inheritedParagraphStyle.merge(cssParagraphStyle)
                    // Apply the heading tag's default ParagraphStyle (line-height etc.) if any.
                    if (tagParagraphStyle != null) {
                        newRichParagraph.paragraphStyle = newRichParagraph.paragraphStyle.merge(tagParagraphStyle)
                    }
                    openedTag.paragraphStyle = newRichParagraph.paragraphStyle
                    // A heading or a line that takes the place of an item is not in that item.
                    if (isCurrentRichParagraphBlank && newRichParagraph.type is ConfigurableListLevel && paragraphType is DefaultParagraph)
                        listDepths[newRichParagraph] = openItems.getOrNull(openItems.lastIndex - 1) ?: 0
                    newRichParagraph.type = paragraphType
                    // Record heading level as a first-class field so we don't need to fingerprint
                    // the span style on decode.
                    if (name in HeadingStyle.headingTags) {
                        newRichParagraph.headingStyle = HeadingStyle.fromHtmlTag(name)
                    }

                    // A block element opening on the blank line a <br> left behind starts
                    // its own paragraph: it is neither a continuation nor part of the
                    // heading the <br> came from.
                    if (isCurrentRichParagraphBlank && newRichParagraph.isFromLineBreak) {
                        newRichParagraph.isFromLineBreak = false
                        if (name !in HeadingStyle.headingTags)
                            newRichParagraph.headingStyle = HeadingStyle.Normal
                        // The <br> re-created the open inline styles here for a
                        // continuation to inherit; a new block starts from none.
                        newRichParagraph.children.clear()
                    }

                    if (!isCurrentRichParagraphBlank) {
                        stringBuilder.append(' ')

                        richParagraphList.add(newRichParagraph)
                    }

                    val newRichSpan = RichSpan(paragraph = newRichParagraph)
                    newRichSpan.spanStyle = openedTag.spanStyle.withUsableValues()

                    if (newRichSpan.spanStyle != SpanStyle()) {
                        currentRichSpan = newRichSpan
                        newRichParagraph.children.add(newRichSpan)
                    } else {
                        currentRichSpan = null
                    }

                    if (name == DividerTagName) {
                        val divider = dividerParagraph()
                        if (newRichParagraph.type is ConfigurableListLevel) listDepths[newRichParagraph] = openItems.getOrNull(openItems.lastIndex - 1) ?: 0
                        newRichParagraph.type = DefaultParagraph()
                        newRichParagraph.paragraphStyle = divider.paragraphStyle
                        newRichParagraph.children.clear()
                        newRichParagraph.children.addAll(divider.children)
                        newRichParagraph.updateChildrenParagraph(newRichParagraph)
                        stringBuilder.append(DividerText)
                    }
                } else if (name != BrElement) {
                    // An image is content, not formatting, and nothing nests in it.
                    val isTooDeep = (currentRichSpan?.depth() ?: 0) >= MaxSpanDepth
                    if (isTooDeep && richSpanStyle !is RichSpanStyle.Image) {
                        openedTagsWithSpan.removeLastOrNull()
                        return@onOpenTag
                    }

                    val currentRichParagraph = richParagraphList.last()
                    val newRichSpan = RichSpan(paragraph = currentRichParagraph)
                    newRichSpan.spanStyle = openedTag.spanStyle.withUsableValues(parent = currentRichSpan)
                    newRichSpan.richSpanStyle = richSpanStyle

                    // Image spans own a single inline-content placeholder char in the
                    // raw text so span textRanges line up with the rendered annotated
                    // string. See #466.
                    if (richSpanStyle is RichSpanStyle.Image) {
                        newRichSpan.text = InlineContentPlaceholder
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
                    stringBuilder.append(' ')

                    val endedParagraph = richParagraphList.lastOrNull()
                    val newParagraph =
                        if (endedParagraph == null)
                            RichParagraph(isFromLineBreak = true)
                        else
                            RichParagraph(
                                paragraphStyle = endedParagraph.paragraphStyle,
                                isFromLineBreak = true,
                                headingStyle = endedParagraph.headingStyle,
                            )

                    // The line a <br> ends is rendered even when it is empty. The line it
                    // opens is rendered only once something fills it, exactly like the
                    // empty last line of a block in a browser, so it is not kept here.
                    if (endedParagraph != null)
                        lineBreakParagraphIndexSet.add(richParagraphList.lastIndex)

                    richParagraphList.add(newParagraph)
                    newParagraph.setQuote(endedParagraph?.let(quotes::get))

                    // Keep the same style when having a line break in the middle of a paragraph,
                    // Ex: <h1>Hello<br>World!</h1>
                    if (currentRichSpan != null && openedTags.isNotEmpty()) {
                        currentRichSpan = null

                        openedTagsWithSpan.clear()

                        for (tag in openedFormattingTags.take(MaxSpanDepth)) {
                            val spanStyle = tag.spanStyle.withUsableValues(parent = currentRichSpan)
                            val richSpanStyle = encodeMarkOrElementToRichSpanStyle(tag.name, tag.attributes, tag.markColor, registry)
                            if (spanStyle == SpanStyle() && richSpanStyle is RichSpanStyle.Default) continue
                            openedTagsWithSpan.add(tag)

                            val newRichSpan = RichSpan(
                                children = mutableListOf(),
                                paragraph = newParagraph,
                                parent = currentRichSpan,
                                text = "",
                                textRange = TextRange.Zero,
                                spanStyle = spanStyle,
                                richSpanStyle = richSpanStyle,
                            )

                            if (currentRichSpan == null) {
                                newParagraph.children.add(newRichSpan)
                            } else {
                                currentRichSpan?.children?.add(newRichSpan)
                            }

                            currentRichSpan = newRichSpan
                        }

                    }
                }
            }
            .onCloseTag { name, isImplied ->
                openTable?.let { table ->
                    if (name != TableTagName) {
                        table.events += HtmlEvent.Close(name, isImplied)
                        return@onCloseTag
                    }
                    openTable = null
                    val html = HtmlTableReader(table) { cell ->
                        readParagraphs(registry, keepAlertTitles = true, readTables = false) { handler -> cell.fastForEach { it.sendTo(handler) } }
                    }.read()
                    if (html != null) {
                        if (html.above.isNotEmpty()) {
                            handler.onOpenTag("p", emptyMap(), false)
                            html.above.fastForEach { it.sendTo(handler) }
                            handler.onCloseTag("p", false)
                        }
                        addBlock(paragraphsOf(RichTextBlockType.Table(html.table), repeats))
                        return@onCloseTag
                    }
                    sendAgain(table)
                }
                if (formulaDepth > 0) {
                    formulaDepth--
                    return@onCloseTag
                }
                val closedTag = openedTags.removeLastOrNull()
                val hasSpan = closedTag == null || openedTagsWithSpan.lastOrNull() === closedTag
                if (closedTag != null) {
                    if (hasSpan) openedTagsWithSpan.removeLastOrNull()
                    if (openedFormattingTags.lastOrNull() === closedTag) openedFormattingTags.removeLastOrNull()
                    if (openedListTags.lastOrNull() === closedTag) openedListTags.removeLastOrNull()
                    if (closedTag.name == "li") openItems.removeLastOrNull()
                }

                val isExplicitParagraphPair =
                    if (name == "p" || name in HeadingStyle.headingTags)
                        (explicitParagraphOpens.removeLastOrNull() == true) && !isImplied
                    else
                        false

                if (closedTag != null && openedQuoteTags.lastOrNull() === closedTag) {
                    openedQuoteTags.removeLastOrNull()
                    closedTag.quote?.let { currentQuote = it.parent }
                }

                val closingPre = preText
                if (closingPre != null) {
                    if (name != PreTagName) return@onCloseTag

                    val lines = closingPre.toString()
                        .replace("\r\n", "\n")
                        .removePrefix("\n")
                        .removeSuffix("\n")
                        .split('\n')
                    addBlock(codeBlockOf(preLanguage, lines))
                    preText = null
                    preLanguage = null
                    return@onCloseTag
                }

                val lastRichParagraph = richParagraphList.lastOrNull()
                val isCurrentRichParagraphBlank = lastRichParagraph?.isBlank() == true &&
                    lastRichParagraph !in preservedBlankParagraphs

                // An empty <li> is visible content (its marker renders); preserve it.
                if (name == "li" && isCurrentRichParagraphBlank) {
                    richParagraphList.lastOrNull()?.let { paragraph ->
                        if (paragraph.type !is DefaultParagraph) {
                            preservedBlankParagraphs.add(paragraph)
                        }
                    }
                }

                // An explicitly closed empty <p> or heading is an intentional blank
                // line; protect its paragraph from being recycled by the next block
                // open and from the final blank-paragraph sweep (#779). Paragraphs
                // created by <br>, left over from an inner block close, or produced
                // by Ksoup's implied open/close normalization keep their existing
                // handling.
                if (
                    isExplicitParagraphPair &&
                    lastRichParagraph != null &&
                    isCurrentRichParagraphBlank &&
                    !lastRichParagraph.isFromLineBreak &&
                    richParagraphList.lastIndex !in lineBreakParagraphIndexSet &&
                    richParagraphList.lastIndex !in toKeepEmptyParagraphIndexSet
                ) {
                    preservedBlankParagraphs.add(lastRichParagraph)
                }

                val isCurrentTagBlockElement = name in htmlBlockElements && name != "li"

                // The spare line a block in the quote left behind is below the quote.
                if (closedTag?.quote != null && isCurrentRichParagraphBlank) lastRichParagraph?.setQuote(currentQuote)
                // And the one in a list item is below the item.
                if (name == "li" && isCurrentRichParagraphBlank && lastRichParagraph?.type is DefaultParagraph)
                    listDepths[lastRichParagraph] = openItems.lastOrNull() ?: 0

                if (isCurrentTagBlockElement && !isCurrentRichParagraphBlank) {
                    stringBuilder.append(' ')

                    // Inherit the previous paragraph's ParagraphStyle so user-applied alignment
                    // (text-align, line-height, etc.) carries across implicit paragraph breaks.
                    // We deliberately do NOT inherit the heading style: leaking H1's font-size
                    // visuals into the trailing <p> was the symptom that prompted the
                    // upstream PR's TODO. Now that headingStyle is a first-class field, the
                    // paragraph just inherits the bare ParagraphStyle.
                    val previousParagraph = richParagraphList.lastOrNull()
                    val newParagraph =
                        if (previousParagraph != null && previousParagraph.headingStyle == HeadingStyle.Normal)
                            RichParagraph(paragraphStyle = previousParagraph.paragraphStyle)
                        else
                            RichParagraph()

                    richParagraphList.add(newParagraph)
                    newParagraph.setQuote(currentQuote)

                    toKeepEmptyParagraphIndexSet.add(richParagraphList.lastIndex)

                    currentRichSpan = null
                }

                if (name == "ul" || name == "ol") {
                    if (name == "ol") {
                        orderedListCounters.remove(currentListLevel)
                        orderedListStartValues.remove(currentListLevel)
                    }
                    listStyleKeywords.remove(currentListLevel)
                    currentListLevel = (currentListLevel - 1).coerceAtLeast(0)
                    return@onCloseTag
                }

                if (name in skippedHtmlElements || !hasSpan)
                    return@onCloseTag

                // Finalize Token labels: the richSpanStyle was created at open-tag time
                // with an empty label; fill it now that the inner text has accumulated.
                val closingSpan = currentRichSpan
                val closingStyle = closingSpan?.richSpanStyle
                if (name == "span" && closingStyle is RichSpanStyle.Token && closingStyle.label.isEmpty()) {
                    val label = closingSpan.text.ifEmpty {
                        // Fall back to collecting text from any accumulated children
                        // (rare: nested inline styling inside a token).
                        closingSpan.children.joinToString("") { it.text }
                    }
                    if (label.isNotEmpty()) {
                        closingSpan.richSpanStyle = RichSpanStyle.Token(
                            triggerId = closingStyle.triggerId,
                            id = closingStyle.id,
                            label = label,
                        )
                    }
                }

                if (name != BrElement)
                    currentRichSpan = currentRichSpan?.parent
            }
            .build()

        send(handler)
        // Text that is cut off can leave a table open.
        openTable?.let {
            openTable = null
            sendAgain(it)
        }

        for (i in richParagraphList.lastIndex downTo 0) {
            val titledAlert = alertTitles[richParagraphList[i]]
            if (!keepAlertTitles && titledAlert != null && richParagraphList[i].isDefaultTitleOf(titledAlert)) {
                richParagraphList.removeAt(i)
                continue
            }

            // Keep empty paragraphs if they are line breaks <br>, kept block elements,
            // or empty list items (whose marker is visible content)
            if (
                i in lineBreakParagraphIndexSet ||
                (i != richParagraphList.lastIndex && i in toKeepEmptyParagraphIndexSet) ||
                richParagraphList[i] in preservedBlankParagraphs
            )
                continue

            // Remove empty paragraphs
            if (richParagraphList[i].isBlank())
                richParagraphList.removeAt(i)
        }

        var previousQuote: HtmlQuote? = null
        richParagraphList.forEach { richParagraph ->
            val quote = quotes[richParagraph]
            richParagraph.quote = quote?.toQuote(previousQuote)
            // Every level costs an indent and a number, so content from other people has a limit.
            val type = richParagraph.type
            if (type is ConfigurableListLevel) type.level = minOf(type.level, MaxSpanDepth)
            else richParagraph.listDepth = minOf(listDepths[richParagraph] ?: 0, MaxSpanDepth)
            previousQuote = quote
            if (!richParagraph.isEmpty())
                richParagraph.removeEmptyChildren()
        }
        richParagraphList.updateListItemBlocks()
        richParagraphList.keepNumbersAcrossQuotes()

        return richParagraphList
    }

    @OptIn(ExperimentalRichTextApi::class)
    override fun decode(richTextState: RichTextState): String {
        val registry = richTextState.spanStyleRegistry

        if (richTextState.richParagraphList.isEmpty())
            return "<p></p>"

        // An empty document is a bare <p></p>. An empty heading, list item or styled
        // paragraph has something to express and keeps its tag below.
        val onlyParagraph = richTextState.richParagraphList.singleOrNull()
        if (
            onlyParagraph != null &&
            onlyParagraph.isEmpty() &&
            onlyParagraph.headingStyle == HeadingStyle.Normal &&
            onlyParagraph.type is DefaultParagraph &&
            onlyParagraph.quote == null &&
            onlyParagraph.paragraphStyle == RichParagraph.DefaultParagraphStyle
        )
            return "<p></p>"

        val builder = StringBuilder()

        // Open list elements, outermost first. `hasHostItem` records that the list was
        // opened inside a withheld parent <li>, so closing it also closes that item (#736).
        class OpenList(val tag: String, val hasHostItem: Boolean, val listStyleKeyword: String?) {
            /** The number a reader gives the last item. */
            var number = 0
            var isBelowQuote = false
        }

        val openLists = mutableListOf<OpenList>()

        // Item/paragraph tag left open because the next paragraph is a <br> continuation.
        var openItemTag: String? = null

        // Level of the list item whose </li> is withheld so the next, deeper list can
        // nest inside it. 0 when no item is withheld.
        var hostItemLevel = 0

        val paragraphs = richTextState.richParagraphList.withReadSources()

        // How many of the open lists are around the innermost open quote, and stay open until it ends.
        var listsAroundQuote = 0

        /** Closes the lists deeper than [level]. With [staysInItem] the item at [level] stays open, if it still is. */
        fun closeListsDownTo(level: Int, staysInItem: Boolean = false) {
            val kept = maxOf(level, listsAroundQuote)
            if (hostItemLevel > listsAroundQuote && hostItemLevel == openLists.size && (openLists.size > kept || !staysInItem && openLists.size == kept)) {
                builder.append("</li>")
                hostItemLevel = 0
            }
            while (openLists.size > kept) {
                val closed = openLists.removeAt(openLists.lastIndex)
                builder.append("</${closed.tag}>")
                if (closed.hasHostItem) {
                    if (staysInItem && openLists.size == kept) hostItemLevel = kept else builder.append("</li>")
                }
            }
        }

        // For all tables together.
        val repeats = RepeatedAddresses(richTextState.annotatedString.text.length)
        val codeGroups = paragraphs.toList().codeBlockGroups().associateBy { it.first }
        val quoteGroups = paragraphs.toList().quoteGroups(MaxWrittenQuoteDepth)
        var openQuotes = emptyList<QuoteGroup>()
        // For each open quote, how many lists are around it.
        val listsAroundQuotes = mutableListOf<Int>()
        // A quote can only be in the items that all of its paragraphs are in.
        val quoteNesting = mutableMapOf<QuoteGroup, Int>()
        paragraphs.fastForEachIndexed { index, paragraph ->
            // A `<br>` line goes with the paragraph above it.
            if (!paragraph.isLineBreakLine || index == 0) quoteGroups[index].fastForEach { quoteNesting[it] = minOf(quoteNesting[it] ?: Int.MAX_VALUE, paragraph.nesting) }
        }

        fun closeQuotesDownTo(depth: Int) {
            for (i in openQuotes.lastIndex downTo depth) {
                closeListsDownTo(0)
                builder.append(if (openQuotes[i].alert == null) "</$BlockquoteTagName>" else "</div>")
                // The item around the quote is open again.
                hostItemLevel = listsAroundQuotes.removeAt(listsAroundQuotes.lastIndex)
                openLists.fastForEach { it.isBelowQuote = true }
                listsAroundQuote = listsAroundQuotes.lastOrNull() ?: 0
            }
        }

        /** Whether the paragraph below [index] is in the item of [level], also when it is in a quote there. */
        fun isItemOpenBelow(index: Int, level: Int): Boolean {
            val next = paragraphs.getOrNull(index + 1) ?: return false
            val quotes = quoteGroups[index]
            val nextQuotes = quoteGroups[index + 1]
            if (quotes === nextQuotes) return next.nesting >= level
            val entersQuote = nextQuotes.size > quotes.size && quotes.indices.all { quotes[it] === nextQuotes[it] }
            return entersQuote && (quoteNesting[nextQuotes[quotes.size]] ?: 0) >= level
        }

        paragraphs.fastForEachIndexed { index, richParagraph ->
            val quotes = quoteGroups[index]
            if (quotes !== openQuotes) {
                var shared = 0
                while (shared < quotes.size && quotes[shared] === openQuotes.getOrNull(shared)) shared++
                closeQuotesDownTo(shared)
                if (shared < quotes.size) {
                    // A quote in a list item starts in that item.
                    closeListsDownTo(quoteNesting[quotes[shared]] ?: 0, staysInItem = true)
                    // Where a level has no item, it starts in the next item around it, or right in the quote around it.
                    while (openLists.size > listsAroundQuote && hostItemLevel != openLists.size) closeListsDownTo(openLists.lastIndex, staysInItem = true)
                    listsAroundQuote = openLists.size
                    for (i in shared..quotes.lastIndex) {
                        builder.appendQuoteStart(quotes[i].alert)
                        listsAroundQuotes += openLists.size
                    }
                }
                openQuotes = quotes
            }

            if (richParagraph.isOnlyDivider) {
                closeListsDownTo(richParagraph.listDepth, staysInItem = true)
                builder.append("<$DividerTagName>")
                return@fastForEachIndexed
            }

            val codeBlock = richParagraph.type as? CodeBlock
            if (codeBlock != null) {
                val group = codeGroups[index]
                if (group != null) {
                    closeListsDownTo(richParagraph.listDepth, staysInItem = true)
                    if (codeBlock.source != null) {
                        builder.appendSource(codeBlock.source, registry, repeats)
                        return@fastForEachIndexed
                    }
                    builder.append("<$PreTagName><$CodeSpanTagName")
                    codeBlock.language?.let {
                        builder.append(" class=\"$CodeLanguageClassPrefix${escapeHtmlAttribute(it)}\"")
                    }
                    builder.append(">")
                    // The reader drops one line end after the opening tag and one before the
                    // closing tag, so an empty first or last line of several needs one more.
                    val isSeveralLines = group.first != group.last
                    if (isSeveralLines && paragraphs[group.first].isEmpty()) builder.append("\n")
                    builder.append(group.joinToString("\n") { escapeCodeText(paragraphs[it].plainText()) })
                    if (isSeveralLines && paragraphs[group.last].isEmpty()) builder.append("\n")
                    builder.append("</$CodeSpanTagName></$PreTagName>")
                }
                return@fastForEachIndexed
            }

            val richParagraphType = richParagraph.type
            val isParagraphEmpty = richParagraph.isEmpty()
            val paragraphGroupTagName = decodeHtmlElementFromRichParagraph(richParagraph)
            val isParagraphList = paragraphGroupTagName == "ol" || paragraphGroupTagName == "ul"

            val paragraphLevel =
                if (richParagraphType is ConfigurableListLevel)
                    richParagraphType.level
                else
                    0

            // If this paragraph carries a heading, the <hN> tag is meant to imply the
            // heading's typography. Strip the heading defaults from the paragraph CSS and the
            // child span CSS via diff so user-added styles ride on top, but the heading
            // visuals stay implied by the tag alone. A list item has no <hN> tag to imply them, so
            // it writes them out.
            val isLineBreakContinuation = richParagraph.isFromLineBreak && openItemTag != null
            val writtenTag = if (isLineBreakContinuation) openItemTag else paragraphGroupTagName
            val headingStyle = richParagraph.headingStyle.takeIf { it.htmlTag == writtenTag } ?: HeadingStyle.Normal

            // Nothing goes on across the edge of a quote.
            val nextParagraph = paragraphs.getOrNull(index + 1)?.takeIf { quoteGroups[index + 1] === quotes }
            val nextIsLineBreakContinuation = nextParagraph != null &&
                nextParagraph.isFromLineBreak &&
                !nextParagraph.isEmpty()

            // A <br> continuation rides inside the still-open owning tag and must
            // bypass the list bookkeeping, or it would close the list mid-item.
            if (isLineBreakContinuation) {
                builder.append("<$BrElement>")
                val textContext = HtmlTextEmitContext(afterCollapsibleSpace = true)
                richParagraph.children.fastForEach { richSpan ->
                    builder.append(
                        decodeRichSpanToHtml(
                            richSpan = richSpan,
                            headingStyle = headingStyle,
                            textContext = textContext,
                            registry = registry,
                        )
                    )
                }
                if (!nextIsLineBreakContinuation) {
                    // A following deeper list nests inside this item: withhold </li>
                    // like the main path instead of closing it (#736).
                    val nextNestsInThisItem = openItemTag == "li" && isItemOpenBelow(index, level = openLists.size)
                    if (nextNestsInThisItem) {
                        hostItemLevel = openLists.size
                    } else {
                        builder.append("</$openItemTag>")
                    }
                    openItemTag = null
                }
                return@fastForEachIndexed
            }

            // Whether this paragraph's number is already carried by an <ol start="N">.
            var startWrittenOnList = false

            if (isParagraphList) {
                // Close deeper lists (and the withheld host items that contained them)
                closeListsDownTo(paragraphLevel)

                // Same-level list type switch (ol <-> ul): the replacement list lives in
                // the same host item, so the host (if any) is inherited, not closed.
                var inheritedHost: Boolean? = null
                if (
                    openLists.size == paragraphLevel &&
                    openLists.isNotEmpty() &&
                    openLists.last().tag != paragraphGroupTagName
                ) {
                    val closed = openLists.removeAt(openLists.lastIndex)
                    builder.append("</${closed.tag}>")
                    inheritedHost = closed.hasHostItem
                }

                // Open missing levels. Only the list immediately inside a withheld item
                // has a host; other missing levels nest bare (orphan deep items). Bare
                // nesting is invalid HTML but round-trips: the importer preserves an
                // empty <li> that hosts a nested list as real content, so a synthetic
                // host item would reimport as a ghost list item.
                while (openLists.size < paragraphLevel) {
                    val hasHost = inheritedHost
                        ?: (hostItemLevel > listsAroundQuote && openLists.size == hostItemLevel)
                    inheritedHost = null
                    val opensParagraphList = openLists.size + 1 == paragraphLevel
                    val listStyleKeyword =
                        if (opensParagraphList) ListStyleTypeKeywords.keywordOf(richParagraphType) else null
                    builder.append("<$paragraphGroupTagName")
                    if (opensParagraphList && richParagraphType.isTask) builder.append(" class=\"$TaskListClass\"")
                    if (opensParagraphList && richParagraphType is OrderedList && richParagraphType.startFrom > 1) {
                        builder.append(" start=\"${richParagraphType.startFrom}\"")
                        startWrittenOnList = true
                    }
                    if (listStyleKeyword != null)
                        builder.append(" style=\"$ListStyleTypeCssProperty: $listStyleKeyword;\"")
                    builder.append(">")
                    openLists.add(OpenList(paragraphGroupTagName, hasHost, listStyleKeyword))
                }
                hostItemLevel = 0
            } else {
                closeListsDownTo(richParagraph.listDepth, staysInItem = true)
            }

            // Create paragraph tag name
            val paragraphTagName =
                if (isParagraphList) "li"
                else paragraphGroupTagName

            // Create paragraph css. If the paragraph is a heading, strip the heading's
            // base ParagraphStyle so the tag carries the visual weight on its own.
            val effectiveParagraphStyle =
                if (headingStyle == HeadingStyle.Normal)
                    richParagraph.paragraphStyle
                else
                    richParagraph.paragraphStyle.diff(headingStyle.defaultParagraphStyle)

            val paragraphStyleCssMap = CssDecoder.decodeParagraphStyleToCssStyleMap(effectiveParagraphStyle)
            // An item whose style type differs from its list's carries it on the <li>
            val itemListStyleKeyword = ListStyleTypeKeywords.keywordOf(richParagraphType)
                ?.takeIf { isParagraphList && it != openLists.lastOrNull()?.listStyleKeyword }
            val paragraphCssMap =
                if (itemListStyleKeyword != null)
                    paragraphStyleCssMap + (ListStyleTypeCssProperty to itemListStyleKeyword)
                else
                    paragraphStyleCssMap
            val paragraphCss = CssDecoder.decodeCssStyleMap(paragraphCssMap)

            // Append paragraph opening tag
            builder.append("<$paragraphTagName")
            if (richParagraphType is OrderedList) {
                val list = openLists.last()
                // The editor starts a list again below a quote. In HTML the list around the quote goes on.
                val writtenNumber =
                    if (list.isBelowQuote) richParagraphType.number.takeIf { it != list.number + 1 }
                    else richParagraphType.startFrom.takeIf { it != 1 && !startWrittenOnList }
                if (writtenNumber != null) builder.append(" value=\"$writtenNumber\"")
                list.number = richParagraphType.number
                list.isBelowQuote = false
            }
            val checked = (richParagraphType as? ConfigurableListLevel)?.checked
            if (checked != null) builder.append(" class=\"$TaskListItemClass\"")
            if (paragraphCss.isNotBlank()) builder.append(" style=\"$paragraphCss\"")
            builder.append(">")
            if (checked != null) builder.append("<input type=\"checkbox\" disabled${if (checked) " checked" else ""}> ")

            // Append paragraph children
            val textContext = HtmlTextEmitContext(afterCollapsibleSpace = true)
            richParagraph.children.fastForEach { richSpan ->
                builder.append(
                    decodeRichSpanToHtml(
                        richSpan = richSpan,
                        headingStyle = headingStyle,
                        textContext = textContext,
                        registry = registry,
                    )
                )
            }

            // An empty block keeps its tag and holds a <br> so it renders as one empty
            // line, the way a browser lays out <p><br></p>. A continuation supplies that
            // <br> itself, so the block is left open for it instead.
            if (isParagraphEmpty && !nextIsLineBreakContinuation)
                builder.append("<$BrElement>")

            val nextIsInThisItem = isParagraphList && isItemOpenBelow(index, level = paragraphLevel)

            when {
                // The next paragraph continues this one after a <br>
                nextIsLineBreakContinuation ->
                    openItemTag = paragraphTagName

                // The next paragraph is in this item, as a deeper item or as a block:
                // withhold </li> so it becomes a child of this item
                nextIsInThisItem ->
                    hostItemLevel = paragraphLevel

                else ->
                    builder.append("</$paragraphTagName>")
            }
        }

        // Close the remaining list tags (and any withheld host items)
        closeQuotesDownTo(0)
        closeListsDownTo(0)

        return builder.toString()
    }

    /** The form Tiptap reads. The text in it is for others. */
    private fun StringBuilder.appendSource(source: BlockSource, registry: RichSpanStyleRegistry, repeats: RepeatedAddresses) {
        (source.block.type as? RichTextBlockType.Table)?.let {
            appendTable(it.table, registry, repeats)
            return
        }
        val latex = (source.block.type as? RichTextBlockType.Math)?.latex ?: return
        append("<div data-type=\"$BlockMathType\" $LatexAttr=\"${escapeHtmlAttribute(latex)}\">")
        append(encodeHtmlText("$$" + latex.replace(LineEndRegex, " ") + "$$")).append("</div>")
    }

    @OptIn(ExperimentalRichTextApi::class)
    private fun StringBuilder.appendTable(table: RichTextTable, registry: RichSpanStyleRegistry, repeats: RepeatedAddresses) {
        fun appendRow(cells: List<RichTextTableCell>, tag: String) {
            append("<tr>")
            cells.fastForEachIndexed { column, cell ->
                append("<").append(tag)
                alignAttribute(table.columnAlignments[column])?.let { append(" align=\"").append(it).append("\"") }
                append(">")
                val lines = cell.text.withoutCarriageReturns().split('\n')
                val marks = MarkdownDocumentWriter.marksByLine(lines, if (lines.size > 1) mergedMarks(cell) else cell.spans, repeats)
                lines.fastForEachIndexed { index, line ->
                    if (index > 0) append("<$BrElement>")
                    val textContext = HtmlTextEmitContext(afterCollapsibleSpace = true)
                    paragraphOf(line, marks[index]).children.fastForEach { append(decodeRichSpanToHtml(richSpan = it, textContext = textContext, registry = registry)) }
                }
                // The last line break of a cell shows nothing.
                if (lines.size > 1 && lines.last().isEmpty()) append("<$BrElement>")
                append("</").append(tag).append(">")
            }
            append("</tr>")
        }

        append("<$TableTagName><thead>")
        appendRow(table.header, tag = "th")
        append("</thead>")
        if (table.rows.isNotEmpty()) {
            append("<tbody>")
            table.writtenHtmlRows().fastForEach { appendRow(it, tag = "td") }
            append("</tbody>")
        }
        append("</$TableTagName>")
    }

    @OptIn(ExperimentalRichTextApi::class)
    private fun paragraphOf(text: String, marks: List<RichTextSpanMark>): RichParagraph =
        RichTextDocumentDecoder.decode(RichTextDocument(listOf(RichTextBlock(text = text, spans = marks)))).single()

    /** The marks of [cell] with equal ones as one, or many over the same lines would be too many once they are split by line. */
    @OptIn(ExperimentalRichTextApi::class)
    private fun mergedMarks(cell: RichTextTableCell): List<RichTextSpanMark> =
        RichTextDocumentEncoder.encode(listOf(paragraphOf(cell.text, cell.spans))).blocks.single().spans

    @OptIn(ExperimentalRichTextApi::class)
    private fun paragraphsOf(type: RichTextBlockType, repeats: RepeatedAddresses): List<RichParagraph> =
        RichTextDocumentDecoder.decode(RichTextDocument(listOf(RichTextBlock(type = type))), repeats = repeats)

    private val LineEndRegex = Regex("\r\n|\r|\n")

    private fun StringBuilder.appendQuoteStart(alert: RichTextAlert?) {
        if (alert == null) {
            append("<$BlockquoteTagName>")
            return
        }
        // A class has no spaces.
        val kind = escapeHtmlAttribute(alert.name.trim().replace(WhitespaceRegex, "-"))
        append("<div class=\"$AlertClass $AlertKindClassPrefix$kind\">")
        alert.defaultTitle()?.let { append("<p class=\"$AlertTitleClass\">$it</p>") }
    }

    /** Null for a kind the library does not know: its name can be any text, and the editor does not show it. */
    private fun RichTextAlert.defaultTitle(): String? = QuoteStyle.DefaultAlerts[this]?.title

    private fun RichParagraph.isDefaultTitleOf(alert: RichTextAlert): Boolean {
        val defaultTitle = alert.defaultTitle() ?: return false
        val title = StringBuilder()
        fun add(span: RichSpan) {
            title.append(span.text)
            span.children.fastForEach(::add)
        }
        children.fastForEach(::add)
        return title.trim().toString().equals(defaultTitle, ignoreCase = true)
    }

    /**
     * The editor starts a list again at the edges of a quote. In HTML the list around a quote in one of its items
     * goes on, so the next item takes its number there as the start of the new run.
     */
    private fun List<RichParagraph>.keepNumbersAcrossQuotes() {
        val numberedLevels = mutableSetOf<Int>()
        var isBelowEdge = false
        fastForEachIndexed { index, paragraph ->
            if (isQuoteEdge(index)) {
                numberedLevels.clear()
                isBelowEdge = true
            }
            val type = paragraph.type as? OrderedList ?: return@fastForEachIndexed
            if (isBelowEdge && numberedLevels.add(type.level)) paragraph.type = type.copy(startFrom = type.number)
        }
    }

    private val WhitespaceRegex = Regex("\\s+")

    /**
     * Whitespace context threaded through span emission: true when the last emitted
     * character is a collapsible space, so the next leading space must be
     * entity-encoded to survive reimport (#726). Starts true at a paragraph boundary.
     */
    private class HtmlTextEmitContext(var afterCollapsibleSpace: Boolean)

    @OptIn(ExperimentalRichTextApi::class)
    private fun decodeRichSpanToHtml(
        richSpan: RichSpan,
        parentFormattingTags: List<String> = emptyList(),
        headingStyle: HeadingStyle = HeadingStyle.Normal,
        textContext: HtmlTextEmitContext = HtmlTextEmitContext(afterCollapsibleSpace = false),
        registry: RichSpanStyleRegistry,
    ): String {
        val stringBuilder = StringBuilder()

        // Check if span is empty
        if (richSpan.isEmpty()) return ""

        // A formula is its attribute, so the tags of its style go around it.
        val source = if (richSpan.richSpanStyle is FormulaSource) richSpan.sourceText() else ""
        val latex = source.latexOfSource()

        // Get HTML element and attributes
        val spanHtml =
            if (latex != null) "span" to mapOf("data-type" to InlineMathType, LatexAttr to latex)
            else decodeHtmlElementFromRichSpanStyle(richSpan.richSpanStyle, registry)
        // A mark with its own color exports as its own <mark> element (#885).
        val markColor = richSpan.spanStyle.background.takeIf {
            richSpan.richSpanStyle is MarkRichSpanStyle && it.isSpecified && it != MarkBackgroundColor &&
                !with(CssEncoder) { it.isNeutralBackground() } && it.alpha >= MinMarkAlpha
        }
        val tagName = if (markColor != null) "mark" else spanHtml.first
        val tagAttributes =
            if (markColor != null) mapOf("data-color" to CssDecoder.decodeColorToHex(markColor))
            else spanHtml.second

        // Convert attributes map to HTML string. Values MUST be escaped to avoid producing
        // malformed or XSS-capable HTML when attribute content comes from user data
        // (e.g. Token ids, link hrefs, image alt text). See REVIEW.md §5.
        val tagAttributesStringBuilder = StringBuilder()
        tagAttributes.forEach { (key, value) ->
            tagAttributesStringBuilder.append(" $key=\"${escapeHtmlAttribute(value)}\"")
        }

        // Convert span style to CSS. For headings we subtract the heading's default span style
        // so the inline CSS only carries user-added properties on top of what the <hN> tag implies.
        val effectiveSpanStyle =
            if (headingStyle == HeadingStyle.Normal)
                richSpan.spanStyle
            else
                richSpan.spanStyle.diff(headingStyle.defaultSpanStyle)
        val htmlStyleFormat = CssDecoder.decodeSpanStyleToHtmlStylingFormat(effectiveSpanStyle)
        val spanCss =
            if (markColor != null)
                (listOf(
                    "background-color: " +
                        if (markColor.alpha < 1f) CssDecoder.decodeColorToCss(markColor)
                        else CssDecoder.decodeColorToHex(markColor)
                ) +
                    (htmlStyleFormat.cssStyleMap - "background").map { "${it.key}: ${it.value}" })
                    .joinToString("; ")
            else
                CssDecoder.decodeCssStyleMap(htmlStyleFormat.cssStyleMap)
        val htmlTags = htmlStyleFormat.htmlTags.filter { it !in parentFormattingTags }

        val isRequireOpeningTag = tagName != "span" || tagAttributes.isNotEmpty() || spanCss.isNotEmpty()
        // Image spans map to `<img>`, which is a void element in HTML: no
        // content and no closing tag. The raw text of an Image span is the
        // inline-content placeholder char (see #466), which must never
        // leak into the serialized HTML.
        val isVoidElement = richSpan.richSpanStyle is RichSpanStyle.Image

        if (latex != null) htmlTags.forEach { stringBuilder.append("<$it>") }

        if (isRequireOpeningTag) {
            // Append HTML element with attributes and style
            stringBuilder.append("<$tagName$tagAttributesStringBuilder")
            if (spanCss.isNotEmpty()) stringBuilder.append(" style=\"$spanCss\"")
            stringBuilder.append(">")
        }

        if (isVoidElement) {
            return stringBuilder.toString()
        }

        if (latex == null) htmlTags.forEach {
            stringBuilder.append("<$it>")
        }

        // Append text, entity-encoding a leading space that follows a collapsible one.
        val rawText = if (latex != null) source else richSpan.text
        val encodedText = encodeHtmlText(rawText).let {
            if (textContext.afterCollapsibleSpace && it.startsWith(' '))
                "&#32;" + it.substring(1)
            else
                it
        }
        if (rawText.isNotEmpty()) {
            textContext.afterCollapsibleSpace = rawText.endsWith(' ')
        }
        stringBuilder.append(encodedText)

        // Append children, threading the heading style down so nested spans also strip
        // their base heading visuals from inline CSS, and the whitespace context.
        if (latex == null) richSpan.children.fastForEach { child ->
            stringBuilder.append(
                decodeRichSpanToHtml(
                    richSpan = child,
                    parentFormattingTags = parentFormattingTags + htmlTags,
                    headingStyle = headingStyle,
                    textContext = textContext,
                    registry = registry,
                )
            )
        }

        if (latex == null) htmlTags.reversed().forEach {
            stringBuilder.append("</$it>")
        }

        if (isRequireOpeningTag) {
            // Append closing HTML element
            stringBuilder.append("</$tagName>")
        }

        if (latex != null) htmlTags.reversed().forEach { stringBuilder.append("</$it>") }

        return stringBuilder.toString()
    }

    /** A tag that is not closed yet. [spanStyle] is the formatting of the tag and its CSS. */
    private class OpenedTag(
        val name: String,
        val attributes: Map<String, String>,
        var spanStyle: SpanStyle = SpanStyle(),
        /** The paragraph style of this tag and the blocks around it. */
        var paragraphStyle: ParagraphStyle = RichParagraph.DefaultParagraphStyle,
        /** The resolved background color of a `<mark>`, or null otherwise (#885). */
        var markColor: Color? = null,
        /** The quote this tag opened, or null when it opened none. */
        var quote: HtmlQuote? = null,
    )

    /**
     * The background of a `<mark>`: its inline `background`/`background-color`, else its
     * `data-color`. Null for other tags and for a mark without a usable color (#885).
     */
    private fun resolveMarkColor(
        tagName: String,
        attributes: Map<String, String>,
        cssSpanStyle: SpanStyle,
    ): Color? {
        if (tagName != "mark") return null
        cssSpanStyle.background.takeIf { it.isSpecified }?.let { return it }
        // An inline background declaration always wins over data-color (AC2). If it is
        // unusable (white, transparent, unparseable), the mark has no color and stays yellow (AC7).
        val declaresInlineBackground = attributes["style"]
            ?.let { Regex("""(^|;)\s*background(-color)?\s*:""", RegexOption.IGNORE_CASE).containsMatchIn(it) }
            ?: false
        if (declaresInlineBackground) return null
        return attributes["data-color"]
            ?.let { CssEncoder.parseCssColor(it) }
            ?.takeUnless { with(CssEncoder) { it.isNeutralBackground() } }
    }

    private fun SpanStyle.withMarkColor(markColor: Color?): SpanStyle =
        if (markColor == null) this else copy(background = markColor)

    @OptIn(ExperimentalRichTextApi::class)
    private fun encodeMarkOrElementToRichSpanStyle(
        tagName: String,
        attributes: Map<String, String>,
        markColor: Color?,
        registry: RichSpanStyleRegistry,
    ): RichSpanStyle =
        if (markColor != null && markColor != MarkBackgroundColor)
            MarkRichSpanStyle
        else
            encodeHtmlElementToRichSpanStyle(tagName, attributes, registry)

    /**
     * Encodes HTML elements to [RichSpanStyle].
     */
    @OptIn(ExperimentalRichTextApi::class)
    private fun encodeHtmlElementToRichSpanStyle(
        tagName: String,
        attributes: Map<String, String>,
        registry: RichSpanStyleRegistry,
    ): RichSpanStyle =
        when (tagName) {
            "a" ->
                RichSpanStyle.Link(url = attributes["href"].orEmpty())

            CodeSpanTagName, OldCodeSpanTagName ->
                RichSpanStyle.Code()

            "img" ->
                RichSpanStyle.Image(
                    model = attributes["src"].orEmpty(),
                    width = parseImageDimension(attributes["width"]).sp,
                    height = parseImageDimension(attributes["height"]).sp,
                    contentDescription = attributes["alt"] ?: ""
                )

            "span" -> {
                val customKind = attributes[CustomSpanKindAttr]
                val triggerId = attributes["data-trigger"]
                val tokenId = attributes["data-id"]
                if (customKind != null) {
                    decodeCustomSpanStyle(customKind, attributes[CustomSpanAttrsAttr], registry)
                } else if (!triggerId.isNullOrEmpty() && !tokenId.isNullOrEmpty()) {
                    // Label is filled in at close-tag time once the inner text has accumulated.
                    RichSpanStyle.Token(
                        triggerId = triggerId,
                        id = tokenId,
                        label = "",
                    )
                } else {
                    RichSpanStyle.Default
                }
            }

            else ->
                RichSpanStyle.Default
        }

    /**
     * The value of an `<img>` size attribute, or 0 when it is missing or not a pixel size, which
     * leaves the size to the loaded image. Versions up to 1.3 wrote sizes such as `600.0`.
     */
    private fun parseImageDimension(value: String?): Float {
        val number = value?.trim()?.removeSuffix("px")?.trimEnd().orEmpty()
        val size = number.toIntOrNull()?.toFloat()
            ?: number.takeIf { DecimalNumberRegex.matches(it) }?.toFloatOrNull()
        return size?.takeIf { it.isFinite() && it >= 0f } ?: 0f
    }

    /**
     * An image size as an `<img>` attribute, which HTML defines as a whole number of pixels.
     * Null for a size that is not known, so a browser uses the size of the image itself.
     */
    private fun imageDimensionAttribute(size: TextUnit): String? =
        size.value.takeIf { it.isFinite() && it > 0f }?.roundToInt()?.coerceAtLeast(1)?.toString()

    /**
     * Resolves a custom span through [registry]. HTML import is lenient by design (foreign
     * clipboard content must never fail a paste), so an unregistered kind, an opted-out
     * format, or a failing decoder all degrade to plain text instead of throwing.
     */
    @OptIn(ExperimentalRichTextApi::class)
    fun decodeCustomSpanStyle(
        kind: String,
        attrsPayload: String?,
        registry: RichSpanStyleRegistry,
    ): RichSpanStyle {
        val descriptor = registry.find(kind, RichTextFormat.Html)
            ?: return RichSpanStyle.Default
        return try {
            descriptor.decode(decodeCustomSpanAttrs(attrsPayload.orEmpty()))
        } catch (_: Exception) {
            null
        } ?: RichSpanStyle.Default
    }

    /**
     * Decodes HTML elements from [RichSpanStyle].
     */
    @OptIn(ExperimentalRichTextApi::class)
    private fun decodeHtmlElementFromRichSpanStyle(
        richSpanStyle: RichSpanStyle,
        registry: RichSpanStyleRegistry,
    ): Pair<String, Map<String, String>> =
        when (richSpanStyle) {
            is RichSpanStyle.Link ->
                "a" to mapOf(
                    "href" to richSpanStyle.url,
                    "target" to "_blank"
                )

            is RichSpanStyle.Code ->
                CodeSpanTagName to emptyMap()

            is RichSpanStyle.Image ->
                if (richSpanStyle.model is String)
                    "img" to buildMap {
                        put("src", richSpanStyle.model)
                        imageDimensionAttribute(richSpanStyle.width)?.let { put("width", it) }
                        imageDimensionAttribute(richSpanStyle.height)?.let { put("height", it) }
                        richSpanStyle.contentDescription?.takeIf { it.isNotEmpty() }?.let { put("alt", it) }
                    }
                else
                    "span" to emptyMap()

            is RichSpanStyle.Token ->
                "span" to mapOf(
                    "data-trigger" to richSpanStyle.triggerId,
                    "data-id" to richSpanStyle.id,
                )

            is RichSpanStyle.Default ->
                "span" to emptyMap()

            is MarkRichSpanStyle ->
                "span" to emptyMap()

            else -> {
                val descriptor = registry.findForStyle(richSpanStyle, RichTextFormat.Html)
                if (descriptor != null) {
                    val attrs = descriptor.encode(richSpanStyle)
                    "span" to buildMap {
                        put(CustomSpanKindAttr, descriptor.kind)
                        if (attrs.isNotEmpty()) put(CustomSpanAttrsAttr, encodeCustomSpanAttrs(attrs))
                    }
                } else {
                    "span" to emptyMap()
                }
            }
        }

    private val ListElements = setOf("li", "ul", "ol")

    /**
     * Encodes HTML elements to [ParagraphType].
     */
    private fun encodeHtmlElementToRichParagraphType(
        tagName: String,
        listLevel: Int,
        orderedListCounters: MutableMap<Int, Int>,
        orderedListStartValues: MutableMap<Int, Int>,
        listStyleKeyword: String?,
    ): ParagraphType {
        return when (tagName) {
            "ul" -> UnorderedList(
                initialLevel = listLevel,
                styleTypeOverride = ListStyleTypeKeywords.unorderedFromKeyword(listStyleKeyword),
            )
            "ol" -> {
                val number = orderedListCounters[listLevel] ?: 1
                orderedListCounters[listLevel] = number + 1
                // Set startFrom on the first item from <ol start="N">, default 1
                val startFrom = orderedListStartValues.remove(listLevel) ?: 1
                OrderedList(
                    number = number,
                    initialLevel = listLevel,
                    startFrom = startFrom,
                    styleTypeOverride = ListStyleTypeKeywords.orderedFromKeyword(listStyleKeyword),
                )
            }
            else -> DefaultParagraph()
        }
    }

    /**
     * Decodes HTML elements from [RichParagraph].
     */
    private fun decodeHtmlElementFromRichParagraph(
        richParagraph: RichParagraph,
    ): String {
        val paragraphType = richParagraph.type
        return when (paragraphType) {
            is UnorderedList -> "ul"
            is OrderedList -> "ol"
            else -> richParagraph.headingStyle.htmlTag ?: "p"
        }
    }

    /**
     * Encode a text node for HTML output: escape only `&`, `<`, `>` (the full
     * named-entities table turned "fj" into "&fjlig;", #735) and encode the second and
     * later spaces of a run as "&#32;" so space runs survive collapsing (#726).
     */
    private fun encodeHtmlText(text: String): String {
        val escaped = text
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
        return escaped.replace(SpaceRunRegex) { match ->
            " " + "&#32;".repeat(match.value.length - 1)
        }
    }

    /** Escape code for `<pre>`, where spaces are kept as they are and must not become entities. */
    private fun escapeCodeText(text: String): String =
        text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    private val DecimalNumberRegex = Regex("[0-9]+\\.[0-9]+")

    private val SpaceRunRegex = Regex(" {2,}")

    /** Numeric character references for a space: decimal, hex, and zero-padded forms. */
    private val SpaceEntityRegex = Regex("&#0*32;|&#[xX]0*20;")

    /**
     * Escape a value for inclusion inside a double-quoted HTML attribute.
     * Replaces the characters that are unsafe in that context.
     */
    private fun escapeHtmlAttribute(value: String): String {
        if (value.isEmpty()) return value
        val needsEscape = value.any { it == '&' || it == '"' || it == '<' || it == '>' }
        if (!needsEscape) return value
        val sb = StringBuilder(value.length + 8)
        for (ch in value) {
            when (ch) {
                '&' -> sb.append("&amp;")
                '"' -> sb.append("&quot;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

}

/**
 * Encodes HTML elements to [SpanStyle].
 *
 * Some HTML elements have both an associated SpanStyle and ParagraphStyle.
 * Ensure both the [SpanStyle] (via [htmlElementsSpanStyleEncodeMap] - if applicable) and
 * [androidx.compose.ui.text.ParagraphStyle] (via [htmlElementsParagraphStyleEncodeMap] - if applicable)
 * are applied to the text.
 *
 * @see <a href="https://www.w3schools.com/html/html_formatting.asp">HTML formatting</a>
 */
internal val htmlElementsSpanStyleEncodeMap = mapOf(
    "b" to BoldSpanStyle,
    "strong" to BoldSpanStyle,
    "i" to ItalicSpanStyle,
    "em" to ItalicSpanStyle,
    "u" to UnderlineSpanStyle,
    "ins" to UnderlineSpanStyle,
    "s" to StrikethroughSpanStyle,
    "strike" to StrikethroughSpanStyle,
    "del" to StrikethroughSpanStyle,
    "sub" to SubscriptSpanStyle,
    "sup" to SuperscriptSpanStyle,
    "mark" to MarkSpanStyle,
    "small" to SmallSpanStyle,
    "h1" to H1SpanStyle,
    "h2" to H2SpanStyle,
    "h3" to H3SpanStyle,
    "h4" to H4SpanStyle,
    "h5" to H5SpanStyle,
    "h6" to H6SpanStyle,
)

/**
 * Encodes the HTML elements to [androidx.compose.ui.text.ParagraphStyle].
 * Some HTML elements have both an associated SpanStyle and ParagraphStyle.
 * Ensure both the [SpanStyle] (via [htmlElementsSpanStyleEncodeMap] - if applicable) and
 * [androidx.compose.ui.text.ParagraphStyle] (via [htmlElementsParagraphStyleEncodeMap] - if applicable)
 * are applied to the text.
 * @see <a href="https://www.w3schools.com/html/html_formatting.asp">HTML formatting</a>
 */
internal val htmlElementsParagraphStyleEncodeMap = mapOf(
    "h1" to H1ParagraphStyle,
    "h2" to H2ParagraphStyle,
    "h3" to H3ParagraphStyle,
    "h4" to H4ParagraphStyle,
    "h5" to H5ParagraphStyle,
    "h6" to H6ParagraphStyle,
)

/**
 * Decodes HTML elements from [SpanStyle].
 *
 * @see <a href="https://www.w3schools.com/html/html_formatting.asp">HTML formatting</a>
 */
internal val htmlElementsSpanStyleDecodeMap = mapOf(
    BoldSpanStyle to "b",
    ItalicSpanStyle to "i",
    UnderlineSpanStyle to "u",
    StrikethroughSpanStyle to "s",
    SubscriptSpanStyle to "sub",
    SuperscriptSpanStyle to "sup",
    MarkSpanStyle to "mark",
    SmallSpanStyle to "small",
    H1SpanStyle to "h1",
    H2SpanStyle to "h2",
    H3SpanStyle to "h3",
    H4SpanStyle to "h4",
    H5SpanStyle to "h5",
    H6SpanStyle to "h6",
)

internal const val CodeSpanTagName = "code"
internal const val OldCodeSpanTagName = "code-span"
internal const val PreTagName = "pre"
internal const val BlockquoteTagName = "blockquote"
internal const val DividerTagName = "hr"
internal const val CodeLanguageClassPrefix = "language-"

/** The HTML without a closing tag that has a space behind its name and no end, as in `a</b `, and what follows it. Ksoup throws for it. */
private fun String.withoutCutClosingTag(): String {
    var start = indexOf("</", lastIndexOf('>') + 1)
    while (start >= 0) {
        var nameStart = start + 2
        while (nameStart < length && this[nameStart].isWhitespace()) nameStart++
        if (nameStart < length && this[nameStart].isLetter()) {
            return if ((nameStart until length).any { this[it].isWhitespace() }) substring(0, start) else this
        }
        start = indexOf("</", nameStart)
    }
    return this
}
