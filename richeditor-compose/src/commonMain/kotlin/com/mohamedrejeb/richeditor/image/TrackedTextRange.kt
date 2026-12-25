package com.mohamedrejeb.richeditor.image

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import com.mohamedrejeb.richeditor.model.differingPart

/** A range that stays at its place in a text that is edited. Text added at its edges is outside of it. */
internal class TrackedTextRange(private var text: AnnotatedString, range: TextRange) {
    var range: TextRange = TextRange(range.min, range.max)
        private set

    /** Whether the text inside the range is still the same. */
    var isUnchanged: Boolean = true
        private set

    /** Moves the range along with the edit from the last text to [newText], which left the caret at [caret]. */
    fun update(newText: AnnotatedString, caret: Int) {
        val oldText = text
        text = newText
        val edit = differingPart(oldText.text, newText.text, caret) ?: return
        val start = edit.originalRange.min
        val end = edit.originalRange.max
        val newEnd = start + edit.newText.length

        if (start < range.max && end > range.min) isUnchanged = false

        fun move(position: Int): Int = when {
            position <= start -> position
            position >= end -> position - end + newEnd
            else -> moveInParagraph(oldText, newText, position) ?: newEnd
        }
        range = TextRange(move(range.min), move(range.max))
    }

    /**
     * An edit of several paragraphs, such as making a list of them, changes the start of each. The
     * place in a paragraph is then as far from its end as before. Null if there are more or fewer paragraphs.
     */
    private fun moveInParagraph(oldText: AnnotatedString, newText: AnnotatedString, position: Int): Int? {
        val old = oldText.paragraphStyles
        val new = newText.paragraphStyles
        if (old.size != new.size) return null
        val index = old.indexOfLast { it.start <= position }
        if (index == -1) return null
        return (new[index].end - (old[index].end - position)).coerceIn(new[index].start, new[index].end)
    }
}
