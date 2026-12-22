package com.mohamedrejeb.richeditor.json

import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextBlock
import com.mohamedrejeb.richeditor.document.RichTextBlockType
import com.mohamedrejeb.richeditor.document.RichTextDocument
import com.mohamedrejeb.richeditor.document.RichTextSpanMark
import com.mohamedrejeb.richeditor.document.RichTextTable
import com.mohamedrejeb.richeditor.document.RichTextTableCell
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

@OptIn(ExperimentalRichTextApi::class)
class JsonNestingTest {

    private fun arrays(depth: Int) = "[".repeat(depth) + "]".repeat(depth)
    private fun objects(depth: Int) = "{\"a\":".repeat(depth) + "1" + "}".repeat(depth)

    private fun places(value: String) = listOf(
        """{"v":3,"blocks":[{"type":"poll","text":"a","n":$value}]}""",
        """{"v":1,"blocks":[{"type":"paragraph","text":"a","spans":[{"k":"x","r":[0,0],"n":$value}]}]}""",
        """{"v":1,"blocks":[{"type":"paragraph","text":"a","n":$value}]}""",
        """{"v":1,"n":$value,"blocks":[]}""",
    )

    @Test
    fun `deeply nested JSON is malformed and does not overflow the stack`() {
        for (depth in listOf(120, 1_000, 200_000))
            (places(arrays(depth)) + places(objects(depth)) + arrays(depth) + "[".repeat(depth + 1)).forEach { json ->
                assertFailsWith<MalformedRichTextJsonException>(json.take(60)) { codecDecode(json) }
            }
    }

    @Test
    fun `unknown content as deep as it can be is written and read again`() {
        // The block or mark itself is one level.
        (places(arrays(99)) + places(objects(99))).forEach { json ->
            val document = codecDecode(json)
            assertEquals(document, codecDecode(codecEncode(document)))
        }
        places(arrays(100)).take(2).forEach { json ->
            assertFailsWith<MalformedRichTextJsonException> { codecDecode(json) }
        }
    }

    @Test
    fun `a document is read up to its limit`() {
        // The document itself is one level.
        fun document(depth: Int) = """{"v":1,"n":${arrays(depth - 1)},"blocks":[]}"""
        assertEquals(RichTextDocument.empty(), codecDecode(document(120)))
        assertFailsWith<MalformedRichTextJsonException> { codecDecode(document(121)) }
    }

    @Test
    fun `an unknown mark in a table is read again`() {
        val mark = RichTextSpanMark.Unknown(range = 0..0, kind = "x", rawJson = """{"n":${arrays(99)}}""")
        val table = RichTextTable(header = listOf(RichTextTableCell("a", listOf(mark))), rows = emptyList())
        val json = codecEncode(RichTextDocument(listOf(RichTextBlock(type = RichTextBlockType.Table(table)))))
        assertEquals(json, codecEncode(codecDecode(json)))
        assertTrue(arrays(99) in json)
    }

    @Test
    fun `brackets in text are not levels`() {
        val text = "[{\\\"[".repeat(500)
        val document = RichTextDocument(listOf(RichTextBlock(text)))
        assertEquals(document, codecDecode(codecEncode(document)))
    }

    @Test
    fun `raw JSON of an app that is too deep leaves the block and the mark`() {
        val raw = """{"n":${arrays(200_000)}}"""
        val document = RichTextDocument(
            listOf(
                RichTextBlock(text = "a", type = RichTextBlockType.Unknown("poll", raw)),
                RichTextBlock(text = "b", spans = listOf(RichTextSpanMark.Unknown(range = 0..0, kind = "x", rawJson = raw))),
            ),
        )
        assertEquals(
            """{"v":3,"blocks":[{"id":"b0","type":"poll","text":"a"},{"id":"b1","type":"paragraph","text":"b","spans":[{"k":"x","r":[0,0]}]}]}""",
            codecEncode(document),
        )
    }
}
