package com.mohamedrejeb.richeditor.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichSpanStyle
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.model.TextLayoutSource
import com.mohamedrejeb.richeditor.model.isForModelText
import com.mohamedrejeb.richeditor.model.verticalBoundsOf
import androidx.compose.ui.util.fastForEach

@OptIn(ExperimentalRichTextApi::class)
internal fun Modifier.drawRichSpanStyle(
    richTextState: RichTextState,
    source: TextLayoutSource,
    topPadding: Float = 0f,
    startPadding: Float = 0f,
    endPadding: Float = 0f,
    bottomPadding: Float = 0f,
): Modifier {
    return this
        .drawBehind {
            // Only editors scroll by the state.
            val scrolledBy = if (source.isEditor) richTextState.scrollState.value.toFloat() else 0f
            val styledRichSpanList = mutableListOf<Pair<RichSpanStyle, TextRange>>()

            richTextState.styledRichSpanList.fastForEach { richSpan ->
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
            val isRtl = layoutDirection == LayoutDirection.Rtl
            val leftPadding = if (isRtl) endPadding else startPadding
            val rightPadding = if (isRtl) startPadding else endPadding
            clipRect(
                left = leftPadding,
                top = topPadding,
                right = size.width - rightPadding,
                bottom = size.height - bottomPadding,
            ) {
                translate(top = -scrolledBy) {
                    source.layoutResult?.let { textLayoutResult ->
                        if (textLayoutResult.isForModelText(richTextState.annotatedString.length)) {
                            richTextState.renderedCodeBlocks.fastForEach { block ->
                                val bounds = textLayoutResult.verticalBoundsOf(block) ?: return@fastForEach
                                val gap = CodeBlockVerticalGap.toPx()
                                val top = bounds.start + gap
                                val blockSize = Size(
                                    width = size.width - leftPadding - rightPadding,
                                    height = bounds.endInclusive - gap - top,
                                )
                                // A shape may reject a size that is not positive.
                                if (blockSize.width <= 0f || blockSize.height <= 0f) return@fastForEach
                                val outline = richTextState.config.codeBlockShape.createOutline(
                                    size = blockSize,
                                    layoutDirection = layoutDirection,
                                    density = this,
                                )
                                translate(left = leftPadding, top = top + topPadding) {
                                    drawOutline(outline, richTextState.config.codeBlockBackgroundColor)
                                }
                            }
                        }
                    }
                }
            }

            translate(top = -scrolledBy) {
                styledRichSpanList.fastForEach { (style, textRange) ->
                    source.layoutResult?.let { textLayoutResult ->
                        with(style) {
                            if (textLayoutResult.isForModelText(richTextState.annotatedString.length)) {
                                drawCustomStyle(
                                    layoutResult = textLayoutResult,
                                    textRange = textRange,
                                    config = richTextState.config,
                                    topPadding = topPadding,
                                    startPadding = startPadding
                                )
                            }
                        }
                    }
                }
            }
        }
}

/** Left clear above and below a block's background, inside the room its first and last line make. */
internal val CodeBlockVerticalGap = 2.dp
