package com.mohamedrejeb.richeditor.parser.markdown

import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.util.fastForEach
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextDocumentDecoder
import com.mohamedrejeb.richeditor.document.RichTextSpanMark
import com.mohamedrejeb.richeditor.model.RichSpan
import com.mohamedrejeb.richeditor.model.RichSpanStyle
import com.mohamedrejeb.richeditor.model.RichTextConfig
import com.mohamedrejeb.richeditor.model.withRange

/** Stands for a formula in the spans that are written. The editor has no style for one. */
@OptIn(ExperimentalRichTextApi::class)
internal object FormulaStyle : RichSpanStyle {
    override fun getSpanStyle(config: RichTextConfig): SpanStyle = SpanStyle()
}

/** What a reader without formulas can take for the start of an HTML tag. Each reader has its own rules for what follows. */
internal val TagStart = Regex("<(?=[A-Za-z/!?])")

private const val ImageStart = "!["

/** Whether a reader could find an image such as `![a](b)` or `![a][b]` in this text. */
internal fun String.canHaveImage(): Boolean = ImageStart in this && ("](" in this || "][" in this)

/** Writes the formatted text of one paragraph as Markdown. */
@OptIn(ExperimentalRichTextApi::class)
internal object MarkdownInlineWriter {

    /**
     * The marks that Markdown can write. The others would only cut the text in pieces.
     *
     * No two of the same kind overlap, and no two of images, tokens and formulas. So however many there are, they nest
     * only a few levels deep, and a character is in only a few of them.
     *
     * @param text the text that the [marks] are on.
     * @param isHeading the text is a heading, which is bold anyway.
     */
    fun writableMarks(text: String, marks: List<RichTextSpanMark>, isHeading: Boolean = false): List<RichTextSpanMark> {
        val bold = mutableListOf<IntRange>()
        val italic = mutableListOf<IntRange>()
        val underline = mutableListOf<IntRange>()
        val strikethrough = mutableListOf<IntRange>()
        val code = mutableListOf<IntRange>()
        val links = mutableListOf<RichTextSpanMark.Link>()
        val atoms = mutableListOf<RichTextSpanMark>()
        val writable = mutableListOf<RichTextSpanMark>()
        marks.fastForEach { mark ->
            when (mark) {
                is RichTextSpanMark.Bold -> bold += mark.range
                // Text of two weights is bold all over.
                is RichTextSpanMark.FontWeight -> if (mark.weight > 400) bold += mark.range
                is RichTextSpanMark.Italic -> italic += mark.range
                is RichTextSpanMark.Underline -> underline += mark.range
                is RichTextSpanMark.Strikethrough -> strikethrough += mark.range
                is RichTextSpanMark.CodeSpan -> code += mark.range
                is RichTextSpanMark.Link -> links += mark
                is RichTextSpanMark.Math -> atoms += RichTextSpanMark.Custom(mark.range, FormulaStyle)
                is RichTextSpanMark.Image, is RichTextSpanMark.Token -> atoms += mark
                else -> Unit
            }
        }
        // Half of one of these means nothing, so what overlaps the one before is left out. Code has no formula in it.
        val codeRanges = code.joinedRanges()
        var atomEnd = -1
        atoms.sortedWith(outerFirst).fastForEach { atom ->
            if (atom.range.isEmpty() || atom.range.first <= atomEnd) return@fastForEach
            if (atom is RichTextSpanMark.Custom && codeRanges.touches(atom.range)) return@fastForEach
            atomEnd = atom.range.last
            // A formula of only spaces is none.
            if (atom is RichTextSpanMark.Custom && atom.range.all { text.getOrNull(it)?.isWhitespace() != false }) return@fastForEach
            writable += atom
        }
        // Markdown that starts or ends in one of them would write it twice, so it goes around all of it.
        val whole = writable.map { it.range }
        fun IntRange.widened(): IntRange {
            val first = whole.around(this.first)?.first ?: this.first
            val last = whole.around(this.last)?.last ?: this.last
            return first..last
        }
        fun List<IntRange>.joined(): List<IntRange> = map { if (it.isEmpty()) it else it.widened() }.joinedRanges()
        // A style on a space in code cannot be seen, and would cut the code where nothing is between the backticks.
        fun List<IntRange>.withoutSpacesInCode(): List<IntRange> = if (codeRanges.isEmpty()) this else map { range ->
            fun isSpaceInCode(index: Int) = text.getOrNull(index)?.isWhitespace() == true && codeRanges.around(index) != null
            var first = range.first
            var last = range.last
            while (first <= last && isSpaceInCode(first)) first++
            while (last >= first && isSpaceInCode(last)) last--
            first..last
        }
        if (!isHeading) bold.joined().withoutSpacesInCode().filterNot { it.isEmpty() }.mapTo(writable) { RichTextSpanMark.Bold(it) }
        italic.joined().withoutSpacesInCode().filterNot { it.isEmpty() }.mapTo(writable) { RichTextSpanMark.Italic(it) }
        underline.joined().mapTo(writable) { RichTextSpanMark.Underline(it) }
        strikethrough.joined().withoutSpacesInCode().filterNot { it.isEmpty() }.mapTo(writable) { RichTextSpanMark.Strikethrough(it) }
        code.joined().mapTo(writable) { RichTextSpanMark.CodeSpan(it) }
        // Markdown has no link in a link. The outer one stays, and another one starts behind it.
        var linkEnd = -1
        links.map { if (it.range.isEmpty()) it else it.withRange(it.range.widened()) }.sortedWith(outerFirst).fastForEach { link ->
            val start = maxOf(link.range.first, linkEnd + 1)
            if (start > link.range.last) return@fastForEach
            writable += link.withRange(start..link.range.last)
            linkEnd = link.range.last
        }
        return writable
    }

    private val outerFirst = compareBy<RichTextSpanMark>({ it.range.first }, { -it.range.last })

    /** The one of these ranges, which are in order and do not overlap, that has the [position] in it. */
    private fun List<IntRange>.around(position: Int): IntRange? {
        val index = binarySearch { if (it.last < position) -1 else if (it.first > position) 1 else 0 }
        return getOrNull(index)
    }

    /** Whether a character is in [range] and in one of these ranges, which are in order and do not overlap. */
    private fun List<IntRange>.touches(range: IntRange): Boolean {
        val next = binarySearch { if (it.last < range.first) -1 else 1 }.inv()
        return next < size && this[next].first <= range.last
    }

    /** The ranges in order, with those that touch or overlap as one. */
    private fun List<IntRange>.joinedRanges(): List<IntRange> {
        val result = mutableListOf<IntRange>()
        sortedBy { it.first }.fastForEach { range ->
            val before = result.lastOrNull()
            when {
                range.isEmpty() -> Unit
                before == null || range.first > before.last + 1 -> result += range
                else -> result[result.lastIndex] = before.first..maxOf(before.last, range.last)
            }
        }
        return result
    }

    /**
     * Writes a [text] with its [marks], which have to come from [writableMarks].
     *
     * @param startsLine the text is at the start of its line, where it could be read as the start of a block.
     * @param readsMath the Markdown is for a reader of formulas, so what only looks like one is escaped.
     */
    fun write(
        text: String,
        marks: List<RichTextSpanMark>,
        isHeading: Boolean = false,
        isListItem: Boolean = false,
        startsLine: Boolean = true,
        readsMath: Boolean = false,
        hasMathBelow: Boolean = false,
        isBelowBreak: Boolean = false,
        isAboveBreak: Boolean = false,
        hasCodeAround: Boolean = marks.any { it is RichTextSpanMark.CodeSpan },
        isInHtmlBlock: Boolean = false,
        isInCell: Boolean = false,
    ): String = write(
        spans = RichTextDocumentDecoder.nestedSpans(text, marks),
        isHeading = isHeading,
        isListItem = isListItem,
        startsLine = startsLine,
        readsMath = readsMath,
        hasMathBelow = hasMathBelow || marks.any { it is RichTextSpanMark.Custom },
        isBelowBreak = isBelowBreak,
        isAboveBreak = isAboveBreak,
        hasCodeAround = hasCodeAround,
        isInHtmlBlock = isInHtmlBlock,
        isInCell = isInCell,
    )

    /**
     * Writes [spans], the text of one paragraph. In a heading the bold of the heading itself is not written.
     *
     * See [MarkdownTextEscaper] for the other parameters.
     */
    fun write(
        spans: List<RichSpan>,
        isHeading: Boolean = false,
        isListItem: Boolean = false,
        isMath: Boolean = false,
        hasTagEndBelow: Boolean = false,
        isInHtmlBlock: Boolean = false,
        startsLine: Boolean = true,
        readsMath: Boolean = false,
        hasMathBelow: Boolean = false,
        isBelowBreak: Boolean = false,
        isAboveBreak: Boolean = false,
        hasCodeAround: Boolean = false,
        isInCell: Boolean = false,
    ): String {
        val text = buildString { spans.fastForEach { appendSpanText(it) } }
        val escaper = MarkdownTextEscaper(
            text = text,
            isHeading = isHeading,
            isListItem = isListItem,
            isMath = isMath,
            hasTagEndBelow = hasTagEndBelow,
            isInHtmlBlock = isInHtmlBlock,
            isOneSpan = spans.size == 1 && spans[0].children.isEmpty(),
            readsMath = readsMath,
            hasMathBelow = hasMathBelow,
            isBelowBreak = isBelowBreak,
            isAboveBreak = isAboveBreak,
            hasCodeAround = hasCodeAround,
            isInCell = isInCell,
        )
        val isBlank = spans.all { it.isBlank() }
        val markdown = MarkdownSpans()
        spans.fastForEach { span ->
            val isLineStart = startsLine && escaper.isPlainSoFar(markdown.text)
            markdown.append(
                decodeRichSpanToMarkdown(span, escaper, isHeading = isHeading, isLineStart = isLineStart, isParagraphBlank = isBlank),
            )
        }
        return markdown.text.toString()
    }

    /**
     * A reader without formulas reads what is in it as Markdown. So a tag in it gets a space, which LaTeX ignores, also
     * when nothing seems to end the tag: a `>` can come from another cell or address.
     *
     * A formula that has `\)` in it, which LaTeX does not allow there, cannot always be read again.
     *
     * @param isAlone nothing touches the formula, or the parser would read the dollar signs as text.
     * @param isInCell some readers end the cell at the bar in `\\|`, which `\|` would become there.
     * @param hasCode a reader without formulas could pair a backtick with one of the code, whose text is not escaped.
     */
    private fun formulaFor(source: String, isAlone: Boolean, hasCode: Boolean, isInCell: Boolean): String {
        // Without formulas a reader would also load an image, whose end can be in the text behind the formula. LaTeX draws the same with a space.
        val withoutTags = source.replace(TagStart, "< ").replace(ImageStart, "! [")
        val latex = withOtherCommands(withoutTags, backticks = hasCode, bars = isInCell)
        // A backslash at the end would escape what ends the formula.
        if (latex.endsWith('\\')) return "\\($latex \\)"
        val hasSpaces = latex.firstOrNull()?.isWhitespace() == true || latex.lastOrNull()?.isWhitespace() == true
        val canHaveDollars = isAlone && !hasSpaces && latex.none { it in "`$<[]" } && "://" !in latex && "www." !in latex
        return if (canHaveDollars || "\\)" in latex) "$$latex$" else "\\($latex\\)"
    }

    /**
     * LaTeX draws `\lq` as a backtick, and `\Vert` as the two bars of `\|`. The accent in ``\`a`` stays, because Markdown
     * reads a backtick behind a backslash as text.
     */
    private fun withOtherCommands(latex: String, backticks: Boolean, bars: Boolean): String {
        val hasBackticks = backticks && '`' in latex
        val hasBars = bars && "\\|" in latex
        if (!hasBackticks && !hasBars) return latex
        var isEscaped = false
        return buildString {
            latex.forEach { char ->
                when {
                    hasBackticks && char == '`' && !isEscaped -> append("\\lq ")
                    hasBars && char == '|' && isEscaped -> append("Vert ")
                    else -> append(char)
                }
                isEscaped = char == '\\' && !isEscaped
            }
        }.trimEnd()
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
            if (richSpanStyle is RichSpanStyle.Code || richSpanStyle is RichSpanStyle.Image || richSpanStyle is RichSpanStyle.Token ||
                richSpanStyle === FormulaStyle
            ) {
                escaper.skip(richSpan.text.length)
                richSpan.text
            } else {
                escaper.escapeNext(richSpan.text.length, isLineStart = isTextFirst, escapeBrackets = hasUnsafeBrackets, isFormatted = isInMarkers)
            }

        // A link's label is everything inside it, so its children go between the brackets.
        val spans = MarkdownSpans(
            when {
                isLink -> text
                richSpanStyle === FormulaStyle -> formulaFor(
                    source = text,
                    isAlone = !isInMarkers && !isLink && !escapeBrackets && escaper.isWord(start, escaper.position),
                    hasCode = escaper.hasCodeAround,
                    isInCell = escaper.isInCell,
                )
                else -> decodeMarkdownElementFromRichSpan(text, richSpanStyle)
            },
        )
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

        // `a**[x](u)**b` is not bold, because the markers are between a letter and a bracket. Inside of the brackets they
        // always are, and so are those inside of `<u>`.
        val areMarkersInside = (isLink || isUnderlined) && !isBlank && markers.isNotEmpty() && escaper.touchesLetter(start, escaper.position)
        val open = markers.joinToString(separator = "")
        val close = markers.reversed().joinToString(separator = "")
        val content = spans.text.toString().let {
            when {
                !isLink -> it
                areMarkersInside && it.isNotBlank() -> decodeMarkdownElementFromRichSpan(wrapInMarkers(it, open, close), richSpanStyle)
                else -> decodeMarkdownElementFromRichSpan(it, richSpanStyle)
            }
        }
        // An image without an address has no Markdown.
        if (content.isEmpty()) return SpanMarkdown("")
        if (isBlank) {
            // A line that only holds underlined spaces is written as an empty line.
            val isVisible = isUnderlined && !isParagraphBlank
            return SpanMarkdown(if (isVisible) "<u>$content</u>" else content)
        }

        // An underline is visible on spaces, so the ones at the edges stay inside of its tags.
        val hasEdgeSpaces = content.first().isWhitespace() || content.last().isWhitespace()
        val markdown = when {
            isLink && areMarkersInside -> return SpanMarkdown(if (isUnderlined) "<u>$content</u>" else content)
            !isUnderlined && markers.isEmpty() ->
                return if (isLink) SpanMarkdown(content) else SpanMarkdown(content, spans.opens, spans.closes)
            !isUnderlined -> wrapInMarkers(content, open, close)
            hasEdgeSpaces || areMarkersInside -> "<u>" + wrapInMarkers(content, open, close) + "</u>"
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

    /**
     * Decodes Markdown elements from [RichSpan].
     */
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
                val destination = "${RichTextStateMarkdownParser.TokenDestinationPrefix}${richSpanStyle.triggerId}:${richSpanStyle.id}"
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
}
