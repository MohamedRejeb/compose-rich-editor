package com.mohamedrejeb.richeditor.parser.markdown

import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextBlock
import com.mohamedrejeb.richeditor.document.RichTextBlockType
import com.mohamedrejeb.richeditor.document.RichTextDocument
import com.mohamedrejeb.richeditor.document.RichTextQuote
import com.mohamedrejeb.richeditor.model.RichTextState
import kotlin.test.assertEquals

/** Such as `>>|n1:text*`: the quotes and the items around the block, the item itself, and its formatted text. */
@OptIn(ExperimentalRichTextApi::class)
private fun RichTextBlock.shape(): String = buildString {
    quote?.let {
        append(">".repeat(it.depth))
        if (it.isQuoteStart) append('!')
        if (it.alert != null) append(it.alert)
    }
    append("|".repeat(listDepth))
    when (val type = type) {
        is RichTextBlockType.ListItem -> append(if (type.ordered) "n" else "u").append(type.indent).append(type.checked ?: "").append(':')
        is RichTextBlockType.CodeBlock -> append("code(").append(type.language).append(type.isBlockStart).append(')')
        is RichTextBlockType.Divider -> append("---")
        is RichTextBlockType.Math -> append("math(").append(type.latex).append(')')
        is RichTextBlockType.Table -> append("table").append((type.table.rows.flatten() + type.table.header).map { it.text })
        else -> append("#".repeat(headingLevel))
    }
    append(text.ifBlank { "_" })
    if (spans.isNotEmpty()) append('*')
}

/** Loads every document of [length] of [kinds] that [accepts], saves it as Markdown and loads that. */
@OptIn(ExperimentalRichTextApi::class)
internal fun checkMixes(
    kinds: List<RichTextBlock>,
    length: Int,
    accepts: (List<RichTextBlock>) -> Boolean = { true },
    isKept: (RichTextBlock) -> Boolean = { true },
) {
    fun shape(blocks: List<RichTextBlock>) = blocks
        .mapIndexed { index, block ->
            // The start of a quote only says something below another quote of its kind.
            val quote = block.quote ?: return@mapIndexed block
            val above = blocks.subList(0, index).takeLastWhile { it.quote != null }.mapNotNull { it.quote }
            val sibling = above.lastOrNull { it.depth <= quote.depth }
            val canGoOn = above.isNotEmpty() && above.last().depth >= quote.depth && (sibling?.depth != quote.depth || sibling.alert == quote.alert)
            block.copy(quote = RichTextQuote(quote.depth, quote.alert, quote.isQuoteStart && canGoOn))
        }
        .filter(isKept)
        .joinToString(" ") { it.shape() }
    val failures = mutableListOf<String>()
    var count = 1
    repeat(length) { count *= kinds.size }
    for (number in 0 until count) {
        var rest = number
        val blocks = List(length) { kinds[rest % kinds.size].also { rest /= kinds.size } }
        val state = RichTextState().setRichTextDocument(RichTextDocument(blocks))
        val loaded = state.toRichTextDocument().blocks
        if (!accepts(loaded)) continue
        val markdown = state.toMarkdown()
        // The text has the numbers of the items.
        fun RichTextState.words() = annotatedString.text.split(' ').filter { it.isNotEmpty() }
        val back = RichTextState().setMarkdown(markdown)
        val before = "${shape(loaded)} ${state.words()}"
        val after = "${shape(back.toRichTextDocument().blocks)} ${back.words()}"
        if (before != after) failures += "$markdown\n$before\n$after"
    }
    assertEquals("", failures.sortedBy { it.length }.take(8).joinToString("\n\n", prefix = if (failures.isEmpty()) "" else "${failures.size} of $count\n"))
}
