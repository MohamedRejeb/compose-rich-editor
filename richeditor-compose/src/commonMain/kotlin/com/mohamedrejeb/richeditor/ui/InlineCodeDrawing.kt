package com.mohamedrejeb.richeditor.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.util.fastForEach
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.utils.getBoundingBoxes

/** The background and the border of the code at [range], one box for each line it is on. */
@OptIn(ExperimentalRichTextApi::class)
internal fun DrawScope.drawInlineCode(
    style: InlineCodeStyle,
    layout: TextLayoutResult,
    range: TextRange,
    offset: Offset = Offset.Zero,
) {
    val cornerRadius = CornerRadius(style.cornerRadius.toPx())
    val padding = style.contentPadding
    val leftPadding = padding.calculateLeftPadding(layoutDirection).toPx()
    val rightPadding = padding.calculateRightPadding(layoutDirection).toPx()
    val topPadding = padding.calculateTopPadding().toPx()
    val bottomPadding = padding.calculateBottomPadding().toPx()
    val border = Stroke(style.borderWidth.toPx()).takeIf { style.borderColor.isSpecified && it.width > 0f }
    // Code that ends where its line breaks also has a box on the next line, with no code in it.
    val nextLine = layout.getLineForOffset(range.max).takeIf { layout.getLineStart(it) == range.max }
    val nextLineTop = nextLine?.let { layout.getLineTop(it) }
    layout.getBoundingBoxes(range.min, range.max).fastForEach { box ->
        if (box.top == nextLineTop) return@fastForEach
        val left = minOf(box.left, box.right) - leftPadding
        val right = maxOf(box.left, box.right) + rightPadding
        val topLeft = Offset(left, box.top - topPadding) + offset
        val size = Size(right - left, box.height + topPadding + bottomPadding)
        drawRoundRect(style.background, topLeft, size, cornerRadius)
        if (border != null) drawRoundRect(style.borderColor, topLeft, size, cornerRadius, border)
    }
}
