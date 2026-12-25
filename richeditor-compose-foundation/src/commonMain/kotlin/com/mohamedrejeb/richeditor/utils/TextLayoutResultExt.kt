package com.mohamedrejeb.richeditor.utils

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.unit.TextUnit
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.annotation.InternalRichTextApi
import com.mohamedrejeb.richeditor.platform.currentPlatform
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
 * The indent of a left to right paragraph, such as the space in front of a list item, is not part of the bounds.
 * With [flattenForFullParagraphs], the bounds of whole lines within one paragraph leave out the smallest indent of
 * its lines, and the bounds of several entire paragraphs include their indents.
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
            return listOf(
                Rect(
                    top = getLineTop(startLineNum),
                    bottom = getLineBottom(endLineNum),
                    left = if (isLtr) getIndent(start, end) else 0f,
                    right = size.width.toFloat()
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
            else if (
                currentPlatform.isAndroid &&
                multiParagraph.getParagraphDirection(getLineStart(lineNum)) == ResolvedTextDirection.Ltr
            )
                // On Android getLineLeft leaves out the text indent. Elsewhere it is right, and this position is not
                // the left edge of a line that starts with right to left text.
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

/** The smallest indent, in pixels, of the lines between [start] and [end], or 0 when they are not in one paragraph. */
private fun TextLayoutResult.getIndent(start: Int, end: Int): Float {
    val textStyle = layoutInput.style
    val paragraphStyles = layoutInput.text.paragraphStyles
    // This runs on each draw and a document has a style for every paragraph, in order. So don't go through them all.
    val index = paragraphStyles.binarySearch { if (it.start <= start) -1 else 1 }.inv() - 1
    val paragraphStyle = paragraphStyles.getOrNull(index)?.takeIf { end <= it.end }
    if (paragraphStyle == null && paragraphStyles.isNotEmpty()) return 0f

    val textIndent = paragraphStyle?.item?.textIndent ?: textStyle.textIndent ?: return 0f
    val paragraphStart = paragraphStyle?.start ?: 0

    fun TextUnit.toIndentPx(): Float = when {
        isSp -> with(layoutInput.density) { toPx() }
        isEm && textStyle.fontSize.isSp -> value * with(layoutInput.density) { textStyle.fontSize.toPx() }
        else -> 0f
    }

    val restLine = textIndent.restLine.toIndentPx()
    // Android gives each line after a line break the indent of a first line.
    val isFirstLine = start == paragraphStart || layoutInput.text[start - 1] == '\n'
    return if (isFirstLine) min(textIndent.firstLine.toIndentPx(), restLine) else restLine
}
