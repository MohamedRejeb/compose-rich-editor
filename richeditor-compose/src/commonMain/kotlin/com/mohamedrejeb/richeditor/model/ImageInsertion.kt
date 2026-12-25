package com.mohamedrejeb.richeditor.model

import androidx.compose.ui.text.TextRange
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.paragraph.RichParagraph
import com.mohamedrejeb.richeditor.paragraph.type.CodeBlock
import com.mohamedrejeb.richeditor.utils.InlineContentPlaceholder

/** Whether an image is allowed here: with [RichTextFeature.Image], and not in a code block. */
@OptIn(ExperimentalRichTextApi::class)
internal fun RichTextState.canInsertImageAt(position: Int): Boolean =
    RichTextFeature.Image in config.features &&
        getRichSpanByTextIndex(position - 1, ignoreCustomFiltering = true)?.paragraph?.type !is CodeBlock

/** Puts [images] in the place of [range] as one undo step. A caret elsewhere stays with its text. */
@OptIn(ExperimentalRichTextApi::class)
internal fun RichTextState.replaceWithImages(range: TextRange, images: List<RichSpanStyle.Image>) {
    if (images.isEmpty() || !canInsertImageAt(range.min)) return
    val selectionBefore = selection
    val lengthBefore = annotatedString.text.length

    history.group {
        removeTextRange(range)
        val position = behindListMarker(range.min.coerceAtMost(annotatedString.text.length))
        val paragraph = RichParagraph()
        images.mapTo(paragraph.children) {
            RichSpan(paragraph = paragraph, text = InlineContentPlaceholder, richSpanStyle = it)
        }
        insertInlineParagraph(paragraph, position)
    }

    val added = annotatedString.text.length - lengthBefore
    fun move(offset: Int): Int = if (offset < range.min) offset else maxOf(offset, range.max) + added
    selection = TextRange(move(selectionBefore.start), move(selectionBefore.end))
}

/** The start of the text of a list item, when [position] is in front of its marker or in it. */
private fun RichTextState.behindListMarker(position: Int): Int {
    val marker = richParagraphList.firstOrNull { paragraph ->
        val range = paragraph.type.startRichSpan.textRange
        !range.collapsed && position >= range.min && position < range.max
    }
    return marker?.type?.startRichSpan?.textRange?.max ?: position
}
