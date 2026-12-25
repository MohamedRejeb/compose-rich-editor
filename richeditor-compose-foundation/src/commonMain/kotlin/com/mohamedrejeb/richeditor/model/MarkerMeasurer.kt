package com.mohamedrejeb.richeditor.model

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import kotlin.math.absoluteValue

/** Widths of list markers in [style] and [density]. Measured before the text is laid out, so no layout has to correct them. */
internal class MarkerMeasurer(
    private val measurer: TextMeasurer,
    private val fonts: FontFamily.Resolver,
    val style: TextStyle,
    val density: Density,
) {
    private data class Marker(val text: String, val style: SpanStyle, val font: Any)

    private val widths = HashMap<Marker, TextUnit>()

    fun widthOf(text: String, markerStyle: SpanStyle): TextUnit {
        val merged = style.merge(markerStyle)
        // Observed, so a font that arrives late (web) measures its markers again.
        val font = fonts.resolve(
            merged.fontFamily,
            merged.fontWeight ?: FontWeight.Normal,
            merged.fontStyle ?: FontStyle.Normal,
            merged.fontSynthesis ?: FontSynthesis.All,
        ).value
        return widths.getOrPut(Marker(text, markerStyle, font)) {
            // The marker ends with a space, which a line does not count when it is last.
            val layout = measurer.measure(
                text = AnnotatedString(text + StartTextWidthSentinel, markerStyle),
                style = style,
                softWrap = false,
                density = density,
            )
            with(density) { layout.getHorizontalPosition(text.length, usePrimaryDirection = true).absoluteValue.toSp() }
        }
    }
}
