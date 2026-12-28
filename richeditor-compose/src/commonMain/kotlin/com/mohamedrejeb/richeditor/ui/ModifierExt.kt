package com.mohamedrejeb.richeditor.ui

import androidx.compose.ui.util.fastForEachIndexed
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.mohamedrejeb.richeditor.paragraph.indent
import com.mohamedrejeb.richeditor.paragraph.RenderedQuote
import com.mohamedrejeb.richeditor.paragraph.between
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.FormulaSource
import com.mohamedrejeb.richeditor.model.DividerSpanStyle
import com.mohamedrejeb.richeditor.model.MarkRichSpanStyle
import com.mohamedrejeb.richeditor.model.RichSpanStyle
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.model.TextLayoutSource
import com.mohamedrejeb.richeditor.model.isForModelText
import com.mohamedrejeb.richeditor.model.verticalBoundsOf
import androidx.compose.ui.util.fastForEach

/**
 * Draws behind the text what a span style cannot. This is on the text itself, inside the padding that is given.
 *
 * @param roomBesideText how much wider than the text field the area for text is, at the end of the lines. A decoration
 * box can make the field as narrow as its text, and a block goes to the other side of the editor also then.
 * @param scrollsSideways for an editor with a single line.
 */
@OptIn(ExperimentalRichTextApi::class)
internal fun Modifier.drawRichSpanStyle(
    richTextState: RichTextState,
    source: TextLayoutSource,
    topPadding: Float = 0f,
    startPadding: Float = 0f,
    endPadding: Float = 0f,
    bottomPadding: Float = 0f,
    roomBesideText: () -> Float = { 0f },
    scrollsSideways: Boolean = false,
): Modifier {
    return this
        .drawBehind {
            richTextState.onTextLayoutDrawn(source)
            val isRtl = layoutDirection == LayoutDirection.Rtl
            val leftPadding = if (isRtl) endPadding else startPadding
            val rightPadding = if (isRtl) startPadding else endPadding
            val room = roomBesideText()
            val textLeft = leftPadding + if (isRtl) room else 0f
            // A style of an app gets the size with the padding, and draws behind the start and top padding.
            inset(
                left = -textLeft,
                top = -topPadding,
                right = -rightPadding - if (isRtl) 0f else room,
                bottom = -bottomPadding,
            ) {
                // Only editors scroll by the state.
                val scroll =
                    if (source.isEditor) richTextState.scrollState.asTextLayoutOffset(scrollsSideways, layoutDirection)
                    else Offset.Zero
                val scrolledBy = scroll.y
                val scrolls = source.isEditor && richTextState.scrollState.maxValue > 0
                val styledRichSpanList = mutableListOf<Pair<RichSpanStyle, TextRange>>()

                richTextState.styledRichSpanList.fastForEach { richSpan ->
                    // A divider is drawn below, inside the text area, and a formula or a mark draws nothing.
                    if (
                        richSpan.richSpanStyle is DividerSpanStyle ||
                        richSpan.richSpanStyle is FormulaSource ||
                        richSpan.richSpanStyle is MarkRichSpanStyle
                    ) return@fastForEach
                    val lastAddedItem = styledRichSpanList.lastOrNull()

                    val end = richSpan.getLastNonEmptyChild()?.textRange?.end ?: richSpan.textRange.end

                    if (
                        lastAddedItem != null &&
                        lastAddedItem.first::class == richSpan.richSpanStyle::class &&
                        lastAddedItem.second.end == richSpan.textRange.start
                    )
                        styledRichSpanList[styledRichSpanList.lastIndex] =
                            lastAddedItem.first to TextRange(lastAddedItem.second.start, end)
                    else
                        styledRichSpanList.add(richSpan.richSpanStyle to TextRange(richSpan.textRange.start, end))
                }

                // A block is as wide as the text area, and one scrolled partly out of an editor
                // must not paint over the padding around that area.
                clipRect(
                    left = leftPadding,
                    top = topPadding,
                    right = size.width - rightPadding,
                    bottom = size.height - bottomPadding,
                ) {
                    translate(top = -scrolledBy) {
                        source.layoutResult?.let { textLayoutResult ->
                            if (textLayoutResult.isForModelText(richTextState.annotatedString.length)) {
                                translate(left = leftPadding, top = topPadding) {
                                    drawQuoteBars(
                                        layout = textLayoutResult,
                                        quotes = richTextState.renderedQuotes,
                                        style = richTextState.config.quoteStyle,
                                        width = this@drawBehind.size.width - leftPadding - rightPadding,
                                        visible = scrolledBy - topPadding..scrolledBy + this@drawBehind.size.height,
                                    )
                                }
                                val firstLine = textLayoutResult.getLineForVerticalPosition(scrolledBy - topPadding)
                                val lastLine = textLayoutResult.getLineForVerticalPosition(scrolledBy + size.height)
                                val visibleText = textLayoutResult.getLineStart(firstLine)..textLayoutResult.getLineEnd(lastLine)
                                richTextState.styledRichSpanList.fastForEach { richSpan ->
                                    if (richSpan.richSpanStyle is DividerSpanStyle && richSpan.textRange.start in visibleText) with(DividerSpanStyle) {
                                        drawCustomStyle(
                                            layoutResult = textLayoutResult,
                                            textRange = richSpan.textRange,
                                            config = richTextState.config,
                                            topPadding = topPadding,
                                            startPadding = textLeft,
                                        )
                                    }
                                }
                                richTextState.renderedCodeBlocks.fastForEach { block ->
                                    if (block.range.max < visibleText.first || block.range.min > visibleText.last) return@fastForEach
                                    val bounds = textLayoutResult.verticalBoundsOf(block) ?: return@fastForEach
                                    val gap = CodeBlockVerticalGap.toPx()
                                    val top = bounds.start + gap
                                    val indent = block.indent.toPx()
                                    val blockSize = Size(
                                        width = size.width - leftPadding - rightPadding - indent,
                                        height = bounds.endInclusive - gap - top,
                                    )
                                    // A shape may reject a size that is not positive.
                                    if (blockSize.width <= 0f || blockSize.height <= 0f) return@fastForEach
                                    val outline = richTextState.config.codeBlockShape.createOutline(
                                        size = blockSize,
                                        layoutDirection = layoutDirection,
                                        density = this,
                                    )
                                    translate(left = leftPadding + indent, top = top + topPadding) {
                                        drawOutline(outline, richTextState.config.codeBlockBackgroundColor)
                                    }
                                }
                            }
                        }
                    }
                }

                fun DrawScope.drawSpans() = translate(left = -scroll.x, top = -scroll.y) {
                    styledRichSpanList.fastForEach { (style, textRange) ->
                        source.layoutResult?.let { textLayoutResult ->
                            with(style) {
                                if (textLayoutResult.isForModelText(richTextState.annotatedString.length)) {
                                    drawCustomStyle(
                                        layoutResult = textLayoutResult,
                                        textRange = textRange,
                                        config = richTextState.config,
                                        topPadding = topPadding,
                                        startPadding = textLeft,
                                    )
                                }
                            }
                        }
                    }
                }
                if (!scrolls) {
                    drawSpans()
                } else {
                    // A span that is scrolled out must not be drawn over the label and the padding. The box around code
                    // is a little larger than its text.
                    val config = richTextState.config
                    val stroke = toPxOrZero(config.codeSpanStrokeWidth)
                    val roomAcross = toPxOrZero(config.codeSpanPadding.horizontal) + stroke
                    val roomAbove = toPxOrZero(config.codeSpanPadding.vertical) + stroke
                    clipRect(
                        left = if (scrollsSideways) leftPadding - roomAcross else -UnclippedRoom,
                        top = if (scrollsSideways) -UnclippedRoom else topPadding - roomAbove,
                        right = if (scrollsSideways) size.width - rightPadding + roomAcross else size.width + UnclippedRoom,
                        bottom = if (scrollsSideways) size.height + UnclippedRoom else size.height - bottomPadding + roomAbove,
                    ) { drawSpans() }
                }
            }
        }
}

/** Only sizes in sp are pixels, and a config with another one must not fail where no code is drawn. */
private fun Density.toPxOrZero(size: TextUnit): Float = if (size.isSp) size.toPx() else 0f

/** Room for a side that is not clipped. Larger numbers lose the pixels in a [Float]. */
private const val UnclippedRoom = 100_000f

/** Left clear above and below a block's background, inside the room its first and last line make. */
internal val CodeBlockVerticalGap = 2.dp

/** The bars before each paragraph of [quotes] in the [visible] part, on the side its lines start. */
@OptIn(ExperimentalRichTextApi::class)
private fun DrawScope.drawQuoteBars(
    layout: TextLayoutResult,
    quotes: List<RenderedQuote>,
    style: QuoteStyle,
    width: Float,
    visible: ClosedFloatingPointRange<Float>,
) {
    if (quotes.isEmpty() || layout.lineCount == 0) return
    val barWidth = style.barWidth.toPx()
    val indent = style.indent.toPx()
    val laidOutEnd = layout.getLineEnd(layout.lineCount - 1)
    val placeholders = layout.layoutInput.placeholders
    // Like the quotes, in the order of the text.
    val placeholderOrder = placeholders.indices.sortedBy { placeholders[it].start }
    var nextPlaceholder = 0
    // A placeholder is higher than its line. Only an editor scrolls here, and it has none.
    val drawn = if (placeholders.isEmpty()) {
        val firstLine = layout.getLineForVerticalPosition(visible.start)
        val lastLine = layout.getLineForVerticalPosition(visible.endInclusive)
        quotes.between(layout.getLineStart(firstLine), layout.getLineEnd(lastLine))
    } else {
        quotes
    }
    drawn.fastForEach { quote ->
        // Text below maxLines has no line, and asking for one throws.
        if (quote.start > laidOutEnd || (quote.start == laidOutEnd && laidOutEnd < layout.layoutInput.text.length)) return@fastForEach
        while (nextPlaceholder < placeholderOrder.size && placeholders[placeholderOrder[nextPlaceholder]].end <= quote.start)
            nextPlaceholder++
        // A code block that scrolls is one placeholder for all its lines, and its first line has the bar.
        if (nextPlaceholder < placeholderOrder.size && placeholders[placeholderOrder[nextPlaceholder]].start < quote.start)
            return@fastForEach
        var top = layout.getLineTop(layout.getLineForOffset(quote.start))
        var bottom = layout.getLineBottom(layout.getLineForOffset(quote.lastOffset.coerceAtMost(laidOutEnd)))
        for (i in nextPlaceholder until placeholderOrder.size) {
            val index = placeholderOrder[i]
            if (placeholders[index].start > quote.lastOffset) break
            // The metrics of the line around a placeholder only cover the font.
            layout.placeholderRects.getOrNull(index)?.let {
                top = minOf(top, it.top)
                bottom = maxOf(bottom, it.bottom)
            }
        }
        val isRtl = layout.getParagraphDirection(quote.start) == ResolvedTextDirection.Rtl
        quote.barColors.fastForEachIndexed { index, color ->
            val start = index * indent + (quote.barIndents.getOrNull(index)?.toPx() ?: 0f)
            drawRect(
                color = color,
                topLeft = Offset(if (isRtl) width - start - barWidth else start, top),
                size = Size(barWidth, bottom - top),
            )
        }
    }
}
