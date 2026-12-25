package com.mohamedrejeb.richeditor.model

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.em

/**
 * How the text keeps room free for a composable: [spanStyle] makes its character as wide as the composable, and
 * [paragraphStyle] makes its line as tall. A checkbox takes the room of its character, so it has no [paragraphStyle].
 */
internal data class ReservedLine(val spanStyle: SpanStyle, val paragraphStyle: ParagraphStyle?) {
    companion object {
        /** Hides a character that a composable is drawn over. */
        val Hidden = ReservedLine(SpanStyle(color = Color.Transparent), paragraphStyle = null)

        /**
         * A line that is [height] times the size of its font tall. It is not in sp, because Android makes large sp sizes
         * grow less with the font size of the device than the size of the font.
         */
        fun paragraphStyle(height: Float): ParagraphStyle = ParagraphStyle(
            lineHeight = height.em,
            lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
        )
    }
}

/** The room that each block of [state] keeps free in the layout of this composable. */
internal fun TextLayoutSource.reservedLines(state: RichTextState, textLength: Int): Map<TextRange, ReservedLine> {
    val sizes = blockSizes
    if (sizes.isEmpty() && !hasOwnTaskBoxes) return emptyMap()
    val lines = mutableMapOf<TextRange, ReservedLine>()
    state.renderedLineBlocks.forEach { block ->
        // A new text is set before its blocks, and an Android editor asks in between.
        if (block.range.max > textLength) return@forEach
        val line = if (block.isTaskBox) ReservedLine.Hidden.takeIf { hasOwnTaskBoxes } else sizes[block.id]
        if (line != null) lines[block.range] = line
    }
    return lines
}

/** This text with the room for its blocks, for a text that no editor lays out. */
internal fun AnnotatedString.withReservedLines(lines: Map<TextRange, ReservedLine>): AnnotatedString {
    if (lines.isEmpty()) return this
    val text = mapAnnotations { range ->
        val style = range.item
        // A word that is being composed can be in front of the block.
        val reserved = lines.entries.firstOrNull { it.value.paragraphStyle != null && it.key.min in range.start..<range.end }?.value?.paragraphStyle
        if (style is ParagraphStyle && reserved != null && range.start != range.end)
            AnnotatedString.Range(style.merge(reserved), range.start, range.end, range.tag)
        else
            range
    }
    return AnnotatedString.Builder(text).apply {
        lines.forEach { (range, line) -> addStyle(line.spanStyle, range.min, range.max) }
    }.toAnnotatedString()
}
