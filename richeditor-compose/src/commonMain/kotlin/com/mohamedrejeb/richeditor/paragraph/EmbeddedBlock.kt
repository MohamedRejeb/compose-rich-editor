package com.mohamedrejeb.richeditor.paragraph

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.util.fastAny
import androidx.compose.ui.util.fastForEach
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextBlock
import com.mohamedrejeb.richeditor.document.RichTextBlockType
import com.mohamedrejeb.richeditor.document.RichTextDocument
import com.mohamedrejeb.richeditor.document.RichTextDocumentDecoder
import com.mohamedrejeb.richeditor.document.RichTextDocumentEncoder
import com.mohamedrejeb.richeditor.document.RichTextQuote
import com.mohamedrejeb.richeditor.document.RichTextSpanMark
import com.mohamedrejeb.richeditor.document.withStart
import com.mohamedrejeb.richeditor.model.EmbeddedBlocks
import com.mohamedrejeb.richeditor.model.HeadingStyle
import com.mohamedrejeb.richeditor.model.RichSpan
import com.mohamedrejeb.richeditor.model.RichSpanStyle
import com.mohamedrejeb.richeditor.model.RichTextConfig
import com.mohamedrejeb.richeditor.model.history.CommitTrigger
import com.mohamedrejeb.richeditor.paragraph.type.CodeBlock
import com.mohamedrejeb.richeditor.paragraph.type.DefaultParagraph
import com.mohamedrejeb.richeditor.ui.languageKey

/** The one character of an embedded block in the text. */
internal const val EmbeddedBlockText = "\uFFFC"

/** The style of a text that is alone on its line and is edited as one unit: a divider or an embedded block. */
@OptIn(ExperimentalRichTextApi::class)
internal interface LineBlockSpanStyle : RichSpanStyle

/**
 * A block that an editor shows as a composable. Its paragraph has one character, and the content is here: [blocks] is
 * what it is in a document, without the quote and the list item it is in. Code is one block for each line.
 */
@OptIn(ExperimentalRichTextApi::class)
internal class EmbeddedBlockSpanStyle(
    val blocks: List<RichTextBlock>,
    /** Stays the same when the content changes, so its composable keeps its state. Copies of the block share it. */
    val key: Any = Any(),
) : LineBlockSpanStyle {

    override fun getSpanStyle(config: RichTextConfig): SpanStyle = SpanStyle(color = Color.Transparent)

    override val acceptsNewTextAtEdges: Boolean = false

    override val isAtomic: Boolean = true

    override fun equals(other: Any?): Boolean =
        this === other || (other is EmbeddedBlockSpanStyle && key === other.key && blocks == other.blocks)

    override fun hashCode(): Int = blocks.hashCode()
}

/** The embedded block that this paragraph is, or null. */
@OptIn(ExperimentalRichTextApi::class)
internal val RichParagraph.embeddedBlock: EmbeddedBlockSpanStyle?
    get() {
        children.fastForEach { span ->
            if (span.text.isNotEmpty()) (span.richSpanStyle as? EmbeddedBlockSpanStyle)?.let { return it }
        }
        return null
    }

@OptIn(ExperimentalRichTextApi::class)
internal fun lineBlockParagraph(
    style: LineBlockSpanStyle,
    text: String,
    quote: RichTextQuote? = null,
    listDepth: Int = 0,
): RichParagraph {
    val paragraph = RichParagraph(quote = quote, listDepth = listDepth)
    paragraph.children += RichSpan(paragraph = paragraph, text = text, richSpanStyle = style)
    return paragraph
}

/** What [paragraph], which holds this block, is in a document. */
@OptIn(ExperimentalRichTextApi::class)
internal fun EmbeddedBlockSpanStyle.blocksIn(paragraph: RichParagraph): List<RichTextBlock> =
    blocks.mapIndexed { index, block ->
        block.copy(
            quote = if (index == 0) paragraph.quote else paragraph.quote?.withStart(false),
            listDepth = paragraph.listDepth,
        )
    }

/** [oldLength] characters at [start] became [newLength] characters. */
internal class BlockEdit(val start: Int, val oldLength: Int, val newLength: Int)

/** Where a selection is after [edits], which are in the order of the text and have offsets in the text before them. */
internal fun TextRange.movedByBlocks(edits: List<BlockEdit>): TextRange {
    fun moved(offset: Int): Int {
        var delta = 0
        edits.fastForEach { edit ->
            if (offset <= edit.start) return offset + delta
            if (offset < edit.start + edit.oldLength) return edit.start + delta + edit.newLength
            delta += edit.newLength - edit.oldLength
        }
        return offset + delta
    }
    return TextRange(moved(start), moved(end))
}

/**
 * Turns the blocks of the kinds in [kinds] into one paragraph with one character each, and the other embedded blocks
 * back into the paragraphs that show them as text.
 */
@OptIn(ExperimentalRichTextApi::class)
internal fun MutableList<RichParagraph>.updateEmbeddedBlocks(kinds: EmbeddedBlocks): List<BlockEdit> {
    if (kinds == EmbeddedBlocks.None && !fastAny { it.embeddedBlock != null }) return emptyList()
    val languages = kinds.codeLanguages.mapTo(mutableSetOf()) { languageKey(it) }
    val groups = if (fastAny { it.type is CodeBlock }) codeBlockGroups().associateBy { it.first } else emptyMap()

    val result = mutableListOf<RichParagraph>()
    val edits = mutableListOf<BlockEdit>()
    var offset = 0
    var index = 0
    while (index < size) {
        val paragraph = this[index]
        val group = groups[index] ?: index..index
        val embedded = paragraph.embeddedBlock
        val changed = when {
            embedded != null -> if (embedded.blocks.isKindOf(kinds, languages)) null else paragraph.shownAsText(embedded)
            else -> readBlock(group, kinds, languages)?.let { blocks ->
                val embed = lineBlockParagraph(
                    EmbeddedBlockSpanStyle(blocks), EmbeddedBlockText, paragraph.quote, paragraph.listDepth,
                )
                embed.unknownBlock = paragraph.unknownBlock
                listOf(embed)
            }
        }
        val old = subList(index, group.last + 1)
        val length = old.textLength()
        if (changed != null) edits += BlockEdit(offset, length, changed.textLength())
        result += changed ?: old
        offset += length + 1
        index = group.last + 1
    }
    if (edits.isNotEmpty()) {
        clear()
        addAll(result)
    }
    return edits
}

/** These paragraphs as an editor without embedded blocks has them. */
@OptIn(ExperimentalRichTextApi::class)
internal fun List<RichParagraph>.withoutEmbeddedBlocks(): List<RichParagraph> =
    if (!fastAny { it.embeddedBlock != null }) this
    else flatMap { paragraph -> paragraph.embeddedBlock?.let { paragraph.shownAsText(it) } ?: listOf(paragraph) }

/** Where [selection] is in the text of [withoutEmbeddedBlocks]. */
@OptIn(ExperimentalRichTextApi::class)
internal fun List<RichParagraph>.selectionWithoutEmbeddedBlocks(selection: TextRange): TextRange {
    var offset = 0
    val edits = mutableListOf<BlockEdit>()
    fastForEach { paragraph ->
        val length = listOf(paragraph).textLength()
        paragraph.embeddedBlock?.let { edits += BlockEdit(offset, length, paragraph.shownAsText(it).textLength()) }
        offset += length + 1
    }
    return selection.movedByBlocks(edits)
}

@OptIn(ExperimentalRichTextApi::class)
private fun RichParagraph.shownAsText(embedded: EmbeddedBlockSpanStyle): List<RichParagraph> =
    RichTextDocumentDecoder.decode(RichTextDocument(embedded.blocksIn(this)))
        .also { it.firstOrNull()?.unknownBlock = unknownBlock }

/** With the line breaks between them. */
private fun List<RichParagraph>.textLength(): Int =
    sumOf { it.type.startRichSpan.text.length + it.plainText().length } + size - 1

@OptIn(ExperimentalRichTextApi::class)
private fun List<RichTextBlock>.isKindOf(kinds: EmbeddedBlocks, languages: Set<String>): Boolean =
    when (val type = first().type) {
        is RichTextBlockType.Table -> kinds.tables
        is RichTextBlockType.Math -> kinds.math
        is RichTextBlockType.CodeBlock -> type.language?.let(::languageKey) in languages
        else -> kinds.images
    }


/** The content of the paragraphs in [group] when they are one block of a kind in [kinds], else null. */
@OptIn(ExperimentalRichTextApi::class)
private fun List<RichParagraph>.readBlock(group: IntRange, kinds: EmbeddedBlocks, languages: Set<String>): List<RichTextBlock>? {
    val first = this[group.first]
    val type = first.type
    val blocks = when {
        type is CodeBlock && type.source != null -> {
            if (!listOf(type.source.block).isKindOf(kinds, languages)) return null
            // Its lines can have been edited to more than the block, which stay text.
            readSource(group, type.source).takeIf { it.size == 1 && it.isKindOf(kinds, languages) } ?: return null
        }
        type is CodeBlock -> {
            if (type.language?.let(::languageKey).let { it == null || it !in languages }) return null
            RichTextDocumentEncoder.encode(slice(group), keepUnknownBlocks = false).blocks
                .mapIndexed { index, block ->
                    block.copy(type = RichTextBlockType.CodeBlock(type.language, isBlockStart = index == 0))
                }
        }
        kinds.images -> listOf(first.imageOnly() ?: return null)
        else -> return null
    }
    return blocks.map { it.copy(quote = null, listDepth = 0) }
}

/** The block of the image that is all of this paragraph, or null. */
@OptIn(ExperimentalRichTextApi::class)
private fun RichParagraph.imageOnly(): RichTextBlock? {
    if (type !is DefaultParagraph || headingStyle != HeadingStyle.Normal) return null
    var images = 0
    fun hasOnlyImages(span: RichSpan): Boolean {
        if (span.text.isNotEmpty()) {
            if ((span.richSpanStyle as? RichSpanStyle.Image)?.model !is String) return false
            images++
        }
        return span.children.all(::hasOnlyImages)
    }
    if (!children.all(::hasOnlyImages) || images != 1) return null
    return RichTextDocumentEncoder.encode(listOf(this), keepUnknownBlocks = false).blocks.single()
        .takeIf { block -> block.spans.all { it is RichTextSpanMark.Image || it is RichTextSpanMark.Link } }
        ?.copy(isLineBreak = false)
}

/** [code] as the blocks of a document, one for each line. */
@OptIn(ExperimentalRichTextApi::class)
internal fun codeBlocksOf(code: String, language: String?): List<RichTextBlock> =
    code.lines().mapIndexed { index, line ->
        RichTextBlock(text = line, type = RichTextBlockType.CodeBlock(language, isBlockStart = index == 0))
    }

/** This paragraph with [style] as the embedded block that it is. */
@OptIn(ExperimentalRichTextApi::class)
internal fun RichParagraph.withEmbeddedBlock(style: EmbeddedBlockSpanStyle): RichParagraph =
    lineBlockParagraph(style, EmbeddedBlockText, quote, listDepth).also { it.unknownBlock = unknownBlock }

private const val CellSeparator = '\u001F'

/** The text a user can type in [this], with a character between cells that nobody types. */
@OptIn(ExperimentalRichTextApi::class)
private fun List<RichTextBlock>.typedText(): String = joinToString("\n") { block ->
    when (val type = block.type) {
        is RichTextBlockType.Table -> (listOf(type.table.header) + type.table.rows)
            .joinToString("\n") { row -> row.joinToString("") { it.text + CellSeparator } }
        is RichTextBlockType.Math -> type.latex
        else -> block.text
    }
}

/** What the user did to a block that was [old]: typed or deleted in one place, or anything else, such as a vote or a new row. */
@OptIn(ExperimentalRichTextApi::class)
internal fun changeOfBlocks(old: List<RichTextBlock>, new: List<RichTextBlock>): CommitTrigger {
    val before = old.typedText()
    val after = new.typedText()
    val start = before.commonPrefixWith(after).length
    val sameEnd = before.commonSuffixWith(after).length.coerceAtMost(minOf(before.length, after.length) - start)
    val removed = before.substring(start, before.length - sameEnd)
    val added = after.substring(start, after.length - sameEnd)
    if ((removed + added).any { it == '\n' || it == CellSeparator }) return CommitTrigger.Structural
    // Far from the offsets in the text, which typing in the text goes on from.
    val caret = Int.MIN_VALUE / 2 + start + added.length
    return when {
        removed.isEmpty() && added.isNotEmpty() -> CommitTrigger.Typing(added, caret)
        added.isEmpty() && removed.isNotEmpty() -> CommitTrigger.Delete(caret)
        else -> CommitTrigger.Structural
    }
}
