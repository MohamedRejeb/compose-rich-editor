package com.mohamedrejeb.richeditor.parser.markdown

import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextBlock
import com.mohamedrejeb.richeditor.document.RichTextDocument
import com.mohamedrejeb.richeditor.document.RichTextSpanMark
import com.mohamedrejeb.richeditor.document.fromMarkdown
import com.mohamedrejeb.richeditor.document.toMarkdown
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

@OptIn(ExperimentalRichTextApi::class)
class MarkdownStreamReaderTest {

    /** Reads [markdown] in [chunks] and compares what is shown after each one with a reader that starts anew. */
    private fun assertSameAsWhole(markdown: String, chunks: Sequence<Int>, message: String) {
        val reader = MarkdownStreamReader()
        var length = 0
        for (chunk in chunks) {
            length = minOf(length + chunk, markdown.length)
            val soFar = markdown.substring(0, length)
            val shown = reader.read(soFar, isFinished = false)
            val shownAnew = MarkdownStreamReader().read(soFar, isFinished = false)
            assertEquals(shownAnew.document.lines(), shown.document.lines(), "$message, unfinished at $length:\n$soFar\n")
            assertEquals(shownAnew.isLastBlockOpen, shown.isLastBlockOpen, "$message at $length")
            assertEquals(
                RichTextDocument.fromMarkdown(soFar).lines(),
                reader.read(soFar, isFinished = true).document.lines(),
                "$message, finished at $length:\n$soFar\n",
            )
            if (length == markdown.length) break
        }
    }

    private fun RichTextDocument.lines(): String = blocks.joinToString("\n")

    private fun randomChunks(random: Random) = generateSequence { random.nextInt(1, 40) }

    @Test
    fun `an answer that grows by one character is read as the whole text`() {
        assertSameAsWhole(answer, generateSequence { 1 }, "Answer")
    }

    @Test
    fun `random documents that grow are read as the whole text`() {
        for (seed in 0 until 150) {
            val random = Random(seed)
            val document = MarkdownDocumentRoundTripFuzzTest.RandomDocument(random, hasSymbols = seed % 3 == 0).next()
            assertSameAsWhole(document.toMarkdown(), randomChunks(random), "Seed $seed")
        }
    }

    @Test
    fun `random lines that grow are read as the whole text`() {
        for (seed in 0 until 600) {
            val random = Random(seed)
            val lineEnd = if (random.nextInt(5) == 0) "\r\n" else "\n"
            val markdown = List(random.nextInt(2, 25)) { randomLines.random(random) }.joinToString(lineEnd)
            assertSameAsWhole((if (random.nextInt(9) == 0) "\uFEFF" else "") + markdown, randomChunks(random), "Seed $seed")
        }
    }

    @Test
    fun `only the end is read again`() {
        val reader = MarkdownStreamReader()
        val markdown = "# Title\n\nFirst **text**.\n\nSecond"

        val before = reader.read(markdown, isFinished = false).document.blocks
        val after = reader.read("$markdown text", isFinished = false).document.blocks

        assertSame(before[0], after[0])
        assertSame(before[1], after[1])
        assertEquals("Second text", after[2].text)
    }

    @Test
    fun `an address that arrives later is used by the links above it`() {
        val reader = MarkdownStreamReader()
        val markdown = "See [the docs][1].\n\nMore text.\n\nEven more.\n\n"

        assertEquals("See [the docs][1].", reader.read(markdown, isFinished = false).document.blocks[0].text)
        // Half of an address would be a wrong link.
        val half = reader.read("$markdown[1]: https://exam", isFinished = false).document.blocks
        assertEquals("See [the docs][1].", half[0].text)
        assertEquals(3, half.size)

        val whole = reader.read("$markdown[1]: https://example.com\n", isFinished = false).document.blocks
        assertEquals(RichTextBlock("See the docs.", spans = listOf(RichTextSpanMark.Link(4..11, "https://example.com"))), whole[0])
    }

    @Test
    fun `an address that arrives later does not change how a paragraph is indented`() {
        val end = "Text\n\n- a\n    - b\n\nMore\n\n[1]: https://x.com\n\nEnd"
        for (start in listOf("Intro\n\n  See [docs][1] here", "1. First, see [docs][1]\n\n  Then go on."))
            assertSameAsWhole("$start\n\n$end", generateSequence { 1 }, start)
    }

    @Test
    fun `text below an item indented by two spaces does not hold back the parts below it`() {
        val markdown = "- a\n\n  more\n\n## Title\n\nText\n\nEnd"
        val reader = MarkdownStreamReader()

        val before = reader.read(markdown, isFinished = false).document.blocks
        val after = reader.read("$markdown.", isFinished = false).document.blocks

        for (index in 0 until before.lastIndex) assertSame(before[index], after[index])
        assertSameAsWhole("$markdown\n\n- b\n    - c", generateSequence { 1 }, "Four spaces")
        assertSameAsWhole("$markdown\n\n- b\n  - c\n    - d", generateSequence { 1 }, "Two spaces")
    }

    @Test
    fun `a link that is not closed yet does not say how lists are indented`() {
        for (line in listOf("   [- c", "    [- x](y", "   [1. Setup](https://exa", "    ![- c"))
            assertSameAsWhole("t\n  x\n\npara\n\nb\n$line) d]\n\nEnd", generateSequence { 1 }, line)
    }

    @Test
    fun `a block below a list or a quote or code ends the part above it`() {
        val sections = listOf("## A\n- one\n- two", "## B\n1. one\n2. two", "Run:\n```\nrun\n```", "**C**\n> quote", "| a |\n|---|\n| b |", "D\n- a\n\n  b")
        val markdown = (sections + sections).joinToString("\n\n") + "\n\nEnd"
        val reader = MarkdownStreamReader()

        val before = reader.read(markdown, isFinished = false).document.blocks
        val after = reader.read("$markdown.", isFinished = false).document.blocks

        for (index in 0 until before.lastIndex) assertSame(before[index], after[index])
        assertSameAsWhole(markdown, generateSequence { 1 }, "Sections")
        for (start in listOf("> ", "> [!NOTE]\n> ", "- ", ""))
            assertSameAsWhole("```\na\n```\n\n$start```\nb", generateSequence { 1 }, "Code below code in '$start'")
        assertSameAsWhole("```\na\n```\n\n>\n```\nb", generateSequence { 1 }, "Code below an empty quote")
    }

    @Test
    fun `another text replaces the one before`() {
        val reader = MarkdownStreamReader()
        reader.read("# A\n\n[a]: b\n\nText\n\nMore", isFinished = false)

        assertEquals(RichTextDocument.fromMarkdown("B [a]"), reader.read("B [a]", isFinished = true).document)
        assertEquals(RichTextDocument.empty(), reader.read("", isFinished = true).document)
    }

    @Test
    fun `links past the limit of repeated addresses are the same as in the whole text`() {
        val address = "https://example.com/" + "a".repeat(30_000)
        val markdown = "[a]: $address\n\n" + (1..8).joinToString("\n\n") { "Link [$it][a]" }
        val reader = MarkdownStreamReader()
        var length = 0
        while (length < markdown.length) {
            length = minOf(length + 5_000, markdown.length)
            val shown = reader.read(markdown.substring(0, length), isFinished = false).document
            assertTrue(shown.blocks.sumOf { block -> block.spans.sumOf { (it as? RichTextSpanMark.Link)?.url?.length ?: 0 } } <= 100_000)
        }
        assertEquals(RichTextDocument.fromMarkdown(markdown).lines(), reader.read(markdown, isFinished = true).document.lines())
    }

    @Test
    fun `an address behind its links counts for the limit once for each of them`() {
        val markdown = "See [a][x].\n\nMore [b][x].\n\n[x]: https://example.com/" + "a".repeat(60_000)
        val reader = MarkdownStreamReader()
        for (length in listOf(20, 40, 5_000, markdown.length)) reader.read(markdown.substring(0, length), isFinished = false)

        assertEquals(RichTextDocument.fromMarkdown(markdown).lines(), reader.read(markdown, isFinished = true).document.lines())
    }

    internal companion object {
        val answer = """
            |## Sorting, *explained* [1]
            |
            |`sortedBy` returns a **new list** and *keeps* the order, see [the docs](https://example.com/a_b "Title").
            |It costs ${'$'}5 and ${'$'}10, or ${'$'}x^2_1${'$'} and \(a_1 * b\).
            |
            |1. First
            |  - Nested **deep**
            |
            |    ```kotlin
            |    val a = 1
            |
            |    val b = 2
            |    ```
            |2. Second
            |
            |> [!NOTE]
            |> Read ![chart](https://example.com/a.png) this
            |
            || a | **b** |
            ||---|:-:|
            || 1 | `x` |
            || 2 | ~~y~~ |
            |
            |${"$$"}
            |\frac{a}{b}
            |${"$$"}
            |
            |- [x] Done
            |- [ ] Not [done][2]
            |
            |```
            |code **a**
            |
            |# b
            |```
            |
            |Title
            |---
            |
            |a<br>b <u>c</u> https://example.com
            |
            |---
            |
            |[1]: https://example.com/1
            |[2]: https://example.com/2
            |
            |End
        """.trimMargin()

        val randomLines = listOf(
            "", "", "", "", "", "Some text", "more *text", "**bold** text", "**open", "a [link][x] b", "[y] and [x]", "![i][y]",
            "[x]: https://x.com", "[y]: <https://y.com> \"T\"", "[x]: https://other.com", "[^1]: note", "# Heading", "Title", "===", "---", "-", "***",
            "- item", "  - two", "    - four", "  two spaces", "    four spaces", "1. one", "   three", "2) two", "7. seven", "* star", "+ plus",
            "- [ ] task", "- [x](y) no task", "- ```", "  ```", "```", "```kotlin", "~~~", "````", "> quote", "> - in quote", "> > deep", "> [!TIP]", ">",
            "$$", "$$ x", "x $$", "\\[", "a \\]", "\\(x\\)", "| a | b |", "|---|---|", "| 1 | 2 |", "<br>", "<br>text [x]", "<div>", "</div>", "<b>x</b>",
            "<!-- c", "-->", "<ol><li>a</li></ol>", "<blockquote>q</blockquote>", "<pre>", "</pre>", "\ttab", "   ", "&amp; \\*", "text  ", "`code", "a ` b",
            "  see [x] there", "[foo", "bar]: https://b.com", "[foo bar]", "    - see [y]",
            "   [- a", "   [1. a](b", "[2. b](c)", "[# d", "Run:", "**Bold**", "**Bold** start", "3. three",
        )
    }
}
