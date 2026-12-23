package com.mohamedrejeb.richeditor.paragraph

import androidx.compose.ui.util.fastForEachIndexed
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextBlock
import com.mohamedrejeb.richeditor.document.RichTextBlockType
import com.mohamedrejeb.richeditor.document.RichTextDocumentEncoder
import com.mohamedrejeb.richeditor.document.toTextBlocks
import com.mohamedrejeb.richeditor.document.withStart
import com.mohamedrejeb.richeditor.model.RichSpan

/**
 * A block of a type that this version does not know, which the editor shows as a paragraph with its text. The paragraph
 * is the [block] until its text or its formatting changes. One without text stays in front of what is typed on its line.
 */
@OptIn(ExperimentalRichTextApi::class)
internal class UnknownBlock(val block: RichTextBlock) {

    private val text: String = block.toTextBlocks().single().text

    /** Whether the block has no text to show, such as a video. */
    val isWithoutText: Boolean get() = text.isBlank()

    /** The paragraph that shows the block, as a block. */
    val shown: RichTextBlock = RichTextBlock(text = text, quote = block.quote, listDepth = block.listDepth)

    /**
     * What the paragraph is in a document when it is [paragraph] now.
     *
     * @param depthAbove how many list items a block above a list item on the same line is in.
     */
    fun read(paragraph: RichTextBlock, depthAbove: Int): List<RichTextBlock> {
        // The place is not a part of the block, so it can be moved into a quote or out of a list item.
        val listDepth = if (paragraph.type is RichTextBlockType.ListItem) depthAbove else paragraph.listDepth
        val placed = block.copy(quote = paragraph.quote, listDepth = listDepth)
        val shown = shown.copy(quote = paragraph.quote, listDepth = paragraph.listDepth, isLineBreak = paragraph.isLineBreak)
        return when {
            paragraph == shown -> listOf(placed)
            !isWithoutText -> listOf(paragraph)
            paragraph.type is RichTextBlockType.Paragraph && paragraph.text.isBlank() -> listOf(placed)
            else -> listOf(placed, paragraph.copy(quote = paragraph.quote?.withStart(false), isLineBreak = false))
        }
    }
}

/** Whether this paragraph has the text of the unknown block it was loaded as. */
internal val RichParagraph.isUneditedUnknownBlock: Boolean
    get() = unknownBlock?.let { it.shown.text == plainText() } == true

/** Moves the unknown block to [below], which was split off from this paragraph, when all of its text went there. */
internal fun RichParagraph.passUnknownBlockTo(below: RichParagraph) {
    val unknownBlock = unknownBlock?.takeUnless { it.isWithoutText } ?: return
    val text = unknownBlock.shown.text
    if (plainText() == text || !below.plainText().endsWith(text)) return
    below.unknownBlock = unknownBlock
    this.unknownBlock = null
}

/**
 * Makes this paragraph, whose line break to [below] is deleted, the unknown block that [below] is, when only that one has
 * text. Of two empty lines the lower one goes when it [keepsEmptyLine], and the upper one when more was deleted.
 */
internal fun RichParagraph.takeUnknownBlockOf(below: RichParagraph, keepsEmptyLine: Boolean) {
    if (!isEmpty()) return
    if (keepsEmptyLine && unknownBlock?.isWithoutText == true && below.isEmpty()) return
    unknownBlock = below.unknownBlock
}

/** The unknown blocks in these paragraphs as text, for what is saved as HTML, which has no form for them. */
@OptIn(ExperimentalRichTextApi::class)
internal fun List<RichParagraph>.saveUnknownBlocks(): List<String> {
    val saved = mutableListOf<String>()
    fastForEachIndexed { index, paragraph ->
        val unknownBlock = paragraph.unknownBlock ?: return@fastForEachIndexed
        val type = unknownBlock.block.type as? RichTextBlockType.Unknown ?: return@fastForEachIndexed
        val isEdited = RichTextDocumentEncoder.encode(listOf(paragraph)).blocks.singleOrNull()?.type != type
        saved += listOf(index.toString(), isEdited.toString(), type.type, type.rawJson, unknownBlock.block.text)
    }
    return if (saved.isEmpty()) saved else listOf(size.toString()) + saved
}

/** Puts back what [saveUnknownBlocks] returned, when these are still the same paragraphs. Returns whether it did. */
@OptIn(ExperimentalRichTextApi::class)
internal fun List<RichParagraph>.restoreUnknownBlocks(saved: List<String>): Boolean {
    if (saved.firstOrNull()?.toIntOrNull() != size) return false
    saved.drop(1).chunked(5).forEach { (index, isEdited, type, rawJson, text) ->
        val paragraph = this[index.toInt()]
        val unknownBlock = UnknownBlock(RichTextBlock(text = text, type = RichTextBlockType.Unknown(type, rawJson)))
        paragraph.unknownBlock = unknownBlock
        if (!isEdited.toBoolean()) {
            // HTML does not keep every character, such as a tab.
            paragraph.children.clear()
            paragraph.children += RichSpan(paragraph = paragraph, text = unknownBlock.shown.text)
        }
    }
    return true
}
