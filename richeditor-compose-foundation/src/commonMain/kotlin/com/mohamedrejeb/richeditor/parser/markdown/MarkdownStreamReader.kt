package com.mohamedrejeb.richeditor.parser.markdown

import androidx.compose.runtime.Immutable
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextBlock
import com.mohamedrejeb.richeditor.document.RichTextBlockType
import com.mohamedrejeb.richeditor.document.RichTextDocument
import com.mohamedrejeb.richeditor.model.RichSpanStyleRegistry

/**
 * What a text that is still being written shows.
 *
 * @property isLastBlockOpen the last block is code or a formula, and its end is still to come.
 */
@OptIn(ExperimentalRichTextApi::class)
@Immutable
internal class MarkdownStreamContent(
    val document: RichTextDocument,
    val isLastBlockOpen: Boolean = false,
)

/**
 * Reads a Markdown text that grows at its end, and gives the same document as [MarkdownDocumentReader].
 *
 * Text that cannot change any more is read once. What is behind it, usually the last block, is read again each time.
 * Only a link by reference changes later, when its address arrives, and then the part with the link is read again.
 *
 * It is not safe for calls at the same time.
 */
@OptIn(ExperimentalRichTextApi::class)
internal class MarkdownStreamReader {

    /** A part of the text that ends where a new block starts at the left edge, below an empty line. */
    private class Part(
        val source: String,
        val indentation: ListIndentation,
        val addresses: Map<String, String>,
        var blocks: List<RichTextBlock>,
        var lookups: Set<String>,
        var addressLength: Int,
    )

    /** One reading of the end of the text. */
    private class Reading(
        val document: MarkdownDocument,
        val formulas: MarkdownFormulas,
        val indentations: List<ListIndentation?>,
        val addresses: Map<String, String>,
        val blocks: List<RichTextBlock>,
        val references: MarkdownReferences,
        val nodes: List<NodeStart>,
        val addressLength: Int,
    )

    /** How much was read before a node at the top of the tree. */
    private class NodeStart(val blockCount: Int, val lookupCount: Int, val lengthLeft: Int)

    private var markdown = ""

    // The parts that are done, and what they add up to.
    private val parts = mutableListOf<Part>()
    private val doneBlocks = mutableListOf<RichTextBlock>()
    private val doneAddresses = mutableMapOf<String, String>()
    private val partsByLookup = mutableMapOf<String, MutableList<Part>>()
    private var doneAddressLength = 0
    private var isLinkLimitExceeded = false
    private var doneLength = 0
    private var doneIndentation = ListIndentation.Start

    // The addresses that stand behind the parts. The parts were read with them.
    private var lastAddresses = emptyMap<String, String>()

    // How many places in the rest look like the end of a part and are none.
    private var checkedStarts = 0

    /**
     * Reads [markdown], which can be any text, but is fast when it starts with the text of the call before.
     *
     * @param isFinished no more text comes. Otherwise formatting without its end is closed, and what is only the start of
     * something else, such as the address of a link, is left out.
     */
    fun read(markdown: String, isFinished: Boolean): MarkdownStreamContent {
        if (!markdown.startsWith(this.markdown)) reset()
        this.markdown = markdown

        var rest = rest()
        // Only the first list of a text shows how it is indented, and that can be far below the first indented line. The
        // completed text is not asked, because it can have a list that the text does not have.
        if (doneIndentation.isAssumed && isListIndentationWrong(MarkdownFormulas.takeOut(rest).first)) {
            reset()
            rest = rest()
        }

        var reading: Reading? = null
        val starts = rest.countBlockStarts()
        if (starts > checkedStarts) {
            reading = read(rest, doneIndentation)
            updateLinks(reading.addresses)
            if (endPart(reading, rest)) {
                rest = rest()
                reading = null
            }
            checkedStarts = rest.countBlockStarts()
        }

        val completed = if (isFinished) CompletedMarkdown(rest) else completeMarkdown(rest)
        if (reading == null || completed.text != rest) reading = read(completed.text, doneIndentation)
        updateLinks(reading.addresses)

        // An address at the end counts for the parts too, which were read again after the rest.
        if (doneAddressLength + reading.addressLength > MarkdownReferences.MinBudget) isLinkLimitExceeded = true
        if (isFinished && isLinkLimitExceeded) {
            // Which links are over the limit depends on the length of the whole text.
            return MarkdownStreamContent(MarkdownDocumentReader.read(markdown.withoutByteOrderMark()))
        }

        val blocks = ArrayList<RichTextBlock>(doneBlocks.size + reading.blocks.size + 1)
        blocks += doneBlocks
        blocks += reading.blocks
        if (blocks.isEmpty()) blocks += RichTextBlock()
        val last = blocks.last().type
        return MarkdownStreamContent(
            document = RichTextDocument(blocks),
            isLastBlockOpen = completed.isBlockOpen && reading.blocks.isNotEmpty() &&
                (last is RichTextBlockType.CodeBlock || last is RichTextBlockType.Math),
        )
    }

    private fun reset() {
        parts.clear()
        doneBlocks.clear()
        doneAddresses.clear()
        partsByLookup.clear()
        doneAddressLength = 0
        isLinkLimitExceeded = false
        doneLength = 0
        doneIndentation = ListIndentation.Start
        lastAddresses = emptyMap()
        checkedStarts = 0
    }

    private fun rest(): String {
        val rest = markdown.substring(doneLength)
        return (if (doneLength == 0) rest.withoutByteOrderMark() else rest).replace("\r\n", "\n")
    }

    /** How many lines a part could end in front of. This is a quick look, before all of the text is read. */
    private fun String.countBlockStarts(): Int {
        var count = 0
        var hasTextAbove = false
        var isBelowEmptyLine = false
        var start = 0
        while (start < length) {
            val lineEnd = indexOf('\n', start)
            val end = if (lineEnd < 0) length else lineEnd
            val isEmpty = (start until end).all { this[it].isWhitespace() }
            if (hasTextAbove && isBelowEmptyLine && !isEmpty && !this[start].isWhitespace() && (lineEnd >= 0 || isDecidedAt(start))) count++
            if (!isEmpty) hasTextAbove = true
            isBelowEmptyLine = isEmpty
            start = end + 1
        }
        return count
    }

    /** Whether the line that starts at [start] begins a block of its own below an empty line, whatever is added to its end. */
    private fun String.isDecidedAt(start: Int): Boolean = getOrNull(start)?.isLetter() == true

    private fun read(text: String, indentation: ListIndentation): Reading {
        val (textWithoutFormulas, formulas) = MarkdownFormulas.takeOut(text)
        val indentations = mutableListOf<ListIndentation?>()
        val document = parseLenientMarkdown(textWithoutFormulas, indentation) { indentations += it }
        val addresses = MarkdownReferences.read(document, formulas, around = null).addresses
        // The first of two addresses with the same name counts.
        val references = references(if (addresses.isEmpty()) doneAddresses else addresses + doneAddresses)
        val blocks = MarkdownBlocks(MarkdownReaderOptions.Document)
        val lengthBefore = references.lengthLeft
        val nodes = readInto(blocks, document, formulas, references)
        val addressLength = lengthBefore - references.lengthLeft
        return Reading(document, formulas, indentations, addresses, blocks.toBlocks(), references, nodes, addressLength)
    }

    private fun references(addresses: Map<String, String>, usedLength: Int = doneAddressLength): MarkdownReferences =
        MarkdownReferences.forStream(addresses, length = (MarkdownReferences.MinBudget - usedLength).coerceAtLeast(0))

    private fun readInto(
        blocks: MarkdownBlocks,
        document: MarkdownDocument,
        formulas: MarkdownFormulas,
        references: MarkdownReferences,
    ): List<NodeStart> {
        val reader = MarkdownBlockReader(
            document = document,
            blocks = blocks,
            options = MarkdownReaderOptions.Document,
            formulas = formulas,
            registry = RichSpanStyleRegistry(),
            htmlDepth = 0,
            references = references,
        )
        val context = BlockContext()
        val nodes = document.tree.children.map { node ->
            val start = NodeStart(blocks.size, references.lookedUp.size, references.lengthLeft)
            reader.read(listOf(node), context)
            start
        }
        if (references.isLimitExceeded) isLinkLimitExceeded = true
        return nodes
    }

    /** Ends a part in front of the last block in [reading] that allows it. Returns whether there is one. */
    private fun endPart(reading: Reading, rest: String): Boolean {
        val text = reading.document.text
        val nodes = reading.document.tree.children
        var line = text.count { it == '\n' }
        val lastLine = line
        var offset = text.length
        for (index in nodes.indices.reversed()) {
            val start = nodes[index].startOffset
            while (offset > start) if (text[--offset] == '\n') line--
            if (start == 0 || (line == lastLine && !text.isDecidedAt(start)) || text[start - 1] != '\n' || text.getOrNull(start)?.isWhitespace() != false) continue
            val lineAbove = text.lastIndexOf('\n', start - 2) + 1
            if (start - 1 > lineAbove && !text.substring(lineAbove, start - 1).isBlank()) continue
            val indentation = reading.indentations[line] ?: continue
            val nodeStart = reading.nodes[index]
            val above = reading.blocks.getOrNull(nodeStart.blockCount - 1)
            // What starts with `<` or `[` can still turn out to be no block at all, and an empty quote is none.
            val hasBlock = text[start] !in "<[" && nodeStart.blockCount < (reading.nodes.getOrNull(index + 1)?.blockCount ?: reading.blocks.size)
            val below = if (hasBlock) reading.blocks[nodeStart.blockCount] else null
            if (!canEndPart(above, below)) continue
            // Nothing is won by a part without text.
            if (text.substring(0, start).isBlank()) return false
            endPart(reading, rest, nodeStart, indentation, sourceLine = reading.formulas.sourceLine(line), textLength = start)
            return true
        }
        return false
    }

    /** Whether [below] and the blocks behind it are read the same way without [above]. It is null when it is not certain yet. */
    private fun canEndPart(above: RichTextBlock?, below: RichTextBlock?): Boolean = when {
        above == null -> true
        // One block without a list or a quote ends the ones above it, and the numbers of their items. Two code blocks in a
        // row are told apart by a mark on the second one, and a list or a quote can still turn out to start with code.
        below?.isOutsideOfLists() == true -> above.type !is RichTextBlockType.CodeBlock || below.type !is RichTextBlockType.CodeBlock
        else -> above.isOutsideOfLists() && above.type !is RichTextBlockType.CodeBlock
    }

    private fun RichTextBlock.isOutsideOfLists(): Boolean =
        quote == null && listDepth == 0 && type !is RichTextBlockType.ListItem

    private fun endPart(
        reading: Reading,
        rest: String,
        end: NodeStart,
        indentation: ListIndentation,
        sourceLine: Int,
        textLength: Int,
    ) {
        val lookups = reading.references.lookedUp.subList(0, end.lookupCount).toSet()
        val part = Part(
            source = rest.substring(0, rest.lineStart(sourceLine)),
            indentation = doneIndentation,
            addresses = reading.document.addressesBefore(textLength, reading.formulas),
            blocks = reading.blocks.subList(0, end.blockCount).toList(),
            lookups = lookups,
            addressLength = MarkdownReferences.MinBudget - doneAddressLength - end.lengthLeft,
        )
        parts += part
        lookups.forEach { partsByLookup.getOrPut(it) { mutableListOf() } += part }
        doneBlocks += part.blocks
        part.addresses.forEach { (key, url) -> if (key !in doneAddresses) doneAddresses[key] = url }
        doneAddressLength += part.addressLength
        // The line ends of the whole text can be longer than those in the rest.
        doneLength = markdown.lineStart(sourceLine, from = doneLength)
        doneIndentation = indentation
        lastAddresses = lastAddresses - part.addresses.keys
    }

    private fun MarkdownDocument.addressesBefore(offset: Int, formulas: MarkdownFormulas): Map<String, String> =
        MarkdownReferences.read(this, formulas, around = null, end = offset).addresses

    /** Reads the parts again that have a link whose address in [addresses], which stand behind the parts, is another one now. */
    private fun updateLinks(addresses: Map<String, String>) {
        if (addresses.isEmpty() && lastAddresses.isEmpty()) return
        val changed = (addresses.keys + lastAddresses.keys).filter { it !in doneAddresses && addresses[it] != lastAddresses[it] }
        lastAddresses = addresses
        val changedParts = changed.flatMapTo(mutableSetOf()) { partsByLookup[it].orEmpty() }
        if (changedParts.isEmpty()) return

        val all = addresses + doneAddresses
        changedParts.forEach { part ->
            doneAddressLength -= part.addressLength
            val (text, formulas) = MarkdownFormulas.takeOut(part.source)
            val references = references(all)
            val before = references.lengthLeft
            val blocks = MarkdownBlocks(MarkdownReaderOptions.Document)
            readInto(blocks, parseLenientMarkdown(text, part.indentation), formulas, references)
            part.blocks = blocks.toBlocks()
            part.addressLength = before - references.lengthLeft
            doneAddressLength += part.addressLength
            // A link that is one now can hide the brackets inside of it, and the other way round.
            (references.lookedUp.toSet() - part.lookups).forEach { partsByLookup.getOrPut(it) { mutableListOf() } += part }
            part.lookups = part.lookups + references.lookedUp
        }
        doneBlocks.clear()
        parts.forEach { doneBlocks += it.blocks }
    }
}

private fun String.withoutByteOrderMark(): String = removePrefix("\uFEFF")

/** Where the line [index] starts, counted from the one that starts at [from]. */
private fun String.lineStart(index: Int, from: Int = 0): Int {
    var start = from
    repeat(index) { start = indexOf('\n', start) + 1 }
    return start
}
