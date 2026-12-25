@file:OptIn(com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi::class)

package com.mohamedrejeb.richeditor.json.internal

import com.mohamedrejeb.richeditor.document.RichTextBlock
import com.mohamedrejeb.richeditor.document.RichTextBlockType
import com.mohamedrejeb.richeditor.document.RichTextSpanMark

/**
 * The blocks as they are written, with the lines of a code block joined into one block. The type and the
 * version stay those of 1.x, because 1.3 and later already split the text of a code block into its lines.
 */
internal fun List<RichTextBlock>.joinCodeLines(shift: (RichTextSpanMark, Int) -> RichTextSpanMark): List<RichTextBlock> {
    val result = mutableListOf<RichTextBlock>()
    var start = 0
    while (start < size) {
        val first = this[start]
        val type = first.type as? RichTextBlockType.CodeBlock
        var end = start + 1
        // A line that differs in more than its text and marks is written on its own, and belongs to the block above.
        while (type != null && end < size && this[end].copy(text = "", spans = emptyList()) == first.copy(text = "", spans = emptyList(), type = type.copy(isBlockStart = false))) end++
        val lines = subList(start, end)
        var offset = 0
        result += if (lines.size == 1) first else first.copy(
            text = lines.joinToString("\n") { it.text },
            spans = lines.flatMap { line ->
                val lineStart = offset
                offset += line.text.length + 1
                line.spans.map { shift(it, lineStart) }
            },
        )
        start = end
    }
    return result
}

/** The lines of a block that [joinCodeLines] wrote. A mark over several lines becomes one in each. */
internal fun RichTextBlock.splitCodeLines(
    withRange: (RichTextSpanMark, IntRange) -> RichTextSpanMark,
): List<RichTextBlock> {
    val type = type as? RichTextBlockType.CodeBlock ?: return listOf(this)
    var offset = 0
    return text.split('\n').mapIndexed { index, line ->
        val start = offset
        val end = start + line.length
        offset = end + 1
        copy(
            text = line,
            type = if (index == 0) type else type.copy(isBlockStart = false),
            spans = spans.mapNotNull { mark ->
                val first = maxOf(mark.range.first, start)
                val last = minOf(mark.range.last, end - 1)
                if (first > last) null else withRange(mark, first - start..last - start)
            },
        )
    }
}
