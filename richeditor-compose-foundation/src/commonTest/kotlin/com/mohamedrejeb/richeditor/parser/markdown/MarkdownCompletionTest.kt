package com.mohamedrejeb.richeditor.parser.markdown

import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextAlert
import com.mohamedrejeb.richeditor.document.RichTextBlock
import com.mohamedrejeb.richeditor.document.RichTextBlockType
import com.mohamedrejeb.richeditor.document.toMarkdown
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** What is shown of a text that is still being written. */
@OptIn(ExperimentalRichTextApi::class)
class MarkdownCompletionTest {

    private fun read(markdown: String) = MarkdownStreamReader().read(markdown, isFinished = false)

    /** Compares the Markdown of what is shown for [soFar] with [shown]. */
    private fun assertShown(shown: String, soFar: String) {
        assertEquals(shown, read(soFar).document.toMarkdown(), "Shown for: $soFar")
    }

    @Test
    fun `formatting without an end is closed`() {
        assertShown("a **bol**", "a **bol")
        assertShown("a **bol**", "a **bol ")
        assertShown("a **bold**", "a **bold*")
        assertShown("a **bold**", "a **bold**")
        assertShown("a *it*", "a *it")
        assertShown("a *it*", "a _it")
        assertShown("~~no~~", "~~no")
        assertShown("~~no~~", "~~no~")
        assertShown("***both***", "***both")
        assertShown("***both***", "***both*")
        assertShown("**a *b***", "**a *b")
        assertShown("**a *b* c**", "**a *b* c")
        assertShown("`co`", "`co")
        assertShown("**a `b*`**", "**a `b*")
        assertShown("## A *b*", "## A *b")
        assertShown("- a\n- **b**", "- a\n- **b")
        assertShown("**a**\n**b**", "**a\nb")
        assertShown("**[https://a.com/_b](https://a.com/_b)**", "**https://a.com/_b")
        assertShown("**[https://a.com](https://a.com)** b", "**https://a.com** b")
        assertShown("*[https://a.com](https://a.com)* b", "_https://a.com_ b")
    }

    @Test
    fun `text that is no formatting stays`() {
        for (text in listOf("2 * 3 is 6", "snake_case and x_y", "cp ~/a", "It costs $5", "a < b", "a <b and c", "f(x) = y", "Stop!", "**a** b",
            "See https://pytorch.org/docs/_modules/torch.html for more", "At www.a.com/_b", "[^1]: Smith, J. A foot", "[Alice]: Hello, you")) {
            assertEquals(MarkdownDocumentReader.read(text), read(text).document, text)
        }
    }

    @Test
    fun `a paragraph that ended is not changed`() {
        assertShown("\\*\\*a\n\nb", "**a\n\nb")
        assertShown("\\*\\*a", "**a\n\n")
        assertShown("> \\*\\*a\n>\n> **b**", "> **a\n>\n> **b")
        assertShown("> \\`a\n>\n> **b**", "> `a\n> \n> **b")
    }

    @Test
    fun `characters that only start something are left out`() {
        for (start in listOf("*", "**", "***", "`", "``", "_", "~~", "[", "![", "<", "\\", "<b", "</u", "<a ", "<a hr", "<a href=", "<a href=\"https://exa", "<b c=\"d\" e")) assertShown("a", "a $start")
        for (start in listOf("#", "##", "## ", "-", "- ", "--", "*", ">", "> ", "1", "1.", "=", "`", "```", "```kot", "|", "- [", "- [ ]", "- [x] ", "$", "$$", "\\"))
            assertShown("a", "a\n\n$start")
        assertShown("a", "a\n-")
        assertShown("a", "a\n=")
        for (start in listOf("[b]:", "[b]: https://e", "[b]: https://e.com ", "[b]: https://e.com \"T", "[b]: <c d")) assertShown("a", "a\n\n$start")
    }

    @Test
    fun `a link without its end is its text`() {
        assertShown("the docs", "the [docs")
        assertShown("the docs", "the [docs]")
        assertShown("the docs", "the [docs](")
        assertShown("the docs", "the [docs](https://exa")
        assertShown("the docs", "the [docs](https://exa \"Tit")
        assertShown("the docs", "the [docs][1")
        assertShown("the **docs**", "the [**docs**](https://e")
        assertShown("the **docs**", "the **[docs](https://e")
        assertShown("the [docs](https://e_x.a/*)", "the [docs](https://e_x.a/*)")
    }

    @Test
    fun `the text of a link without its end does not start a block`() {
        for (soFar in listOf("[1. Setup](https://exa", "[1. Setup", "[2) Setup", "[- Setup", "[# Setup](h", "[> Setup")) {
            for (before in listOf("", "a\n", "a\n\n", "- ", "> ")) {
                val block = read(before + soFar).document.blocks.last()
                val expected = read(before + "b").document.blocks.last()
                assertEquals(soFar.drop(1).substringBefore(']'), block.text.substringAfter("a").trim(), before + soFar)
                assertEquals(expected.type, block.type, before + soFar)
                assertEquals(0, block.headingLevel, before + soFar)
            }
        }
    }

    @Test
    fun `an image without its end is left out`() {
        assertShown("a", "a ![cha")
        assertShown("a", "a ![the `fo")
        assertShown("", "![the `fo")
        assertShown("a", "a ![chart](https://exa")
        assertShown("", "![chart](https://exa")
        assertShown("", "[![chart](https://exa")
        assertShown("![chart](x.png)", "[![chart](x.png)](https://exa")
        assertShown("a ![chart](x.png)", "a ![chart](x.png)")
    }

    @Test
    fun `the first line of a table waits for the line below it`() {
        assertShown("a", "a\n\n| b")
        assertShown("a", "a\n\n| b | c |")
        assertShown("a", "a\n\n| b | c |\n")
        assertShown("a", "a\n\n| b | c |\n|--")
        assertEquals(RichTextBlockType.Table::class, read("| b | c |\n|---|---|\n").document.blocks.single().type::class)
        assertShown("| b | c |\n| --- | --- |\n| 1 | **2** |", "| b | c |\n|---|---|\n| 1 | **2")
        assertShown("| b | c |\n| --- | --- |\n| **1** |  |", "| b | c |\n|---|---|\n| **1")
        assertShown("| b |", "| b |\n\n")
    }

    @Test
    fun `a code block without its end is open`() {
        fun assertCode(code: String, isOpen: Boolean, soFar: String) {
            val content = read(soFar)
            val lines = content.document.blocks.filter { it.type is RichTextBlockType.CodeBlock }
            assertEquals(code, lines.joinToString("\n") { it.text }, soFar)
            assertEquals(isOpen, content.isLastBlockOpen, soFar)
        }
        assertCode("", isOpen = true, "```kotlin\n")
        assertCode("val **a", isOpen = true, "```kotlin\nval **a")
        assertCode("val a", isOpen = true, "```kotlin\nval a\n``")
        assertCode("val a", isOpen = false, "```kotlin\nval a\n```")
        assertCode("val a", isOpen = false, "```kotlin\nval a\n```\n")
        assertCode("val a", isOpen = true, "- a\n  ```\n  val a")
        assertCode("| a", isOpen = true, "> ~~~\n> | a")
        assertCode("val a", isOpen = false, "```\nval a\n```\n\ntext **a")
    }

    @Test
    fun `a formula without its end is open`() {
        fun assertFormula(latex: String?, soFar: String, isOpen: Boolean = true) {
            val content = read(soFar)
            assertEquals(latex, (content.document.blocks.last().type as? RichTextBlockType.Math)?.latex, soFar)
            assertEquals(isOpen, content.isLastBlockOpen, soFar)
        }
        assertFormula(null, "$$", isOpen = false)
        assertFormula(null, "$$\n", isOpen = false)
        assertFormula("\\frac{a", "$$ \\frac{a")
        assertFormula("\\frac{a", "$$\n\\frac{a")
        assertFormula("x_1", "$$\nx_1\n$")
        assertFormula("x_1", "\\[\nx_1\n\\")
        assertFormula("x_1", "> $$\n> x_1")
        assertFormula("x_1", "- a\n\n  $$\n  x_1")
        assertFormula("x", "```math\nx")
        assertFormula("x_1", "$$\nx_1\n$$", isOpen = false)
        assertFormula("x_1", "$$\nx_1\n$$\n", isOpen = false)
    }

    @Test
    fun `a formula in text without its end is its source`() {
        assertEquals("so \\(\\frac{a_1", read("so \\(\\frac{a_1").document.blocks.single().text)
        assertEquals(RichTextBlock("so (a", spans = emptyList()).text, MarkdownDocumentReader.read("so \\(a").blocks.single().text)
    }

    @Test
    fun `any start of any text can be shown`() {
        val symbols = "**__~~``[[]](()!<>\\$$|#-+1.:\"' \n\n\nab"
        for (seed in 0 until 5000) {
            val random = Random(seed)
            val markdown = (1..random.nextInt(1, 60)).map { symbols.random(random) }.joinToString("")
            val content = read(markdown)
            assertTrue(content.document.blocks.isNotEmpty())
            if (markdown.endsWith("\n\n") && !content.isLastBlockOpen)
                assertEquals(MarkdownDocumentReader.read(markdown), content.document, "Seed $seed: $markdown")
        }
    }

    @Test
    fun `half of an emoji is left out`() {
        val half = "\uD83D"
        assertShown("a", "a $half")
        assertShown("**a**", "**a $half")
        for (block in listOf("```\na", "$$\na")) assertEquals(read(block).document, read(block + half).document)
        assertShown("a \uD83D\uDE00", "a \uD83D\uDE00")
    }

    @Test
    fun `the title of an alert waits for its end`() {
        assertShown("a", "a\n\n> [!NO")
        assertShown("a", "a\n\n> [!NOTE]")
        for (soFar in listOf("> [!NOTE]\n", "> [!NOTE]\n> ", "> [!NOTE]\n> **")) {
            assertEquals(RichTextAlert.Note, read(soFar).document.blocks.single().quote?.alert, soFar)
        }
        assertShown("> [!NOTE]\n> **a**", "> [!NOTE]\n> **a")
    }

    /** Counts how often a character is read. */
    private class CountedText(private val text: String) : CharSequence {
        var reads = 0
        override val length get() = text.length
        override fun get(index: Int): Char = text[index].also { reads++ }
        override fun subSequence(startIndex: Int, endIndex: Int): CharSequence {
            reads += endIndex - startIndex
            return text.subSequence(startIndex, endIndex)
        }
        override fun toString() = text
    }

    @Test
    fun `long texts of markers are completed without repeating the work`() {
        val parts = listOf(
            "[", "](", "*a _b ", "_a ", "`a``", "<a ", "<a b", "<a\n", "$ a", "\$a\$ ", "![", "\\(", "\\(a\\) ", "[a](b", "~~a", "a* ", "[a]( (",
            "[a](b (", "[a](b (c", "[a](b \"", "[a](b '", "[a](<", "[a](b(", "[a]((b)", "[a][", "[a](", "<b> ", "`", "a`", "\\", "http://", "https://a_ ", "[b]: ",
        )
        val texts = parts.map { it.repeat(20_000 / it.length) } + ("_a ".repeat(4_000) + "b* ".repeat(4_000)) +
            ("[a](b".repeat(2_000) + " ".repeat(10_000) + "x") +
            ("[a](b \"c' d) ".repeat(500) + "\"" + " ".repeat(5_000) + "'" + " ".repeat(5_000) + ")" + " ".repeat(5_000) + "x") +
            ("[[](< ](b \"".repeat(900) + "> \"" + "a".repeat(10_000)) +
            (200 downTo 1).joinToString(" a ") { "$".repeat(it) }
        for (text in texts) for (end in listOf("", "\nx", " x", ")", "\n)")) {
            val counted = CountedText(text + end)
            InlineCompletion(counted).complete()
            assertTrue(counted.reads < 40 * counted.length, "${counted.reads} reads for ${text.take(12)}… with $end")
        }
    }
}
