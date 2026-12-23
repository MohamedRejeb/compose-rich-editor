package com.mohamedrejeb.richeditor.ui.viewer

import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.isSpecified
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextSpanMark
import com.mohamedrejeb.richeditor.parser.utils.usableLineHeightOrUnspecified
import com.mohamedrejeb.richeditor.parser.utils.withUsableValues
import kotlin.math.abs

/**
 * The largest font size, line height and letter spacing the viewer draws, in sp. It is lower than
 * the limit of a loaded document, because a viewer has no limit for the height of a text, which is
 * its length times this, and Compose throws when a layout gets too high.
 */
private const val MaxFontSp = 200f

/** This size without the ones that are too large next to a font size of [fontSize] sp. */
private fun TextUnit.unlessTooLarge(fontSize: Float): TextUnit =
    if (abs(inSp(fontSize)) > MaxFontSp) TextUnit.Unspecified else this

/** This size in sp for a text of [fontSize] sp. */
internal fun TextUnit.inSp(fontSize: Float): Float = if (isEm) value * fontSize else value

/** A line height for a paragraph whose largest text is [fontSize] sp. */
internal fun TextUnit.drawableLineHeightOrUnspecified(fontSize: Float): TextUnit =
    usableLineHeightOrUnspecified().unlessTooLarge(fontSize)

/** This style without the values that cannot be drawn, for a span in a text of [fontSize] sp. */
internal fun SpanStyle.drawable(fontSize: Float): SpanStyle = withUsableValues().run {
    val ownSize = this.fontSize.unlessTooLarge(fontSize)
    copy(
        fontSize = ownSize,
        letterSpacing = letterSpacing.unlessTooLarge(if (ownSize.isSpecified) ownSize.inSp(fontSize) else fontSize),
    )
}

/** The size of the largest text among [spans] in a text of [fontSize] sp, in sp. */
@OptIn(ExperimentalRichTextApi::class)
internal fun largestFontSize(spans: List<RichTextSpanMark>, fontSize: Float): Float =
    spans.maxOfOrNull { mark ->
        (mark as? RichTextSpanMark.FontSize)?.size?.unlessTooLarge(fontSize)?.takeIf { it.isSpecified }?.inSp(fontSize) ?: fontSize
    }?.coerceAtLeast(fontSize) ?: fontSize
