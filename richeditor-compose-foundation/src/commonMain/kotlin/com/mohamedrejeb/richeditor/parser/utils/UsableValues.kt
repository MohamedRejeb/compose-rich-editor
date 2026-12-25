package com.mohamedrejeb.richeditor.parser.utils

import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.isUnspecified
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichSpan
import kotlin.math.abs

/*
 * A document can carry any number. Compose throws on some of them when a style is made, such as a
 * negative line height, and on others later in layout, where an app cannot catch it. The limits
 * here are far above what a real document uses and far below what a layout can take. A value over
 * its limit is treated as not set.
 */

/** The largest size in a text style, in sp. */
internal const val MaxTextSize = 1000f

private const val MaxRelativeLineHeight = 10f

/** As a multiple of the font size. */
private const val MaxBaselineShift = 10f

/** The font size that a relative size is a multiple of when a document names none. */
private const val BaseFontSize = 16f

/** Whether this size is finite and at most [MaxTextSize] in either direction. */
private fun TextUnit.isUsable(fontSize: Float = BaseFontSize): Boolean =
    abs(if (isEm) value * fontSize else value) <= MaxTextSize

/** This font size for a text in one of the size [around], which a relative size is a part of. */
internal fun TextUnit.within(around: TextUnit): TextUnit =
    if (!isEm || around.isUnspecified) this else (around * value).takeIf { it.isUsable() } ?: around

internal fun TextUnit.usableLineHeightOrUnspecified(): TextUnit {
    val limit = if (isEm) MaxRelativeLineHeight else MaxTextSize
    return if (value in 0f..limit) this else TextUnit.Unspecified
}

internal fun TextIndent.takeIfUsable(): TextIndent? =
    takeIf { (firstLine.isUnspecified || firstLine.isUsable()) && (restLine.isUnspecified || restLine.isUsable()) }

/** This style without the values that cannot be drawn. [parent] is the span it is nested in. */
@OptIn(ExperimentalRichTextApi::class)
internal fun SpanStyle.withUsableValues(parent: RichSpan? = null): SpanStyle {
    val usableFontSize =
        if (fontSize.value >= 0f && fontSize.isUsable(if (fontSize.isEm) parent.largestFontSize() else BaseFontSize)) fontSize
        else TextUnit.Unspecified
    val letterSize = when {
        usableFontSize.isSp -> usableFontSize.value
        usableFontSize.isEm -> usableFontSize.value * parent.largestFontSize()
        else -> parent.largestFontSize()
    }
    val usableLetterSpacing = if (letterSpacing.isUsable(letterSize)) letterSpacing else TextUnit.Unspecified
    val usableBaselineShift = baselineShift?.takeIf { abs(it.multiplier) <= MaxBaselineShift }
    val usableShadow = shadow?.takeIf {
        abs(it.offset.x) <= MaxTextSize && abs(it.offset.y) <= MaxTextSize && abs(it.blurRadius) <= MaxTextSize
    }
    return copy(
        fontSize = usableFontSize,
        letterSpacing = usableLetterSpacing,
        baselineShift = usableBaselineShift,
        shadow = usableShadow,
    )
}

/**
 * The room an image side of [size] sp takes up in the text, next to a side of [otherSide]. A layout
 * can measure one very long side, but not two, and less in pixels than in sp on a sharp screen.
 */
internal fun drawableImageSide(size: Float, otherSide: Float): Float =
    size.coerceIn(
        minimumValue = 0f,
        maximumValue = when {
            otherSide <= 1_000f -> 30_000f
            size <= otherSide -> 4_000f
            else -> 8_000f
        },
    )

/**
 * The largest font size that text in this span can get. Relative sizes multiply with those of the
 * spans around them, and a span without text of its own can later be merged into its child, which
 * takes the size of the span away. So a size that makes the text smaller does not count.
 */
@OptIn(ExperimentalRichTextApi::class)
private fun RichSpan?.largestFontSize(): Float {
    var largest = 0f
    var factor = 1f
    var span = this
    while (span != null) {
        val spanSize = span.spanStyle.fontSize
        if (spanSize.isSp) largest = maxOf(largest, factor * spanSize.value)
        if (spanSize.isEm) factor *= maxOf(1f, spanSize.value)
        span = span.parent
    }
    return maxOf(largest, factor * BaseFontSize)
}
