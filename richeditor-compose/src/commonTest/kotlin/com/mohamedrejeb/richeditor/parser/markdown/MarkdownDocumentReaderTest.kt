package com.mohamedrejeb.richeditor.parser.markdown

import androidx.compose.ui.text.style.TextAlign
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextBlock
import com.mohamedrejeb.richeditor.document.RichTextBlockType
import com.mohamedrejeb.richeditor.document.RichTextSpanMark
import com.mohamedrejeb.richeditor.document.RichTextTable
import com.mohamedrejeb.richeditor.parser.utils.MaxSpanDepth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

@OptIn(ExperimentalRichTextApi::class)
class MarkdownDocumentReaderTest {

    private fun blocks(markdown: String): List<RichTextBlock> = MarkdownDocumentReader.read(markdown).blocks

    private fun texts(markdown: String): List<String> = blocks(markdown).map { it.text }

    private fun table(markdown: String): RichTextTable =
        assertIs<RichTextBlockType.Table>(blocks(markdown).single().type).table

    private fun formulas(markdown: String): List<String> = blocks(markdown).flatMap { block ->
        val type = block.type
        if (type is RichTextBlockType.Math) listOf(type.latex)
        else block.spans.filterIsInstance<RichTextSpanMark.Math>().map { block.text.substring(it.range) }
    }

    @Test
    fun `an empty line separates paragraphs and a line end is a line break`() {
        val blocks = blocks("a\nb\n\n\n\nc  \nd\\\ne<br>f<br>\ng")

        assertEquals(listOf("a", "b", "c", "d", "e", "f", "g"), blocks.map { it.text })
        assertEquals(listOf(false, true, false, true, true, true, true), blocks.map { it.isLineBreak })
    }

    @Test
    fun `an empty document has one empty paragraph`() {
        listOf("", "\n\n", "<!-- c -->", "[a]: b").forEach { assertEquals(listOf(RichTextBlock()), blocks(it), it) }
    }

    @Test
    fun `a line of only a break is an empty paragraph`() {
        assertEquals(listOf("a", "", "b"), texts("a\n\n<br>\n\nb"))
        assertEquals(listOf("", "q", "", "h"), texts("<br>\nq\n<br>\n# h"))
    }

    @Test
    fun `an item can start with a link named like a box`() {
        val item = blocks("> 1. - [x](u) and \\(a\\)").last()
        assertEquals("x and a", item.text)
        assertEquals(listOf(RichTextSpanMark.Link(0..0, "u"), RichTextSpanMark.Math(6..6)), item.spans)

        // The address of a link in a quote.
        val link = blocks("- > [x]: u\n\n[x]").last()
        assertEquals(listOf<RichTextSpanMark>(RichTextSpanMark.Link(0..0, "u")), link.spans)

        // Code and other text with the same characters stay as they are written.
        assertEquals("- [x](u)", blocks("```\n- [x](u)\n```").single().text)
        assertEquals("- [x](u)", blocks("a\n\n    - [x](u)").last().text)
    }

    @Test
    fun `formatting goes on over a line end`() {
        val blocks = blocks("a **b\nc** d")

        assertEquals(listOf<RichTextSpanMark>(RichTextSpanMark.Bold(2..2)), blocks[0].spans)
        assertEquals(listOf<RichTextSpanMark>(RichTextSpanMark.Bold(0..0)), blocks[1].spans)
    }

    @Test
    fun `both kinds of headings are read`() {
        assertEquals(listOf(1, 1, 2, 3), blocks("# a\n\nb\n===\n\nc\n---\n\n### d").map { it.headingLevel })
    }

    @Test
    fun `a single dash below a text starts a list`() {
        val blocks = blocks("Items:\n-")

        assertEquals(listOf("Items:", ""), blocks.map { it.text })
        assertEquals(0, blocks[0].headingLevel)
        assertIs<RichTextBlockType.ListItem>(blocks[1].type)
    }

    @Test
    fun `a divider is read`() {
        assertEquals(listOf(RichTextBlock("a"), RichTextBlock(type = RichTextBlockType.Divider), RichTextBlock("b")), blocks("a\n\n---\n\nb"))
    }

    @Test
    fun `the first item says where a list starts`() {
        fun starts(markdown: String) = blocks(markdown).map { (it.type as RichTextBlockType.ListItem).startNumber }

        assertEquals(listOf(null, null, null), starts("1. a\n1. b\n7. c"))
        assertEquals(listOf<Int?>(5, null), starts("5. a\n6. b"))
    }

    @Test
    fun `blocks in a list item stay in it`() {
        val blocks = blocks("1. a\n\n   b\n\n   ```kotlin\n   c\n   ```\n2. d\n   - [ ] e\n   - [x] f")

        assertEquals(listOf("a", "b", "c", "d", "e", "f"), blocks.map { it.text })
        assertEquals(listOf(0, 1, 1, 0, 0, 0), blocks.map { it.listDepth })
        assertEquals("kotlin", assertIs<RichTextBlockType.CodeBlock>(blocks[2].type).language)
        assertEquals(RichTextBlockType.ListItem(ordered = true, indent = 0), blocks[3].type)
        assertEquals(RichTextBlockType.ListItem(ordered = false, indent = 1, checked = false), blocks[4].type)
        assertEquals(RichTextBlockType.ListItem(ordered = false, indent = 1, checked = true), blocks[5].type)
    }

    @Test
    fun `an item that starts with another block is written as an empty item`() {
        val blocks = blocks("- > q\n- - n")

        assertEquals(listOf("", "q", "", "n"), blocks.map { it.text })
        assertEquals(1, blocks[1].listDepth)
        assertEquals(1, blocks[1].quote?.depth)
        assertEquals(1, assertIs<RichTextBlockType.ListItem>(blocks[3].type).indent)
    }

    @Test
    fun `quotes and alerts are read`() {
        val blocks = blocks("> [!WARNING]\n> a\n\n> b\n> > c\n>\n> d\n\n> e")

        assertEquals(listOf("a", "b", "c", "d", "e"), blocks.map { it.text })
        assertEquals(listOf<Int?>(1, 1, 2, 1, 1), blocks.map { it.quote?.depth })
        assertEquals(listOf("warning", null, null, null, null), blocks.map { it.quote?.alert?.toString() })
        assertEquals(listOf<Boolean?>(false, true, false, false, true), blocks.map { it.quote?.isQuoteStart })
    }

    @Test
    fun `an alert without text stays`() {
        val block = blocks("> [!NOTE]").single()

        assertEquals("", block.text)
        assertEquals("note", block.quote?.alert?.toString())
    }

    @Test
    fun `a table is read with its formatting and alignment`() {
        val table = table("| a | b | c |\n|:-:|--:|---|\n| **x** | y\\|z `p\\|q` | $1<2$ |\n| 1<br>2 |\n| 1 | 2 | 3 | 4 |")

        assertEquals(listOf("a", "b", "c"), table.header.map { it.text })
        assertEquals(listOf(TextAlign.Center, TextAlign.End, TextAlign.Unspecified), table.columnAlignments)
        assertEquals(listOf("x", "y|z p|q", "1<2"), table.rows[0].map { it.text })
        assertEquals(listOf<RichTextSpanMark>(RichTextSpanMark.Bold(0..0)), table.rows[0][0].spans)
        assertEquals(listOf<RichTextSpanMark>(RichTextSpanMark.CodeSpan(4..6)), table.rows[0][1].spans)
        assertEquals(listOf<RichTextSpanMark>(RichTextSpanMark.Math(0..2)), table.rows[0][2].spans)
        assertEquals(listOf("1\n2", "", ""), table.rows[1].map { it.text })
        assertEquals(listOf("1", "2", "3"), table.rows[2].map { it.text })
    }

    @Test
    fun `a table that is mostly missing cells is read as text`() {
        val columns = 200
        val markdown = "|" + " a |".repeat(columns) + "\n|" + "-|".repeat(columns) + "\n" + "| b |\n".repeat(100)

        val blocks = blocks(markdown)

        assertEquals(101, blocks.size)
        assertEquals("b", blocks.last().text)
    }

    @Test
    fun `every way to write a formula is read`() {
        assertEquals(
            listOf("a_1 * b_2", "c", "d", "e", "x\n- y", "\\frac{a}{b}\n+ 1", "f"),
            formulas(
                "\\(a_1 * b_2\\) and \$c\$ and \$\$d\$\$ here\n\$\$e\$\$\n\n\$\$\nx\n- y\n\$\$\n\n" +
                    "\\[\n\\frac{a}{b}\n+ 1\n\\]\n\n```math\nf\n```",
            ),
        )
    }

    @Test
    fun `a formula in a list and in a quote has no markers in it`() {
        assertEquals(listOf("a\nb"), formulas("- \\[\n  a\n  b\n  \\]"))
        assertEquals(listOf("a\n> b"), formulas("> \$\$\n> a\n> > b\n> \$\$"))
    }

    @Test
    fun `text next to a formula stays`() {
        val blocks = blocks("a\n\$\$x\$\$\nb")

        assertEquals(listOf("a", "", "b"), blocks.map { it.text })
        assertIs<RichTextBlockType.Math>(blocks[1].type)
        assertEquals(false, blocks[2].isLineBreak)
    }

    @Test
    fun `a formula in a heading stays in the heading`() {
        val block = blocks("# a \$\$x\$\$").single()

        assertEquals("a x", block.text)
        assertEquals(1, block.headingLevel)
    }

    @Test
    fun `what only looks like a formula stays text`() {
        mapOf(
            "It costs \$5 and \$10." to "It costs \$5 and \$10.",
            "`\\(a\\)` and `\$b\$`" to "\\(a\\) and \$b\$",
            "\\\\(a\\\\)" to "\\(a\\)",
            "\\(a" to "(a",
            "```\n\\[\na\n\\]\n```" to "\\[\na\n\\]",
        ).forEach { (markdown, text) ->
            assertEquals(emptyList(), formulas(markdown), markdown)
            assertEquals(text, texts(markdown).joinToString("\n"), markdown)
        }
    }

    @Test
    fun `characters that stand in for a formula in the parser can be in the text`() {
        assertEquals(listOf("\uE000 0 \uE000 a"), texts("\uE000 0 \uE000 \\(a\\)"))
        assertEquals(listOf("a"), formulas("\uE000 0 \uE000 \\(a\\)"))
    }

    @Test
    fun `an entity cannot stand in for a formula`() {
        assertEquals(listOf("a"), formulas("\\(a\\) &#xE000;0&#xE000;"))
        assertEquals("a \uE0000\uE000", texts("\\(a\\) &#xE000;0&#xE000;").single())
    }

    @Test
    fun `links by reference and in angle brackets are read`() {
        val block = blocks("[a][1] [b] [c] <https://d.e> <f@g.h>\n\n[1]: https://a.b \"t\"\n[B]: <https://c.d>").single()

        assertEquals("a b [c] https://d.e f@g.h", block.text)
        assertEquals(
            listOf("https://a.b", "https://c.d", "https://d.e", "mailto:f@g.h"),
            block.spans.map { (it as RichTextSpanMark.Link).url },
        )
    }

    @Test
    fun `a footnote stays text`() {
        assertEquals(listOf("a[^1]", "[^1]: b"), texts("a[^1]\n\n[^1]: b"))
    }

    @Test
    fun `an image and code in a link keep the link`() {
        val block = blocks("[![i](https://i.j)](https://l.m) [`c`](https://n.o)").single()

        assertEquals(listOf("https://l.m", "https://n.o"), block.spans.filterIsInstance<RichTextSpanMark.Link>().map { it.url })
        assertEquals("https://i.j", block.spans.filterIsInstance<RichTextSpanMark.Image>().single().url)
        assertEquals(1, block.spans.filterIsInstance<RichTextSpanMark.CodeSpan>().size)
    }

    @Test
    fun `text behind four spaces is code`() {
        val blocks = blocks("a\n\n    b &amp;\n      c\n\n    d")

        assertEquals(listOf("a", "b &amp;", "  c", "", "d"), blocks.map { it.text })
        assertTrue(blocks.drop(1).all { it.type is RichTextBlockType.CodeBlock })
    }

    @Test
    fun `HTML in a quote stays in the quote`() {
        val blocks = blocks("> <div>\n> <b>a</b>\n> </div>\n>\n> b")

        assertEquals(listOf("a", "b"), blocks.map { it.text })
        assertTrue(blocks.all { it.quote?.depth == 1 })
        assertEquals(listOf<RichTextSpanMark>(RichTextSpanMark.Bold(0..0)), blocks[0].spans)
    }

    @Test
    fun `code between line breaks keeps its line breaks`() {
        assertEquals(listOf("", "a", "<br>", "b"), texts("<br>\n```\na\n<br>\nb\n```"))
    }

    @Test
    fun `deep nesting stops at the limit and keeps the text`() {
        val depth = 3000
        listOf(
            "> ".repeat(depth) + "deep",
            "- ".repeat(depth) + "deep",
            (0 until 300).joinToString("\n") { "> ".repeat(it) + "<br>" } + "\n\ndeep",
        ).forEach { markdown ->
            val blocks = blocks(markdown)

            assertEquals("deep", blocks.last().text)
            assertTrue(blocks.all { (it.quote?.depth ?: 0) <= MaxSpanDepth && it.listDepth <= MaxSpanDepth })
        }
    }

    @Test
    fun `a quote in a list item has no quote marker in its text`() {
        listOf("- x\n\n  > a\n  > b\n  > > c", "1. x\n\n    > a\n    > b\n    > > c").forEach { markdown ->
            val blocks = blocks(markdown)

            assertEquals(listOf("x", "a", "b", "c"), blocks.map { it.text }, markdown)
            assertEquals(listOf(null, 1, 1, 2), blocks.map { it.quote?.depth }, markdown)
        }
        assertEquals(listOf("x", "a", "> b"), texts("- x\n\n    > a\n    > \\> b"))
    }

    @Test
    fun `a cell can hold only a quote marker`() {
        val table = (blocks("| > |\n|---|\n| > |").single().type as RichTextBlockType.Table).table

        assertEquals(listOf(">", ">"), (table.header + table.rows.single()).map { it.text })
    }

    @Test
    fun `a formula in brackets is a formula`() {
        val block = blocks("In [\$0$, \$1$) or [\$a$, \$b$], but [$5 and $6]").single()

        assertEquals("In [0, 1) or [a, b], but [$5 and $6]", block.text)
        assertEquals(4, block.spans.filterIsInstance<RichTextSpanMark.Math>().size)
        assertEquals(listOf(RichTextSpanMark.Link(0..0, "u"), RichTextSpanMark.Math(0..0)), blocks("[\$x$](u)").single().spans)
    }

    @Test
    fun `a formula can touch markers and punctuation`() {
        val block = blocks("**a**\$x\$**b** (\$y\$) **\$z\$** \"\$w\$\", \$n\$-th").single()

        assertEquals("axb (y) z \"w\", n-th", block.text)
        assertEquals(5, block.spans.filterIsInstance<RichTextSpanMark.Math>().size)
    }

    @Test
    fun `prices are not formulas`() {
        listOf("\$5-\$10, US\$5/\$6, \$5 (\$6)", "about \$5M–\$6M (or \$7) and [\$8]", "\$5 and \$6").forEach { text ->
            assertEquals(RichTextBlock(text), blocks(text).single())
        }
    }

    @Test
    fun `a bar in the formula of a cell is not escaped`() {
        val table = (blocks("| $\\|x\\|$ |\n|---|").single().type as RichTextBlockType.Table).table

        assertEquals("|x|", table.header.single().text)
    }

    @Test
    fun `an escaped backslash in front of a bracket ends no formula`() {
        assertEquals(listOf("[ a", "b \\]"), texts("\\[ a\nb \\\\]"))
        assertEquals(RichTextBlockType.Math("a \\\\\nb"), blocks("\\[ a \\\\\nb \\]").single().type)
    }

    @Test
    fun `a formula in code behind four spaces is lines of code`() {
        assertEquals(listOf("a", "$$", "x", "$$"), texts("a\n\n    $$\n    x\n    $$"))
    }

    @Test
    fun `an address by reference can have escaped parentheses`() {
        val link = blocks("[a][1]\n\n[1]: https://b.c/A_\\(b\\)").single().spans.single() as RichTextSpanMark.Link

        assertEquals("https://b.c/A_(b)", link.url)
    }

    @Test
    fun `an empty paragraph in HTML is kept`() {
        assertEquals(listOf("a", "", "b"), texts("a\n\n<br/>\n\nb"))
        assertEquals(listOf("a", "", "b"), texts("a\n\n<p></p>\n\nb"))
        assertEquals(listOf("a", "b"), texts("a\n\n</div>\n\nb"))
        assertEquals(listOf(1, 0), blocks("<h1></h1>\n\nb").map { it.headingLevel })
        assertEquals(listOf("a"), texts("<div>\n<p>a</p>\n</div>"))
    }

    @Test
    fun `text with many addresses and line breaks finds each address`() {
        val definitions = (0 until 2_000).joinToString("\n") { "[a$it]: b$it" }
        val blocks = blocks(definitions + "\n\n" + (0 until 2_000).joinToString("\n") { "<br>\n[a$it]" })

        assertEquals("b1999", (blocks.last().spans.single() as RichTextSpanMark.Link).url)
    }

    @Test
    fun `a formula in brackets can hold another one`() {
        assertEquals(listOf("\\text{for \\(n\\)}"), formulas("(\$\\text{for \\(n\\)}\$)"))
    }

    @Test
    fun `spaces behind a formula on its own line do not put it in the text`() {
        listOf("\$\$x\$\$ ", "\$\$x\$\$   ", "\$\$x\$\$  \n\na", "\$\$x\$\$  \na").forEach { markdown ->
            assertEquals(RichTextBlockType.Math("x"), blocks(markdown).first().type, "'$markdown'")
        }
        assertEquals("a", blocks("\$\$x\$\$  \na").last().text)
        assertEquals(RichTextBlockType.Paragraph, blocks("\$\$x\$\$ a").single().type)
    }
}
