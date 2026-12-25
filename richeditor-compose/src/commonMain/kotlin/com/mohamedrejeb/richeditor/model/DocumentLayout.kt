package com.mohamedrejeb.richeditor.model

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.unit.IntSize

/**
 * The layout of the editor, asked with offsets of the document. The text that was laid out can be shorter, see
 * [LayoutWindow], and code that uses the offsets of the document on the [layout] itself is wrong then.
 */
internal class DocumentLayout(val layout: TextLayoutResult, private val map: OffsetMap) {
    val size: IntSize get() = layout.size
    val lineCount: Int get() = layout.lineCount

    /** Whether the empty last paragraph has the [EmptyLineAnchor]. */
    fun hasAnchor(modelLength: Int): Boolean =
        layout.layoutInput.text.length > if (map.hidden.isEmpty()) modelLength else map.layoutLength

    fun getLineForOffset(offset: Int): Int = layout.getLineForOffset(map.toLayout(offset))
    fun getLineForVerticalPosition(y: Float): Int = layout.getLineForVerticalPosition(y)
    fun getLineStart(line: Int): Int = map.toDocument(layout.getLineStart(line))
    fun getLineEnd(line: Int, visibleEnd: Boolean = false): Int = map.toDocument(layout.getLineEnd(line, visibleEnd))
    fun getLineTop(line: Int): Float = layout.getLineTop(line)
    fun getLineBottom(line: Int): Float = layout.getLineBottom(line)
    fun getLineBaseline(line: Int): Float = layout.getLineBaseline(line)
    fun getOffsetForPosition(position: Offset): Int = map.toDocument(layout.getOffsetForPosition(position))
    fun getWordBoundary(offset: Int): TextRange =
        layout.getWordBoundary(map.toLayout(offset)).let { TextRange(map.toDocument(it.start), map.toDocument(it.end)) }
    fun getBoundingBox(offset: Int): Rect = layout.getBoundingBox(map.toLayout(offset))
    fun getCursorRect(offset: Int): Rect = layout.getCursorRect(map.toLayout(offset))
    fun getParagraphDirection(offset: Int): ResolvedTextDirection = layout.getParagraphDirection(map.toLayout(offset))
    fun getHorizontalPosition(offset: Int, usePrimaryDirection: Boolean): Float =
        layout.getHorizontalPosition(map.toLayout(offset), usePrimaryDirection)
}

/** The layout that presses and popups refer to, for the text it was made of. */
internal fun RichTextState.documentLayout(): DocumentLayout? =
    textLayoutResult?.let { DocumentLayout(it, textLayoutOwner?.window?.map ?: OffsetMap.None) }

/** The same, or null when it is not of a text with [modelLength] characters, which is the case right after an edit. */
internal fun RichTextState.documentLayout(modelLength: Int): DocumentLayout? {
    val layout = textLayoutResult ?: return null
    val map = textLayoutOwner?.window?.map ?: OffsetMap.None
    return if (layout.isFor(map, modelLength)) DocumentLayout(layout, map) else null
}
