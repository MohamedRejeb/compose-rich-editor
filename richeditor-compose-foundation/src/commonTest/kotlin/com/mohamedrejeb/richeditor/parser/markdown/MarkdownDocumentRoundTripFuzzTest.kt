package com.mohamedrejeb.richeditor.parser.markdown

import androidx.compose.ui.text.style.TextAlign
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.InlineImagePlaceholder
import com.mohamedrejeb.richeditor.document.RichTextAlert
import com.mohamedrejeb.richeditor.document.RichTextBlock
import com.mohamedrejeb.richeditor.document.RichTextBlockType
import com.mohamedrejeb.richeditor.document.RichTextDocument
import com.mohamedrejeb.richeditor.document.RichTextQuote
import com.mohamedrejeb.richeditor.document.RichTextSpanMark
import com.mohamedrejeb.richeditor.document.RichTextTable
import com.mohamedrejeb.richeditor.document.RichTextTableCell
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals

/** Writes random documents with every kind of content as Markdown and reads them again. */
@OptIn(ExperimentalRichTextApi::class)
class MarkdownDocumentRoundTripFuzzTest {

    @Test
    fun `a document is read as it was written`() {
        for (seed in 0 until 1500) {
            val document = RandomDocument(Random(seed), hasSymbols = seed % 3 == 0).next()

            val markdown = MarkdownDocumentWriter.write(document)
            val message = "Seed $seed:\n$markdown\n"

            assertEquals(document.blocks.joinToString("\n"), MarkdownDocumentReader.read(markdown).blocks.joinToString("\n"), message)
            assertEquals(markdown, MarkdownDocumentWriter.write(MarkdownDocumentReader.read(markdown)), message)
        }
    }

    /** @param hasSymbols the text has characters that mean something in Markdown. */
    internal class RandomDocument(private val random: Random, private val hasSymbols: Boolean) {
        private val blocks = mutableListOf<RichTextBlock>()

        /** @property number the number that an item in this place gets when it says no other one. */
        private class Level(val quoteDepth: Int, var number: Int)

        fun next(): RichTextDocument {
            repeat(random.nextInt(1, 6)) { addBlocks(quote = null, listDepth = 0) }
            return RichTextDocument(blocks)
        }

        private fun chance(percent: Int) = random.nextInt(100) < percent

        /** Adds one block, or a quote or a list with what is in it. */
        private fun addBlocks(quote: RichTextQuote?, listDepth: Int, nesting: Int = 0) {
            when (random.nextInt(if (nesting < 3) 14 else 10)) {
                in 0..3 -> addText(quote, listDepth)
                4 -> addBlock(RichTextBlock(text = line(), headingLevel = random.nextInt(1, 7)), quote, listDepth)
                5 -> addBlock(RichTextBlock(type = RichTextBlockType.Divider), quote, listDepth)
                6 -> addCode(quote, listDepth)
                7 -> addBlock(RichTextBlock(type = RichTextBlockType.Table(table())), quote, listDepth)
                8 -> addBlock(RichTextBlock(type = RichTextBlockType.Math(formula())), quote, listDepth)
                9 -> addBlock(RichTextBlock(), quote, listDepth)
                in 10..11 -> addQuote(quote, listDepth, nesting)
                else -> addList(quote, listDepth, nesting)
            }
        }

        private fun addBlock(block: RichTextBlock, quote: RichTextQuote?, listDepth: Int) {
            blocks += block.copy(quote = quote, listDepth = listDepth).withMarks()
        }

        private fun addText(quote: RichTextQuote?, listDepth: Int) {
            repeat(random.nextInt(1, 4)) { index ->
                if (index > 0 && chance(10)) addBlock(RichTextBlock(isLineBreak = true), quote, listDepth)
                addBlock(RichTextBlock(text = line(), isLineBreak = index > 0), quote, listDepth)
            }
        }

        private fun addCode(quote: RichTextQuote?, listDepth: Int) {
            val previous = blocks.lastOrNull()
            val language = listOf(null, "kotlin", "js").random(random)
            repeat(random.nextInt(1, 4)) { index ->
                val type = RichTextBlockType.CodeBlock(
                    language = language,
                    isBlockStart = index == 0 && previous?.type is RichTextBlockType.CodeBlock,
                )
                val code = listOf("", "a", "  b", "```", "# c", "- d", "$$", "> e").random(random)
                blocks += RichTextBlock(text = code, type = type, quote = quote, listDepth = listDepth)
            }
        }

        private fun addQuote(quote: RichTextQuote?, listDepth: Int, nesting: Int) {
            val start = blocks.size
            val alert = if (chance(30)) listOf(RichTextAlert.Note, RichTextAlert.Warning).random(random) else null
            val inner = RichTextQuote(depth = (quote?.depth ?: 0) + 1, alert = alert)
            val previous = blocks.lastOrNull()
            // Two quotes in a row are kept apart. Only a block directly in the second one can say so.
            if (previous != null && (previous.quote?.depth ?: 0) >= inner.depth && previous.itemsAround > listDepth - 1) {
                addText(inner, listDepth)
                blocks[start] = blocks[start].copy(quote = RichTextQuote(inner.depth, alert, isQuoteStart = true))
            }
            repeat(random.nextInt(1, 4)) { addBlocks(inner, listDepth, nesting + 1) }
        }

        private val RichTextBlock.itemsAround: Int
            get() = (type as? RichTextBlockType.ListItem)?.indent ?: listDepth

        private fun addList(quote: RichTextQuote?, listDepth: Int, nesting: Int) {
            val isOrdered = chance(50)
            val isTask = !isOrdered && chance(30)
            // The same kind of list right above would go on.
            addText(quote, listDepth)
            repeat(random.nextInt(1, 4)) { index ->
                val type = RichTextBlockType.ListItem(
                    ordered = isOrdered,
                    indent = listDepth,
                    startNumber = if (isOrdered && index == 0 && chance(30)) random.nextInt(2, 2000) else null,
                    checked = if (isTask) chance(50) else null,
                )
                val headingLevel = if (chance(10)) 2 else 0
                val text = if (chance(85)) line() else ""
                blocks += RichTextBlock(text = text, type = type, quote = quote, headingLevel = headingLevel).withMarks()
                if (text.isNotEmpty() && headingLevel == 0 && chance(20))
                    addBlock(RichTextBlock(text = line(), isLineBreak = true), quote, listDepth + 1)
                if (chance(35)) repeat(random.nextInt(1, 3)) { addBlocks(quote, listDepth + 1, nesting + 1) }
            }
        }

        private fun table(): RichTextTable {
            val columns = random.nextInt(1, 4)
            return RichTextTable(
                header = List(columns) { cell() },
                rows = List(random.nextInt(0, 3)) { List(columns) { cell() } },
                columnAlignments = List(columns) { listOf(TextAlign.Unspecified, TextAlign.Start, TextAlign.Center, TextAlign.End).random(random) },
            )
        }

        private fun cell(): RichTextTableCell {
            if (chance(15)) return RichTextTableCell("")
            val first = RichTextBlock(text = line()).withMarks()
            if (chance(80)) return RichTextTableCell(first.text, first.spans)
            return RichTextTableCell(first.text + "\n" + line(), first.spans)
        }

        private fun formula(): String =
            List(random.nextInt(1, 4)) { listOf("x", "\\frac{a}{b}", "- y", "+ z", "a_1 * b_2", "\\\\", "# b", "> 1", "1. a", "<b>").random(random) }.joinToString("\n")

        private fun line(): String {
            val words = List(random.nextInt(1, 5)) { if (hasSymbols && chance(40)) Symbols.random(random) else Words.random(random) }
            return words.joinToString(if (chance(80)) " " else "")
        }

        /** Adds marks that do not touch each other's edges in a way that Markdown cannot write. */
        private fun RichTextBlock.withMarks(): RichTextBlock {
            if (text.isEmpty() || type is RichTextBlockType.CodeBlock) return this
            val builder = StringBuilder()
            val marks = mutableListOf<RichTextSpanMark>()
            text.split(' ').forEach { word ->
                if (builder.isNotEmpty()) builder.append(' ')
                val start = builder.length
                val mark = if (word.isEmpty()) 99 else random.nextInt(30)
                builder.append(if (mark == 0) InlineImagePlaceholder.toString() else word)
                val range = start until builder.length
                when (mark) {
                    0 -> marks += RichTextSpanMark.Image(range, "https://i.j/${random.nextInt(9)}.png", description = "alt")
                    1, 2 -> if (headingLevel == 0) marks += RichTextSpanMark.Bold(range)
                    3 -> marks += RichTextSpanMark.Italic(range)
                    4 -> marks += RichTextSpanMark.Strikethrough(range)
                    5 -> marks += RichTextSpanMark.Underline(range)
                    6 -> marks += RichTextSpanMark.CodeSpan(range)
                    7 -> marks += RichTextSpanMark.Link(range, "https://x.y/${random.nextInt(9)}")
                    // LaTeX has no `\)` in a formula, and a tag, an image, a link, a backtick or a `\|` in one can be written in another way.
                    8 -> if ("\\)" !in word && "\\|" !in word && '`' !in word && "![" !in word && "](" !in word && !TagStart.containsMatchIn(word)) marks += RichTextSpanMark.Math(range)
                    9 -> if (headingLevel == 0) {
                        marks += RichTextSpanMark.Bold(range)
                        marks += RichTextSpanMark.Italic(range)
                    }
                    10 -> {
                        marks += RichTextSpanMark.CodeSpan(range)
                        marks += RichTextSpanMark.Link(range, "https://x.y/${random.nextInt(9)}")
                    }
                }
            }
            return copy(text = builder.toString(), spans = marks)
        }
    }

    private companion object {
        val Words = listOf("a", "word", "Hello", "two", "x1", "é", "end.")
        // Not a web address: it is written as it is, and then read as a link.
        val Symbols = listOf(
            "*", "**", "_", "~", "~~", "`", "``", "$", "$$", "$5", "[", "]", "(", ")", "<", ">", "<b>", "#", "##", "-", "+", "1.", "2)", "---",
            "|", "\\", "\\(", "\\)", "\\[", "\\]", "!", "&", "&amp;", ":", "=", "===", "*a*", "[a](b)", "[a]:", "[ ]", "[x]", "![", "\\*", ".", "[!NOTE]",
            "<br>", "```", "a_b", "2*3", "~a", "@",
        )
    }
}
