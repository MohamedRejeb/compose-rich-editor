package com.mohamedrejeb.richeditor.json

import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextBlock
import com.mohamedrejeb.richeditor.document.RichTextBlockType
import com.mohamedrejeb.richeditor.document.RichTextDocument
import com.mohamedrejeb.richeditor.document.RichTextQuote
import com.mohamedrejeb.richeditor.document.RichTextSpanMark
import com.mohamedrejeb.richeditor.model.RichTextState
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

@OptIn(ExperimentalRichTextApi::class)
class CodeBlockJsonTest {

    private val document = RichTextDocument(
        blocks = listOf(
            RichTextBlock(text = "val a", type = RichTextBlockType.CodeBlock("kotlin", isBlockStart = true)),
            RichTextBlock(text = "", type = RichTextBlockType.CodeBlock("kotlin", isBlockStart = false)),
            RichTextBlock(text = "c", type = RichTextBlockType.CodeBlock(null, isBlockStart = true)),
            RichTextBlock(text = "d", type = RichTextBlockType.CodeBlock(null, isBlockStart = false)),
        ),
    )

    @Test
    fun `language and blockStart are written and left out when unset`() {
        assertEquals(
            """{"v":2,"blocks":[""" +
                """{"id":"b0","type":"code-block","language":"kotlin","blockStart":true,"text":"val a\n","spans":[]},""" +
                """{"id":"b1","type":"code-block","blockStart":true,"text":"c\nd","spans":[]}]}""",
            codecEncode(document),
        )
    }

    @Test
    fun `a document without a code block is still written as version 1`() {
        val plain = RichTextDocument(blocks = listOf(RichTextBlock(text = "a")))

        assertEquals("""{"v":1,""", codecEncode(plain).take(7))
    }

    @Test
    fun `a version 1 document with a code block is still read`() {
        val decoded = codecDecode("""{"v":1,"blocks":[{"id":"b0","type":"code-block","text":"a","spans":[]}]}""")

        assertEquals(RichTextBlockType.CodeBlock(null, isBlockStart = false), decoded.blocks.single().type)
    }

    @Test
    fun `code blocks survive a json round trip`() {
        assertEquals(document.blocks, codecDecode(codecEncode(document)).blocks)
    }

    @Test
    fun `a language that is not a string is malformed`() {
        assertFailsWith<MalformedRichTextJsonException> {
            codecDecode("""{"v":1,"blocks":[{"id":"b0","type":"code-block","language":5,"text":"a","spans":[]}]}""")
        }
    }

    @Test
    fun `a code block survives a state json round trip`() {
        val html = "<p>Before</p><pre><code class=\"language-kotlin\">val a\n\n  val b</code></pre>" +
            "<pre><code>c</code></pre><p>After</p>"
        val state = RichTextState().apply { setHtml(html) }

        val json = state.toJson()
        val reloaded = RichTextState().setJson(json)

        assertEquals(html, reloaded.toHtml())
        assertEquals(json, reloaded.toJson())
    }

    /** What 1.x wrote, and what is written now for the same block. */
    @Test
    fun `one object for each line and one for the block read the same`() {
        val lines = """{"v":2,"blocks":[{"id":"b0","type":"code-block","text":"a b","spans":[{"k":"bold","r":[2,2]}]},{"id":"b1","type":"code-block","text":"c","spans":[{"k":"bold","r":[0,0]}]}]}"""
        val block = """{"v":2,"blocks":[{"id":"b0","type":"code-block","text":"a b\nc","spans":[{"k":"bold","r":[2,4]}]}]}"""
        assertEquals(codecDecode(lines).blocks, codecDecode(block).blocks)
    }

    @Test
    fun `a quote that starts with a code block starts once`() {
        val json = """{"v":3,"blocks":[""" +
            """{"id":"b0","type":"paragraph","quote":{"start":true},"text":"x","spans":[]},""" +
            """{"id":"b1","type":"code-block","quote":{"start":true},"text":"a\nb","spans":[]}]}"""
        val blocks = codecDecode(json).blocks

        assertEquals(listOf("x", "a", "b"), blocks.map { it.text })
        assertEquals(listOf(true, true, false), blocks.map { it.quote?.isQuoteStart })
        assertEquals(json, codecEncode(RichTextDocument(blocks)))
    }

    @Test
    fun `lines that differ in more than their text stay apart`() {
        val json = """{"v":2,"blocks":[""" +
            """{"id":"b0","type":"code-block","language":"kotlin","text":"a\nb","spans":[]},""" +
            """{"id":"b1","type":"code-block","language":"java","text":"c","spans":[]},""" +
            """{"id":"b2","type":"code-block","language":"java","align":"center","text":"d","spans":[]}]}"""

        assertEquals(json, codecEncode(codecDecode(json)))
    }

    @Test
    fun `a mark out of the bounds of a block with several lines is malformed`() {
        listOf("[0,3]", "[-1,1]", "[2,1]", "[0]", "5").forEach { range ->
            assertFailsWith<MalformedRichTextJsonException>(range) {
                codecDecode("""{"v":2,"blocks":[{"id":"b0","type":"code-block","text":"a\nb","spans":[{"k":"bold","r":$range}]}]}""")
            }
        }
    }

    @Test
    fun `random code blocks with marks and quotes survive a round trip`() {
        repeat(300) { seed ->
            val random = Random(seed)
            val blocks = List(1 + random.nextInt(8)) {
                val text = "ab c".take(random.nextInt(5))
                val spans = if (text.isEmpty() || random.nextBoolean()) emptyList() else {
                    val first = random.nextInt(text.length)
                    listOf(RichTextSpanMark.Bold(first..random.nextInt(first, text.length)))
                }
                val type = if (random.nextInt(5) == 0) RichTextBlockType.Paragraph else RichTextBlockType.CodeBlock(
                    language = if (random.nextInt(4) == 0) "kotlin" else null,
                    isBlockStart = random.nextInt(4) == 0,
                )
                val quote = if (random.nextInt(3) == 0) RichTextQuote(isQuoteStart = random.nextInt(3) == 0) else null
                RichTextBlock(text = text, type = type, spans = spans, quote = quote)
            }

            assertEquals(blocks, codecDecode(codecEncode(RichTextDocument(blocks))).blocks, "seed $seed")
        }
    }
}
