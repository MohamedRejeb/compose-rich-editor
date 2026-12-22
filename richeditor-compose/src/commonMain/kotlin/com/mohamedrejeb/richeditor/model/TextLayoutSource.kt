package com.mohamedrejeb.richeditor.model

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit

/** One composable that lays out the text of a [RichTextState]. Several can share a state. */
internal class TextLayoutSource(val isEditor: Boolean) {

    var isFocused: Boolean = false

    /** Its own layout, to draw on it and to find what a tap hits. */
    var layoutResult: TextLayoutResult? by mutableStateOf(null)

    /**
     * The width of each list marker, by its text and style, as this composable measured it. Only
     * recorded while the state is shared.
     */
    val markerWidths = mutableMapOf<Pair<String, SpanStyle>, TextUnit>()

    /** What [markerWidths] were measured with. */
    var measuredFor: Pair<TextStyle, Density>? = null

    /**
     * The state has room for one layout, for corrections of the selection and for popups. So an
     * editor needs it more than a rich text, and the focused editor needs it most. Between equals the first
     * keeps it, so the outcome does not depend on the order they are measured in.
     */
    fun takesOverFrom(owner: TextLayoutSource?): Boolean =
        owner == null || need > owner.need

    private val need: Int
        get() = if (isFocused) 2 else if (isEditor) 1 else 0
}
