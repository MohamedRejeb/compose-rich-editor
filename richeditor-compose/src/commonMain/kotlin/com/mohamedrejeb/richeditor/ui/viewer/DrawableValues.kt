package com.mohamedrejeb.richeditor.ui.viewer

import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.isUnspecified
import kotlin.math.abs

/*
 * A document can carry any number, and Compose throws on some of them in layout, where an app
 * cannot catch it. A value past these limits, far above real documents, is treated as not set.
 */

private const val MaxSp = 1000f
private const val MaxEm = 10f

private fun TextUnit.isDrawable(): Boolean = isUnspecified || abs(value) <= if (isEm) MaxEm else MaxSp

private fun TextUnit.isDrawableSize(): Boolean = isUnspecified || (isDrawable() && value >= 0f)

internal fun TextUnit.drawableSizeOrUnspecified(): TextUnit = if (isDrawableSize()) this else TextUnit.Unspecified

internal fun TextIndent.drawableOrNull(): TextIndent? =
    takeIf { firstLine.isDrawable() && restLine.isDrawable() }

internal fun SpanStyle.drawable(): SpanStyle = copy(
    fontSize = fontSize.drawableSizeOrUnspecified(),
    letterSpacing = if (letterSpacing.isDrawable()) letterSpacing else TextUnit.Unspecified,
    baselineShift = baselineShift?.takeIf { abs(it.multiplier) <= MaxEm },
    shadow = shadow?.takeIf {
        abs(it.offset.x) <= MaxSp && abs(it.offset.y) <= MaxSp && it.blurRadius in 0f..MaxSp
    },
)
