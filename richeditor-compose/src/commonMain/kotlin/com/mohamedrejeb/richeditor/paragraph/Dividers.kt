package com.mohamedrejeb.richeditor.paragraph

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.util.fastAny
import androidx.compose.ui.util.fastForEach
import androidx.compose.ui.util.fastForEachIndexed
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextQuote
import com.mohamedrejeb.richeditor.model.DividerSpanStyle
import com.mohamedrejeb.richeditor.model.HeadingStyle
import com.mohamedrejeb.richeditor.model.RichSpan
import com.mohamedrejeb.richeditor.model.RichSpanStyle
import com.mohamedrejeb.richeditor.paragraph.type.CodeBlock
import com.mohamedrejeb.richeditor.paragraph.type.DefaultParagraph

/** The text of a divider. It is not drawn, and is what plain text and a screen reader have of the line. */
internal const val DividerText = "---"

/** A divider is a paragraph with one unit of text and nothing else, see [separateLineBlocks]. */
@OptIn(ExperimentalRichTextApi::class)
internal fun dividerParagraph(quote: RichTextQuote? = null, listDepth: Int = 0): RichParagraph =
    lineBlockParagraph(DividerSpanStyle, DividerText, quote, listDepth)

/** Whether a divider is in this paragraph. It can have text beside it only until [separateLineBlocks] ran. */
internal val RichParagraph.isDivider: Boolean get() = children.fastAny { it.isDivider }

/** Whether a divider or an embedded block is in this paragraph, which nothing else can be in. */
internal val RichParagraph.isLineBlock: Boolean get() = children.fastAny { it.isLineBlock }

/** Whether this paragraph is a divider and has no text that an export would lose. */
internal val RichParagraph.isOnlyDivider: Boolean
    get() = isDivider && children.all { it.isDivider || it.isEmpty() }

private val RichSpan.isDivider: Boolean get() = richSpanStyle is DividerSpanStyle && text.isNotEmpty()

private val RichSpan.isLineBlock: Boolean get() = richSpanStyle is LineBlockSpanStyle && text.isNotEmpty()

private fun RichSpan.textLength(): Int {
    var length = text.length
    children.fastForEach { length += it.textLength() }
    return length
}

/** [length] characters more, or fewer when negative, behind [offset] of the text before [separateLineBlocks]. */
internal class SeparatorEdit(val offset: Int, val length: Int)

/**
 * Gives each divider and embedded block a plain paragraph of its own again. An edit puts text next to one when the user types
 * beside it, pastes there, or removes the line break between it and a line of text. A divider put in the
 * place of a paragraph has that paragraph's heading.
 */
@OptIn(ExperimentalRichTextApi::class)
internal fun MutableList<RichParagraph>.separateLineBlocks(): List<SeparatorEdit> {
    fastForEachIndexed { index, paragraph ->
        // The lines above it were a part of the same code until they became a block.
        val type = paragraph.type
        if (type is CodeBlock && !type.isBlockStart && getOrNull(index - 1)?.embeddedBlock != null)
            paragraph.type = CodeBlock(type.language, isBlockStart = true, type.source)
        // Splitting a paragraph in front of a divider leaves the divider's style without its text.
        paragraph.children.fastForEach {
            if (it.richSpanStyle is LineBlockSpanStyle && it.text.isEmpty()) it.richSpanStyle = RichSpanStyle.Default
        }
    }
    if (indices.none { needsSeparation(it) }) return emptyList()

    val edits = mutableListOf<SeparatorEdit>()
    val separated = mutableListOf<RichParagraph>()
    var offset = 0
    fastForEach { paragraph ->
        val startLength = paragraph.type.startRichSpan.text.length
        offset += startLength
        if (!paragraph.isLineBlock) {
            // A line that a `<br>` put below another one is not below that one any more.
            if (separated.lastOrNull()?.isLineBlock == true) paragraph.isFromLineBreak = false
            separated += paragraph
            paragraph.children.fastForEach { offset += it.textLength() }
        } else {
            // The first run of text stays in this paragraph. A divider takes no list or heading from it.
            var isParagraphUsed = false
            var textRun: RichParagraph? = null
            var pieces = 0
            var first: RichParagraph? = null
            val children = paragraph.children.toList()
            // Read before the text is gone, which makes it a line below a `<br>`.
            val blockDepth = paragraph.depthOfBlocksIn
            fun add(piece: RichParagraph, startLength: Int) {
                if (pieces++ > 0) {
                    edits += SeparatorEdit(offset, 1 + startLength)
                    piece.quote = paragraph.quote?.next()
                    piece.isFromLineBreak = false
                    piece.listDepth = maxOf(blockDepth, paragraph.openListDepth)
                }
                if (first == null) first = piece
                separated += piece
            }
            paragraph.children.clear()
            children.fastForEach { child ->
                val length = child.textLength()
                val style = child.richSpanStyle
                if (style is LineBlockSpanStyle && child.isLineBlock) {
                    if (pieces == 0 && startLength > 0) edits += SeparatorEdit(offset, -startLength)
                    add(lineBlockParagraph(style, child.text, paragraph.quote, listDepth = blockDepth), startLength = 0)
                    textRun = null
                } else if (length > 0) {
                    val run = textRun ?: run {
                        val new = if (isParagraphUsed) RichParagraph(paragraphStyle = paragraph.paragraphStyle) else paragraph
                        add(new, startLength = if (isParagraphUsed) 0 else startLength)
                        isParagraphUsed = true
                        new
                    }
                    textRun = run
                    run.children += child
                    child.paragraph = run
                    child.updateChildrenParagraph(run)
                }
                offset += length
            }
            // A block without text has no run to stay on.
            if (!isParagraphUsed && first != null) first.unknownBlock = paragraph.unknownBlock
        }
        // The separator behind the paragraph.
        offset++
    }
    clear()
    addAll(separated)
    return edits
}

private fun List<RichParagraph>.needsSeparation(index: Int): Boolean {
    val paragraph = this[index]
    if (index > 0 && paragraph.isFromLineBreak && this[index - 1].isLineBlock) return true
    if (!paragraph.isLineBlock) return false
    val isPlain = paragraph.children.size == 1 &&
        paragraph.type is DefaultParagraph &&
        paragraph.headingStyle == HeadingStyle.Normal &&
        paragraph.paragraphStyle == RichParagraph.DefaultParagraphStyle &&
        !paragraph.isFromLineBreak
    return !isPlain
}

/**
 * These paragraphs with each line block on its own line. While a word is composed beside a block it is in the paragraph
 * of the block, where a saved document would lose it.
 */
internal fun List<RichParagraph>.withSeparatedLineBlocks(): List<RichParagraph> {
    fun RichParagraph.hasTextBesideBlock() = isLineBlock && children.fastAny { !it.isLineBlock && !it.isEmpty() }
    if (!fastAny { it.hasTextBesideBlock() }) return this
    return mapTo(mutableListOf()) { if (it.hasTextBesideBlock()) it.copy() else it }.also { it.separateLineBlocks() }
}

/** Takes the dividers and embedded blocks out, for an editor with one paragraph, which has no line for them. */
internal fun List<RichParagraph>.removeLineBlocks() {
    fastForEach { paragraph -> paragraph.children.removeAll { it.isLineBlock } }
}

/** Where a selection is after [separateLineBlocks] made [edits]. */
internal fun TextRange.movedBy(edits: List<SeparatorEdit>): TextRange {
    // Text behind a marker that goes away moves up to where the marker began.
    fun moved(offset: Int) = offset + edits.sumOf { if (it.offset < offset || (it.length < 0 && it.offset == offset)) it.length else 0 }
    return TextRange(moved(start), moved(end))
}
