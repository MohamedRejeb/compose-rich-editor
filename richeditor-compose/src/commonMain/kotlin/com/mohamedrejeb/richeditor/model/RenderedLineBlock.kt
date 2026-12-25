package com.mohamedrejeb.richeditor.model

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.util.fastForEach
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.paragraph.EmbeddedBlockSpanStyle
import com.mohamedrejeb.richeditor.paragraph.LineBlockSpanStyle
import com.mohamedrejeb.richeditor.paragraph.RichParagraph
import com.mohamedrejeb.richeditor.paragraph.type.ConfigurableListLevel
import com.mohamedrejeb.richeditor.paragraph.type.TaskBoxLength

/**
 * Which block of the text a composable stands for. It stays the same while the text around it and the content of the
 * block change. [nth] tells copies of a block, and dividers, from each other.
 */
internal data class LineBlockId(val key: Any, val nth: Int)

/** A divider or an embedded block, or the checkbox of a task, as located in the text. */
@OptIn(ExperimentalRichTextApi::class)
internal data class RenderedLineBlock(val id: LineBlockId, val content: Content, val range: TextRange) {
    sealed interface Content {
        data class Line(val style: LineBlockSpanStyle) : Content

        data class TaskBox(val isChecked: Boolean) : Content
    }

    val isEmbedded: Boolean get() = content is Content.Line && content.style is EmbeddedBlockSpanStyle

    val isTaskBox: Boolean get() = content is Content.TaskBox
}

/** What composables can be drawn over in [paragraphs], in the order of the text. */
@OptIn(ExperimentalRichTextApi::class)
internal fun renderLineBlocks(paragraphs: List<RichParagraph>): List<RenderedLineBlock> {
    val blocks = mutableListOf<RenderedLineBlock>()
    val counts = mutableMapOf<Any, Int>()
    fun idOf(key: Any): LineBlockId {
        val nth = counts[key] ?: 0
        counts[key] = nth + 1
        return LineBlockId(key, nth)
    }
    paragraphs.fastForEach { paragraph ->
        val checked = (paragraph.type as? ConfigurableListLevel)?.checked
        if (checked != null) {
            val end = paragraph.type.startRichSpan.textRange.max
            blocks += RenderedLineBlock(
                id = idOf(RenderedLineBlock.Content.TaskBox::class),
                content = RenderedLineBlock.Content.TaskBox(checked),
                range = TextRange(end - TaskBoxLength, end),
            )
        }
        val span = paragraph.lineBlockSpan ?: return@fastForEach
        val style = span.richSpanStyle as LineBlockSpanStyle
        blocks += RenderedLineBlock(
            id = idOf(style.idKey),
            content = RenderedLineBlock.Content.Line(style),
            range = span.textRange,
        )
    }
    return blocks
}

/** The index of the paragraph that is the line block [id], or -1. */
@OptIn(ExperimentalRichTextApi::class)
internal fun List<RichParagraph>.indexOfLineBlock(id: LineBlockId): Int {
    var nth = 0
    return indexOfFirst { paragraph ->
        val style = paragraph.lineBlockSpan?.richSpanStyle as? LineBlockSpanStyle
        style != null && style.idKey == id.key && nth++ == id.nth
    }
}

@OptIn(ExperimentalRichTextApi::class)
private val RichParagraph.lineBlockSpan: RichSpan?
    get() {
        children.fastForEach { if (it.richSpanStyle is LineBlockSpanStyle && it.text.isNotEmpty()) return it }
        return null
    }

private val LineBlockSpanStyle.idKey: Any get() = if (this is EmbeddedBlockSpanStyle) key else this
