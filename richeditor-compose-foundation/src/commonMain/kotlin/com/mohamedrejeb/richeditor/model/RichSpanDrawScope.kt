package com.mohamedrejeb.richeditor.model

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.util.fastMap
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.ui.RichTextStyle
import com.mohamedrejeb.richeditor.utils.getBoundingBoxes

/** Where [RichSpanStyle.drawBehind] draws: behind the text of one span, in one text or editor. */
@ExperimentalRichTextApi
public interface RichSpanDrawScope : DrawScope {
    /** The style of the text or editor that draws the span. */
    public val style: RichTextStyle

    /** Where the span is, one rectangle for each line it is on, in the coordinates of this scope. */
    public val lineBounds: List<Rect>
}

@OptIn(ExperimentalRichTextApi::class)
internal class LaidOutSpanDrawScope(
    drawScope: DrawScope,
    override val style: RichTextStyle,
    layout: TextLayoutResult,
    range: TextRange,
    startPadding: Float,
    topPadding: Float,
) : RichSpanDrawScope, DrawScope by drawScope {
    override val lineBounds: List<Rect> by lazy(LazyThreadSafetyMode.NONE) {
        layout.getBoundingBoxes(range.min, range.max, flattenForFullParagraphs = true)
            .fastMap { it.translate(startPadding, topPadding) }
    }
}
