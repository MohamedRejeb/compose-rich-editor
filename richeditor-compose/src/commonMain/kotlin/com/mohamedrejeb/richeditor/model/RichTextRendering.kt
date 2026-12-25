@file:OptIn(ExperimentalRichTextApi::class)

package com.mohamedrejeb.richeditor.model

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.fastForEach
import androidx.compose.ui.util.fastForEachIndexed
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.paragraph.RenderedQuote
import com.mohamedrejeb.richeditor.paragraph.RichParagraph
import com.mohamedrejeb.richeditor.paragraph.baseSpanStyle
import com.mohamedrejeb.richeditor.paragraph.codeBlockEdgeStyle
import com.mohamedrejeb.richeditor.paragraph.indentedBy
import com.mohamedrejeb.richeditor.paragraph.isDivider
import com.mohamedrejeb.richeditor.paragraph.quoteIndent
import com.mohamedrejeb.richeditor.paragraph.quoteSpanStyle
import com.mohamedrejeb.richeditor.paragraph.renderQuotes
import com.mohamedrejeb.richeditor.paragraph.type.ConfigurableListLevel
import com.mohamedrejeb.richeditor.paragraph.type.ListMarkerStyleBehavior
import com.mohamedrejeb.richeditor.paragraph.type.ListPrefixAlignment
import com.mohamedrejeb.richeditor.paragraph.type.OrderedList
import com.mohamedrejeb.richeditor.paragraph.type.ParagraphType
import com.mohamedrejeb.richeditor.paragraph.type.ParagraphType.Companion.startText
import com.mohamedrejeb.richeditor.utils.effectiveSpanStyle

/**
 * The text of a [RichTextState] as one composable draws it, in the look and with the marker widths of
 * that composable. The characters are those of the state, so offsets are the same everywhere.
 */
internal class RenderedRichText(
    val look: RichTextConfig,
    val text: AnnotatedString,
    val quotes: List<RenderedQuote>,
    val codeBlocks: List<RenderedCodeBlock>,
) {
    override fun equals(other: Any?): Boolean =
        this === other || other is RenderedRichText && look === other.look && text == other.text &&
            quotes == other.quotes && codeBlocks == other.codeBlocks

    override fun hashCode(): Int = text.hashCode()
}

/**
 * Builds the text to draw. It reads the paragraphs and changes nothing in the state, so any number
 * of composables can do it for one state.
 *
 * @param maskedSelection the backgrounds under it are left out, because they would hide the selection.
 */
internal fun RichTextState.render(
    look: RichTextConfig,
    tokens: CodeBlockTokenCache,
    maskedSelection: TextRange = TextRange.Zero,
    markerWidth: (text: String, style: SpanStyle) -> TextUnit,
): RenderedRichText {
    val source = annotatedString
    val paragraphs = richParagraphList
    val ranges = source.paragraphStyles
    if (ranges.size != paragraphs.size) return RenderedRichText(look, source, emptyList(), emptyList())

    val renderer = ParagraphRenderer(this, look, markerWidth)
    val text = buildAnnotatedString {
        append(source.text)
        paragraphs.fastForEachIndexed { index, paragraph ->
            with(renderer) { addParagraph(paragraph, index, ranges[index].start, ranges[index].end) }
        }
        if (!maskedSelection.collapsed && renderer.hasBackground)
            addStyle(SpanStyle(background = Color.Transparent), maskedSelection.min, minOf(maskedSelection.max, source.length))
        // What inline content, such as an image, is marked with.
        source.getStringAnnotations(0, source.length).fastForEach { addStringAnnotation(it.tag, it.item, it.start, it.end) }
    }
    val quotes = renderQuotes(paragraphs, text, look.quoteStyle, renderer::itemTextIndent)
    val codeBlocks = renderCodeBlocks(
        paragraphs = paragraphs,
        annotated = text,
        colors = look.codeBlockColors,
        cache = tokens,
        tokenizer = look.codeBlockTokenizer,
        quoteStyle = look.quoteStyle,
        listIndent = renderer::listIndent,
    )
    return RenderedRichText(look, text, quotes, codeBlocks)
}

private class ParagraphRenderer(
    private val state: RichTextState,
    private val look: RichTextConfig,
    private val markerWidth: (text: String, style: SpanStyle) -> TextUnit,
) {
    var hasBackground = false
        private set

    fun AnnotatedString.Builder.addParagraph(paragraph: RichParagraph, index: Int, start: Int, end: Int) {
        val headingSpanStyle = look.headingSpanStyleFor(paragraph.headingStyle)
        addStyle(paragraphStyle(paragraph, index), start, end)
        val markerEnd = start + paragraph.type.startText.length
        if (markerEnd > start) addStyle(markerStyle(paragraph), start, markerEnd)
        val baseStyle = headingSpanStyle ?: paragraph.baseSpanStyle(look)
        val textStyle = paragraph.quoteSpanStyle(look.quoteStyle)?.merge(baseStyle) ?: baseStyle
        if (textStyle.background.isSpecified) hasBackground = true
        if (textStyle != EmptySpanStyle) addStyle(textStyle, markerEnd, end)
        paragraph.children.fastForEach { addSpan(it) }
    }

    private fun AnnotatedString.Builder.addSpan(span: RichSpan) {
        val end = span.lastOffset()
        val style = effectiveSpanStyle(state, span, look)
        if (style.background.isSpecified) hasBackground = true
        if (style != EmptySpanStyle && end > span.textRange.min) addStyle(style, span.textRange.min, end)
        span.children.fastForEach { addSpan(it) }
    }

    private fun RichSpan.lastOffset(): Int =
        children.lastOrNull()?.let { maxOf(textRange.max, it.lastOffset()) } ?: textRange.max

    private fun paragraphStyle(paragraph: RichParagraph, index: Int): ParagraphStyle {
        // The line of a divider begins where its text does, so centered text around it does not move it.
        if (paragraph.isDivider)
            return paragraph.paragraphStyle.copy(textAlign = TextAlign.Start)
                .indentedBy(paragraph.quoteIndent(look.quoteStyle))
                .indentedBy(listIndent(paragraph))
        val headingTextStyle = look.headingTextStyleFor(paragraph.headingStyle)
        val own =
            if (headingTextStyle == null) paragraph.paragraphStyle
            else headingTextStyle.toParagraphStyle().merge(paragraph.paragraphStyle)
        return own
            .merge(typeStyle(paragraph))
            .merge(state.richParagraphList.codeBlockEdgeStyle(index))
            .indentedBy(paragraph.quoteIndent(look.quoteStyle))
            .indentedBy(listIndent(paragraph))
    }

    private fun markerStyle(paragraph: RichParagraph): SpanStyle {
        val behavior = look.listMarkerStyleBehavior
        val style = paragraph.getListMarkerSpanStyle(
            behavior, look.listMarkerStyle, look.headingSpanStyleFor(paragraph.headingStyle),
        )
        if (behavior != ListMarkerStyleBehavior.InheritFromText) return style
        return paragraph.quoteSpanStyle(look.quoteStyle)?.merge(style) ?: style
    }

    /** The indent of a list item, which is where the look and the measured marker meet. */
    private fun typeStyle(paragraph: RichParagraph): ParagraphStyle {
        val type = paragraph.type
        if (type !is ConfigurableListLevel) return type.getStyle(look)
        val textStart = listIndentPerLevel(type) * type.level
        val width = markerWidth(type.startText, markerStyle(paragraph)).value
        val textIndent =
            if (look.listPrefixAlignment == ListPrefixAlignment.End)
                TextIndent(firstLine = (textStart - width).coerceAtLeast(0f).sp, restLine = textStart.sp)
            else
                TextIndent(firstLine = textStart.sp, restLine = (textStart + width).sp)
        return ParagraphStyle(textIndent = textIndent)
    }

    private fun listIndentPerLevel(type: ParagraphType): Float =
        look.styleListIndent ?: (if (type is OrderedList) look.orderedListIndent else look.unorderedListIndent).toFloat()

    /** The room the list items around [paragraph] take, so a block in an item is below the text of the item. */
    fun listIndent(paragraph: RichParagraph): TextUnit =
        if (paragraph.listDepth == 0) 0.sp else paragraph.listItem?.let(::itemTextIndent) ?: 0.sp

    fun itemTextIndent(item: RichParagraph): TextUnit =
        typeStyle(item).textIndent?.restLine?.takeIf { it.isSpecified && it.isSp } ?: 0.sp
}

private val EmptySpanStyle = SpanStyle()
