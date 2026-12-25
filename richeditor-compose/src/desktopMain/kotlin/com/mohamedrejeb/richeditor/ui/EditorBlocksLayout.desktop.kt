package com.mohamedrejeb.richeditor.ui

import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.unit.Density

internal actual fun reservedWidthStyle(natural: Float, wanted: Float, density: Density): SpanStyle =
    // Skia has no horizontal scale for a part of a text.
    SpanStyle(letterSpacing = with(density) { (wanted - natural).toSp() })
