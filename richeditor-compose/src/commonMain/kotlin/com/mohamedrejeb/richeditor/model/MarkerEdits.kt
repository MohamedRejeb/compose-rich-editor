package com.mohamedrejeb.richeditor.model

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue

/**
 * Replaces list markers in [value], and copies the text once for all of them when they come in the order of the text.
 * Offsets are those of the text with the replacements made so far.
 */
internal class MarkerEdits(
    private val value: TextFieldValue,
    private val changeStart: Int = value.selection.min,
) {

    private var source = value.text
    private var copied = 0
    private val edited = StringBuilder()
    private var hasEdits = false

    var selectionMin = value.selection.min
        private set
    private var selectionMax = value.selection.max

    /** How much longer the edited text is than the part of [source] it replaces. */
    private val growth get() = edited.length - copied

    /** The length of the text before the replacements. */
    val originalLength = value.text.length

    val textLength get() = source.length + growth

    /**
     * Where [offset] of the text before [value] is now. [value] is that text with one change at [changeStart], or the
     * same text. The markers replaced so far have to be above [offset].
     */
    fun currentOffset(offset: Int, textLengthBefore: Int): Int {
        val changedLength = if (offset >= changeStart) value.text.length - textLengthBefore else 0
        return offset + changedLength + (textLength - value.text.length)
    }

    /** Replaces the marker of [oldLength] that ends at [contentStart], and moves the selection with its text. */
    fun replaceMarker(contentStart: Int, oldLength: Int, newMarker: String) {
        val markerStart = (contentStart - oldLength).coerceAtLeast(0)
        if (markerStart < edited.length) {
            // Before the last marker: start over from the text as it is now.
            source = text()
            copied = 0
            edited.clear()
        }

        val shift = growth
        edited.append(source, copied, markerStart - shift)
        edited.append(newMarker)
        copied = contentStart - shift
        hasEdits = true

        val delta = newMarker.length - oldLength
        if (selectionMin >= contentStart) selectionMin = (selectionMin + delta).coerceAtLeast(0)
        if (selectionMax >= contentStart) selectionMax = (selectionMax + delta).coerceAtLeast(0)
    }

    fun result(): TextFieldValue =
        if (hasEdits) value.copy(text = text(), selection = TextRange(selectionMin, selectionMax)) else value

    private fun text(): String = edited.toString() + source.substring(copied)
}
