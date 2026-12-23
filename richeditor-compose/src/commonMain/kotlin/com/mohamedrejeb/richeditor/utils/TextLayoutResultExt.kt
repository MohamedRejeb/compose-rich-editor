package com.mohamedrejeb.richeditor.utils

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.unit.TextUnit
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.annotation.InternalRichTextApi
import kotlin.math.max
import kotlin.math.min

/**
 * Reads bounds for multiple lines. This can be removed once an
 * [official API](https://issuetracker.google.com/u/1/issues/237289433) is released.
 *
 * When [flattenForFullParagraphs] is available, the bounds for one or multiple
 * entire paragraphs is returned instead of separate lines if [startOffset]
 * and [endOffset] represent the extreme ends of those paragraph.
 *
 * The indent of a paragraph, such as the space in front of a list item, is not part of the bounds.
 *
 * @param startOffset the start offset of the range to read bounds for.
 * @param endOffset the end offset of the range to read bounds for.
 * @param flattenForFullParagraphs whether to return bounds for entire paragraphs instead of separate lines.
 * @return the list of bounds for the given range.
 */
@ExperimentalRichTextApi
public fun TextLayoutResult.getBoundingBoxes(
    startOffset: Int,
    endOffset: Int,
    flattenForFullParagraphs: Boolean = false
): List<Rect> {
    if (multiParagraph.lineCount == 0)
        return emptyList()

    // The end of the last line that holds text. Read from the line itself: a hit test at the
    // line's top right lands on the boundary with the paragraph above and reports that
    // paragraph's end, which is this line's start.
    var lastOffset = 0
    var lastNonEmptyLineIndex = multiParagraph.lineCount - 1

    while (lastOffset == 0 && lastNonEmptyLineIndex >= 0) {
        lastOffset = multiParagraph.getLineEnd(lastNonEmptyLineIndex, visibleEnd = true)
        lastNonEmptyLineIndex--
    }

    if (startOffset >= lastOffset)
        return emptyList()

    if (startOffset == endOffset)
        return emptyList()

    if (startOffset < 0 || endOffset < 0 || endOffset > layoutInput.text.length)
        return emptyList()

    val start = min(startOffset, endOffset)
    val end = min(max(start, endOffset), lastOffset)

    val startLineNum = getLineForOffset(min(start, end))
    val endLineNum = getLineForOffset(max(start, end))

    // Compose UI does not offer any API for reading paragraph direction for an entire line.
    // So this code assumes that all paragraphs in the text will have the same direction.
    // It also assumes that this paragraph does not contain bi-directional text.
    val isLtr = multiParagraph.getParagraphDirection(offset = start) == ResolvedTextDirection.Ltr

    if (flattenForFullParagraphs) {
        val isFullParagraph = (startLineNum != endLineNum)
                && getLineStart(startLineNum) == start
                && multiParagraph.getLineEnd(endLineNum, visibleEnd = true) == end

        if (isFullParagraph) {
            val indent = getIndent(start, end)

            return listOf(
                Rect(
                    top = getLineTop(startLineNum),
                    bottom = getLineBottom(endLineNum),
                    left = if (isLtr) indent else 0f,
                    right = if (isLtr) size.width.toFloat() else size.width - indent
                )
            )
        }
    }

    return fastMapRange(startLineNum, endLineNum) { lineNum ->
        val left =
            if (lineNum == startLineNum)
                getHorizontalPosition(
                    offset = start,
                    usePrimaryDirection = isLtr
                )
            else if (isLtr)
                // Not getLineLeft: on Android it leaves out the text indent.
                getHorizontalPosition(
                    offset = getLineStart(lineNum),
                    usePrimaryDirection = true
                )
            else
                getLineLeft(
                    lineIndex = lineNum
                )

        val right =
            if (lineNum == endLineNum)
                getHorizontalPosition(
                    offset = end,
                    usePrimaryDirection = isLtr
                )
            else
                getLineRight(
                    lineIndex = lineNum
                )

        Rect(
            top = getLineTop(lineNum),
            bottom = getLineBottom(lineNum),
            left = left,
            right = right,
        )
    }
}

/** The smallest indent, in pixels, of the lines between [start] and [end]. Only the first line of a paragraph has its own. */
private fun TextLayoutResult.getIndent(start: Int, end: Int): Float {
    val textStyle = layoutInput.style
    val paragraphStyle = layoutInput.text.paragraphStyles.lastOrNull {
        it.item.textIndent != null && it.start <= start && end <= it.end
    }
    val textIndent = paragraphStyle?.item?.textIndent ?: textStyle.textIndent ?: return 0f
    val paragraphStart = paragraphStyle?.start ?: 0

    fun TextUnit.toIndentPx(): Float = when {
        isSp -> with(layoutInput.density) { toPx() }
        isEm && textStyle.fontSize.isSp -> value * with(layoutInput.density) { textStyle.fontSize.toPx() }
        else -> 0f
    }

    val restLine = textIndent.restLine.toIndentPx()
    return if (start == paragraphStart) min(textIndent.firstLine.toIndentPx(), restLine) else restLine
}
