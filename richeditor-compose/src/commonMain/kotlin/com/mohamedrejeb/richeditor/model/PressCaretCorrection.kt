package com.mohamedrejeb.richeditor.model

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.TextRange
import kotlin.math.abs

/**
 * Moves a caret that a press past the end of a paragraph put on the next paragraph back onto
 * the pressed line.
 *
 * Every paragraph is laid out on its own, and the platform hit test lets the caret sit after
 * the final character only on the last line of a layout. With one layout per paragraph that
 * is every paragraph's last line, so a press in the empty space after it reports the
 * paragraph's end offset. That offset is also the next paragraph's first offset, and it
 * renders there.
 *
 * Runs inside the InputTransformation, so the corrected caret is the only one committed.
 */
@OptIn(ExperimentalFoundationApi::class)
internal fun RichTextState.correctPressCaret(buffer: TextFieldBuffer) {
    pressCorrectedCaret = null

    val press = pressForCaretCorrection() ?: return
    if (singleParagraphMode || buffer.changes.changeCount != 0) return

    val caret = buffer.selection
    if (!caret.collapsed) return

    val layout = documentLayout(buffer.length) ?: return

    val pressedLine = layout.getLineForVerticalPosition(
        press.y.coerceIn(0f, layout.size.height.toFloat())
    )
    if (layout.isPressOnEmptyLastLine(caret.start, buffer.length, pressedLine)) {
        buffer.selection = TextRange(buffer.length)
        pressCorrectedCaret = buffer.length
        return
    }
    if (!isLaterParagraphStart(caret.start)) return
    if (layout.getLineForOffset(caret.start) <= pressedLine) return

    // One back is the separator's own position, which renders at the end of the pressed line.
    buffer.selection = TextRange(caret.start - 1)
    pressCorrectedCaret = caret.start - 1
}

/** Where a selection that is dragged starts: the caret, word or paragraph a press at [press] is on. */
internal fun RichTextState.dragStartAt(press: Offset, clicks: Int, extendsSelection: Boolean): DragStart? {
    val map = textLayoutOwner?.window?.map ?: return null
    val layout = documentLayout(annotatedString.length) ?: return null
    val offset = layout.getOffsetForPosition(press)
    val range = when {
        extendsSelection -> TextRange(selection.start)
        clicks == 1 -> TextRange(offset)
        clicks == 2 -> layout.getWordBoundary(offset)
        else -> paragraphTextRangeAt(offset) ?: TextRange(offset)
    }
    return DragStart(range, map.toLayout(range))
}

/** The [range] a drag starts at in the document, and in the shortened text when it began. */
internal class DragStart(val range: TextRange, val inLayout: TextRange)

/**
 * Keeps the start of a selection that is being dragged. The text field remembers it as an offset of the text it
 * shows, and [LayoutWindow] changes that text while the drag scrolls it. Nothing happens while that offset is right.
 */
@OptIn(ExperimentalFoundationApi::class)
internal fun RichTextState.keepDragStart(buffer: TextFieldBuffer) {
    val window = textLayoutOwner?.window ?: return
    val start = window.dragStart ?: return
    if (!isPointerDown || buffer.changes.changeCount != 0 || window.map.toLayout(start.range) == start.inLayout) return

    // The end of the selection that is not where the text field thinks the drag started is under the pointer.
    val selection = buffer.selection
    val wrong = window.map.toDocument(start.inLayout.min)
    val pointer = if (abs(selection.min - wrong) <= abs(selection.max - wrong)) selection.max else selection.min
    val from = if (pointer < start.range.min) start.range.max else start.range.min
    val range = TextRange(minOf(from, pointer), maxOf(from, pointer))
    buffer.selection = if (selection.reversed) TextRange(range.max, range.min) else range
}

/**
 * Whether a press on the empty last paragraph's line left the caret on the separator in front
 * of it. The [EmptyLineAnchor] replaces that separator with two characters, and a hit between
 * them maps back to the separator, which renders at the end of the line above.
 */
internal fun DocumentLayout.isPressOnEmptyLastLine(caret: Int, modelLength: Int, pressedLine: Int): Boolean =
    caret == modelLength - 1 &&
        hasAnchor(modelLength) &&
        pressedLine == lineCount - 1 &&
        getLineForOffset(caret) < pressedLine
