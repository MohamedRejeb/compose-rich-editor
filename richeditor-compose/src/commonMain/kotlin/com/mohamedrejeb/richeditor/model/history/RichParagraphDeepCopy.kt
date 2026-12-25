package com.mohamedrejeb.richeditor.model.history

import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichSpan
import com.mohamedrejeb.richeditor.paragraph.RichParagraph
import com.mohamedrejeb.richeditor.paragraph.type.OrderedList

/**
 * Returns a detached deep copy of this paragraph. The copied paragraph and all of its
 * descendant spans are fresh instances with no reference back to the original tree, so
 * mutating the copy cannot affect the original. Used by the history system to capture
 * immutable snapshots.
 */
@OptIn(ExperimentalRichTextApi::class)
internal fun RichParagraph.deepCopy(): RichParagraph {
    val copiedType = type.copy()
    val new = RichParagraph(
        key = key,
        paragraphStyle = paragraphStyle,
        type = copiedType,
        isFromLineBreak = isFromLineBreak,
        headingStyle = headingStyle,
        quote = quote,
        listDepth = listDepth,
        unknownBlock = unknownBlock,
    )
    new.laidOutHeight = laidOutHeight
    children.forEach { child ->
        new.children.add(child.deepCopyInto(newParagraph = new, newParent = null))
    }
    // Paragraph type's startRichSpan carries a paragraph back-pointer that must point at
    // the freshly copied paragraph, not the one the type was created against.
    copiedType.startRichSpan.paragraph = new
    return new
}

/**
 * Whether a [deepCopy] of this paragraph would be the same as [copy], an earlier one. Where the text is in the
 * document does not count, because it is worked out again when a snapshot is restored. Everything else that
 * [deepCopy] copies has to be compared here, or an undo step misses that change.
 */
@OptIn(ExperimentalRichTextApi::class)
internal fun RichParagraph.isSameAsCopy(copy: RichParagraph): Boolean =
    key == copy.key &&
        paragraphStyle == copy.paragraphStyle &&
        type::class == copy.type::class &&
        type == copy.type &&
        (type as? OrderedList)?.startFrom == (copy.type as? OrderedList)?.startFrom &&
        type.startRichSpan.text == copy.type.startRichSpan.text &&
        isFromLineBreak == copy.isFromLineBreak &&
        headingStyle == copy.headingStyle &&
        quote == copy.quote &&
        listDepth == copy.listDepth &&
        unknownBlock === copy.unknownBlock &&
        children.areSameAs(copy.children)

@OptIn(ExperimentalRichTextApi::class)
private fun List<RichSpan>.areSameAs(copies: List<RichSpan>): Boolean {
    if (size != copies.size) return false
    for (index in indices) {
        val span = this[index]
        val copy = copies[index]
        if (span.key != copy.key || span.text != copy.text || span.spanStyle != copy.spanStyle ||
            span.richSpanStyle !== copy.richSpanStyle || !span.children.areSameAs(copy.children)
        ) return false
    }
    return true
}

/** Copies of these paragraphs. Those that are the same in [previous], from the start and from the end, are shared. */
internal fun List<RichParagraph>.copiesSharedWith(previous: List<RichParagraph>?): List<RichParagraph> {
    if (previous == null) return map { it.deepCopy() }
    val shorter = minOf(size, previous.size)
    var start = 0
    while (start < shorter && this[start].isSameAsCopy(previous[start])) start++
    if (start == size && size == previous.size) return previous
    var end = 0
    while (end < shorter - start && this[lastIndex - end].isSameAsCopy(previous[previous.lastIndex - end])) end++
    return List(size) { index ->
        when {
            index < start -> previous[index]
            index >= size - end -> previous[previous.size - (size - index)]
            else -> this[index].deepCopy()
        }
    }
}

@OptIn(ExperimentalRichTextApi::class)
private fun RichSpan.deepCopyInto(newParagraph: RichParagraph, newParent: RichSpan?): RichSpan {
    val new = RichSpan(
        key = key,
        paragraph = newParagraph,
        parent = newParent,
        text = text,
        textRange = textRange,
        spanStyle = spanStyle,
        richSpanStyle = richSpanStyle,
    )
    children.forEach { child ->
        new.children.add(child.deepCopyInto(newParagraph = newParagraph, newParent = new))
    }
    return new
}
