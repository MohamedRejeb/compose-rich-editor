package com.mohamedrejeb.richeditor.model

import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit

/** One composable that lays out the text of a [RichTextState]. Several can share a state. */
internal class TextLayoutSource(state: RichTextState, val isEditor: Boolean) {

    /**
     * Must stay the same instance as long as an editor shows the state: BTF2 keys its transformed
     * state on it, and a new instance restarts the input session. Style-only changes reach
     * BTF2 through the snapshot state that the transformation reads.
     */
    val outputTransformation: OutputTransformation =
        OutputTransformation { state.applyRichTextStyles(this, this@TextLayoutSource) }

    var isFocused: Boolean = false

    /** The room each block keeps free in this layout, as it was measured last. */
    var blockSizes: Map<LineBlockId, ReservedLine> by mutableStateOf(emptyMap())

    /** Whether composables are drawn in the place of the lines of dividers. */
    var hasOwnDividers: Boolean by mutableStateOf(false)

    /** The checkboxes that composables are drawn in the place of. */
    var hasOwnTaskBoxes: Boolean by mutableStateOf(false)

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
     * Whether each first and last line of a code block took more than one row, in the last layout. Until
     * there is one, that of the composable that showed the state before, such as a list item scrolled away.
     */
    var measuredCodeLines: List<Pair<String, Boolean>> = state.lastMeasuredCodeLines
        private set
    /** The layout [measuredCodeLines] come from. A text is drawn more often than it is laid out. */
    var codeLinesLayout: TextLayoutResult? = null
    private var codeLinesRevision by mutableIntStateOf(0)

    /** The starts of the lines among [lines] of [text] that wrap, as far as the last layout can tell. */
    fun wrappedCodeLines(text: String, lines: List<TextRange>): Set<Int> {
        codeLinesRevision
        val wraps = guessWraps(text, lines)
        return lines.indices.filter { wraps[it] }.mapTo(mutableSetOf()) { lines[it].start }
    }

    fun onCodeLinesLaidOut(text: String, lines: List<TextRange>, wraps: List<Boolean>) {
        val changed = guessWraps(text, lines) != wraps
        measuredCodeLines = lines.mapIndexed { index, line ->
            measuredCodeLines.getOrNull(index)?.takeIf { it.second == wraps[index] && text.hasLine(it.first, line) }
                ?: (text.substring(line.start, line.end) to wraps[index])
        }
        if (changed) codeLinesRevision++
    }

    /** A line that is typed in keeps its place, and one that moves keeps its text. */
    private fun guessWraps(text: String, lines: List<TextRange>): List<Boolean> {
        val wrapsByCode by lazy(LazyThreadSafetyMode.NONE) { measuredCodeLines.toMap() }
        return lines.mapIndexed { index, line ->
            val samePlace = measuredCodeLines.getOrNull(index)
            when {
                // A new text is set before its blocks, and an Android editor asks in between.
                line.end > text.length -> false
                line.length <= 1 || measuredCodeLines.isEmpty() -> false
                samePlace != null && text.hasLine(samePlace.first, line) -> samePlace.second
                else -> wrapsByCode[text.substring(line.start, line.end)] ?: (samePlace?.second == true)
            }
        }
    }

    private fun String.hasLine(code: String, line: TextRange): Boolean =
        code.length == line.length && startsWith(code, line.start)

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
