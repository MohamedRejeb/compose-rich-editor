package com.mohamedrejeb.richeditor.model

import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextBlockType
import com.mohamedrejeb.richeditor.paragraph.RichParagraph
import com.mohamedrejeb.richeditor.paragraph.codeBlockGroups
import com.mohamedrejeb.richeditor.paragraph.isDivider
import com.mohamedrejeb.richeditor.paragraph.type.CodeBlock
import com.mohamedrejeb.richeditor.paragraph.type.ConfigurableListLevel
import com.mohamedrejeb.richeditor.paragraph.type.DefaultParagraph
import com.mohamedrejeb.richeditor.paragraph.type.OrderedList
import com.mohamedrejeb.richeditor.paragraph.type.UnorderedList

/**
 * The place a suggested text goes to: the paragraph at [index] in [paragraphs], from which the replaced text is already
 * removed.
 */
internal class SuggestedEditTarget(
    private val paragraphs: List<RichParagraph>,
    private val index: Int,
    private val hasTextBefore: Boolean,
    private val hasTextBehind: Boolean,
    /** The character in front of the new text and the one behind it. */
    private val charBefore: Char?,
    private val charBehind: Char?,
    private val replacedText: String,
    /** How many list items the quote is in that the paragraph is in. */
    private val outerListDepth: Int,
    /** The list item that the new text begins at, also when its marker is replaced too and the target is no item any more. */
    private val item: ConfigurableListLevel?,
) {
    private val target = paragraphs[index]
    private val code = target.type as? CodeBlock

    val isCode: Boolean get() = code != null

    /** Whether the new text is a part of a row in the source of a table, which has to stay one line. */
    @OptIn(ExperimentalRichTextApi::class)
    private val isInRow = code?.source?.block?.type is RichTextBlockType.Table && (hasTextBefore || hasTextBehind)

    private val isWholeBlock = code != null && !hasTextBefore && !hasTextBehind &&
        paragraphs.codeBlockGroups().any { it.first == index && it.last == index }

    /**
     * Whether [parsed], the paragraphs of an answer, take the place of the whole code block, table or formula. An answer
     * without a fence is more code for a code block.
     */
    fun replacesBlock(markdown: String, parsed: List<RichParagraph>): Boolean =
        isWholeBlock && (code?.source != null || hasFence(markdown) && parsed.any { it.type is CodeBlock })

    /** Whether code in [markdown] is in a fence. A fence in a comment, and a `<pre>`, are a part of the code itself. */
    private fun hasFence(markdown: String): Boolean =
        markdown.lineSequence().any { line -> line.trimStart().let { it.startsWith("```") || it.startsWith("~~~") } }

    /**
     * The paragraphs to insert for an answer of a model. It often answers with less than it was asked about: the text of
     * a list item without its marker, or code without a fence.
     *
     * @param markdown the answer as it was received
     * @param parsed what it is as Markdown
     */
    fun paragraphsOf(markdown: String, parsed: List<RichParagraph>): List<RichParagraph> = when {
        replacesBlock(markdown, parsed) -> parsed
        code != null -> {
            val codeLines = if (!hasFence(markdown)) emptyList() else parsed.filter { it.type is CodeBlock && (it.type as CodeBlock).source == null }
            // Words around a fence are for the user of a chat and not for the code.
            if (codeLines.isNotEmpty() && !isInRow) codeLines
            else sourceLines(if (codeLines.isEmpty()) markdown else codeLines.joinToString("\n") { it.plainText }).map(::plainParagraph)
        }
        else -> parsed.also {
            keepOuterSpaces(markdown, parsed)
            keepListItem(parsed)
            keepParagraphFormat(parsed)
        }
    }

    /** Code is no Markdown: a `*` in it is a character. The source of a table is Markdown, but one line for each row. */
    private fun sourceLines(markdown: String): List<String> {
        val text = markdown.trim('\n', '\r').dropLastWhile { it.isHighSurrogate() }.trimEnd()
        val lines = text.lines()
        if (!isInRow) return lines
        val row = lines.filter { it.isNotBlank() }.joinToString(" ") { it.trim() }
        // A bar would start another cell, unless the answer is for several of them.
        return listOf(if ('|' in replacedText) row else row.replace(Bar) { if (it.value.length == 1) "\\|" else it.value })
    }

    private val RichParagraph.plainText: String get() = children.joinToString("") { it.text }

    private fun plainParagraph(text: String): RichParagraph =
        RichParagraph().also { it.children += RichSpan(paragraph = it, text = text) }

    /** Markdown has no spaces at its edges, but a text that goes on in the middle of a line can start with one. */
    private fun keepOuterSpaces(markdown: String, parsed: List<RichParagraph>) {
        val first = parsed.first()
        if (markdown.startsWith(' ') && first.isText && hasTextBefore && charBefore?.isWhitespace() == false)
            first.children.add(0, RichSpan(paragraph = first, text = " "))
        val last = parsed.last()
        if (markdown.endsWith(' ') && last.isText && hasTextBehind && charBehind?.isWhitespace() == false)
            last.children += RichSpan(paragraph = last, text = " ")
    }

    /** A rewritten list item stays an item at its level. */
    private fun keepListItem(parsed: List<RichParagraph>) {
        val first = parsed.first()
        // Without the markers, several whole items can become plain text.
        if (item == null || hasTextBefore || (target.type !is ConfigurableListLevel && first.type !is ConfigurableListLevel)) return
        // The items around a quote are added when the paragraphs are inserted into it.
        val depth = item.level - 1 - outerListDepth
        parsed.forEach { paragraph ->
            val type = paragraph.type
            if (type is ConfigurableListLevel) type.level += depth
            else if (paragraph.listDepth > 0) paragraph.listDepth += depth
            // Markdown has no style for the markers of a list.
            if ((type as? ConfigurableListLevel)?.level != item.level - outerListDepth) return@forEach
            if (type is OrderedList && item is OrderedList) paragraph.type = type.copy(styleTypeOverride = item.styleTypeOverride)
            if (type is UnorderedList && item is UnorderedList) paragraph.type = type.copy(styleTypeOverride = item.styleTypeOverride)
        }
        if (target.type is ConfigurableListLevel && first.isText && first.headingStyle == HeadingStyle.Normal && first.quote == null)
            first.type = target.type.copy().also { (it as ConfigurableListLevel).level -= outerListDepth }
    }

    /**
     * Markdown has no alignment, direction or line height, so the new paragraphs take the ones of the old one. A
     * heading that comes back without its `#` stays a heading.
     */
    private fun keepParagraphFormat(parsed: List<RichParagraph>) {
        parsed.forEach { if (it.type !is CodeBlock && !it.isDivider) it.paragraphStyle = target.paragraphStyle.merge(it.paragraphStyle) }
        val first = parsed.first()
        // The look of a heading is on its text, and not only on the paragraph.
        if (first.isNotEmpty() && first.headingStyle == HeadingStyle.Normal && !replacesHeading(first))
            first.applyHeadingStyle(target.headingStyle)
    }

    /** Whether [first], the first new paragraph, is something else than the text of the heading that it takes the place of. */
    fun replacesHeading(first: RichParagraph): Boolean =
        target.headingStyle != HeadingStyle.Normal && !hasTextBefore && !first.isDivider &&
            (first.type is CodeBlock || (first.quote != null && target.quote == null) ||
                (first.type is ConfigurableListLevel && target.type !is ConfigurableListLevel))

    private val RichParagraph.isText: Boolean get() = type is DefaultParagraph && isNotEmpty() && !isDivider

    private companion object {
        /** A bar, with the backslash that escapes it. */
        val Bar = Regex("\\\\?\\|")
    }
}
