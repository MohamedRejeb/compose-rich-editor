package com.mohamedrejeb.richeditor.ui

import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.style.TextGeometricTransform
import androidx.compose.ui.unit.Density

internal actual fun reservedWidthStyle(natural: Float, wanted: Float, density: Density): SpanStyle =
    // Letter spacing is dropped at the edges of a line from Android 15 on.
    if (natural > 0f) SpanStyle(textGeometricTransform = TextGeometricTransform(scaleX = wanted / natural))
    else SpanStyle(letterSpacing = with(density) { wanted.toSp() })
