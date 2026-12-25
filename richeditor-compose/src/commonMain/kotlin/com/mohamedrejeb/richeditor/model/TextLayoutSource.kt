package com.mohamedrejeb.richeditor.model

import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.sp

/** One composable that lays out the text of a [RichTextState]. Several can share a state. */
internal class TextLayoutSource(private val state: RichTextState, val isEditor: Boolean) {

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

    /** The look given to this composable, or null for the one in [RichTextState.config]. */
    var look: RichTextConfig? by mutableStateOf(null)

    /** Measures list markers in the text style and density of this composable. */
    var markers: MarkerMeasurer? by mutableStateOf(null)

    private val tokens = CodeBlockTokenCache()

    /** What this composable draws. The state is only read for it, so composables cannot disturb each other. */
    val rendered: RenderedRichText by derivedStateOf {
        state.renderRevision
        val markers = markers
        state.render(
            look = look ?: state.config,
            tokens = tokens,
            maskedSelection = if (isEditor) state.maskedSelection else TextRange.Zero,
        ) { text, style -> markers?.widthOf(text, style) ?: 0.sp }
    }

    /**
     * Whether each first and last line of a code block took more than one row, in the last layout. Until
     * there is one, that of the composable that showed the state before, such as a list item scrolled away.
     */
    var measuredCodeLines: List<Pair<String, Boolean>> = state.lastMeasuredCodeLines
        private set
    /** The layout [measuredCodeLines] come from. A text is drawn more often than it is laid out. */
    var codeLinesLayout: TextLayoutResult? = null
    private var codeLinesRevision by mutableIntStateOf(0)

    /**
     * Remembers which code lines wrap in the layout that is drawn. A parent that asks an editor for its
     * size gets layouts of other widths before that one, so `onTextLayout` is too early.
     */
    fun onDrawn() = Snapshot.withoutReadObservation {
        val layout = layoutResult ?: return@withoutReadObservation
        val rendered = rendered
        if (layout === codeLinesLayout || !layout.isForModelText(rendered.text.length)) return@withoutReadObservation
        codeLinesLayout = layout
        val codeLines = rendered.codeBlocks.flatMap { it.edgeLines }
        onCodeLinesLaidOut(rendered.text.text, codeLines, layout.wrapsOf(codeLines))
    }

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
}
