package com.mohamedrejeb.richeditor.ui.viewer

import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.unit.TextUnit
import com.mohamedrejeb.richeditor.parser.utils.usableLineHeightOrUnspecified
import com.mohamedrejeb.richeditor.parser.utils.withUsableValues
import kotlin.math.abs

/**
 * The largest font size, line height and letter spacing the viewer draws, in sp. It is lower than
 * the limit of a loaded document, because a viewer has no limit for the height of a text, which is
 * its length times this, and Compose throws when a layout gets too high.
 */
private const val MaxFontSp = 200f

private fun TextUnit.unlessTooLarge(): TextUnit = if (isSp && abs(value) > MaxFontSp) TextUnit.Unspecified else this

internal fun TextUnit.drawableLineHeightOrUnspecified(): TextUnit = usableLineHeightOrUnspecified().unlessTooLarge()

/** This style without the values that cannot be drawn. */
internal fun SpanStyle.drawable(): SpanStyle = withUsableValues().run {
    copy(fontSize = fontSize.unlessTooLarge(), letterSpacing = letterSpacing.unlessTooLarge())
}
