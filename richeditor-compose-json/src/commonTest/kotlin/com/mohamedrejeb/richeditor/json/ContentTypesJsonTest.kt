package com.mohamedrejeb.richeditor.json

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.style.TextAlign
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextAlert
import com.mohamedrejeb.richeditor.document.RichTextBlock
import com.mohamedrejeb.richeditor.document.RichTextBlockType
import com.mohamedrejeb.richeditor.document.RichTextDocument
import com.mohamedrejeb.richeditor.document.RichTextQuote
import com.mohamedrejeb.richeditor.document.RichTextSpanMark
import com.mohamedrejeb.richeditor.document.RichTextTable
import com.mohamedrejeb.richeditor.document.RichTextTableCell
import com.mohamedrejeb.richeditor.model.RichTextState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

@OptIn(ExperimentalRichTextApi::class)
class ContentTypesJsonTest {

    private fun assertJson(blockJson: String, block: RichTextBlock) {
        val json = """{"v":3,"blocks":[{"id":"b0",$blockJson}]}"""
        val document = RichTextDocument(listOf(block))

        assertEquals(json, codecEncode(document))
        assertEquals(document, codecDecode(json))
    }

    private fun assertMalformed(blockJson: String) {
        assertFailsWith<MalformedRichTextJsonException>(blockJson) {
            codecDecode("""{"v":3,"blocks":[$blockJson]}""")
        }
    }

    @Test
    fun `a quote`() {
        assertJson(""""type":"paragraph","quote":{},"text":"a","spans":[]""", RichTextBlock("a", quote = RichTextQuote()))
        assertJson(
            """"type":"heading","level":2,"quote":{"depth":2,"alert":"note","start":true},"text":"a","spans":[]""",
            RichTextBlock(
                text = "a",
                headingLevel = 2,
                quote = RichTextQuote(depth = 2, alert = RichTextAlert.Note, isQuoteStart = true),
            ),
        )
    }

    @Test
    fun `a task`() {
        assertJson(
            """"type":"list-item","ordered":true,"indent":1,"checked":false,"text":"a","spans":[]""",
            RichTextBlock("a", RichTextBlockType.ListItem(ordered = true, indent = 1, checked = false)),
        )
    }

    @Test
    fun `a block inside a list item`() {
        assertJson(
            """"type":"code-block","listDepth":1,"text":"a","spans":[]""",
            RichTextBlock("a", RichTextBlockType.CodeBlock(), listDepth = 1),
        )
    }

    @Test
    fun `a divider and a formula`() {
        assertJson(""""type":"divider"""", RichTextBlock(type = RichTextBlockType.Divider))
        assertJson(""""type":"math","latex":"\\frac{a}{b}"""", RichTextBlock(type = RichTextBlockType.Math("\\frac{a}{b}")))
        assertJson(
            """"type":"paragraph","text":"x","spans":[{"k":"math","r":[0,0]}]""",
            RichTextBlock("x", spans = listOf(RichTextSpanMark.Math(0..0))),
        )
    }

    @Test
    fun `the editor keeps a divider`() {
        val json = RichTextState().setHtml("<p>a</p><hr><blockquote><hr></blockquote>").toJson()
        assertEquals("<p>a</p><hr><blockquote><hr></blockquote>", RichTextState().setJson(json).toHtml())
    }

    @Test
    fun `a table`() {
        val table = RichTextTable(
            header = listOf(RichTextTableCell("a"), RichTextTableCell("b")),
            rows = listOf(listOf(RichTextTableCell("1", listOf(RichTextSpanMark.Bold(0..0))), RichTextTableCell(""))),
            columnAlignments = listOf(TextAlign.Unspecified, TextAlign.End),
        )
        assertJson(
            """"type":"table","columnAligns":[null,"end"],""" +
                """"header":[{"text":"a","spans":[]},{"text":"b","spans":[]}],""" +
                """"rows":[[{"text":"1","spans":[{"k":"bold","r":[0,0]}]},{"text":"","spans":[]}]]""",
            RichTextBlock(type = RichTextBlockType.Table(table)),
        )
    }

    @Test
    fun `an unknown block type is kept as it was read`() {
        assertJson(
            """"type":"poll","text":"Lunch?","options":["a",{"n":1}]""",
            RichTextBlock(
                text = "Lunch?",
                type = RichTextBlockType.Unknown("poll", """{"type":"poll","text":"Lunch?","options":["a",{"n":1}]}"""),
            ),
        )
    }

    @Test
    fun `the place of an unknown block is read when it makes sense`() {
        fun block(fields: String) = codecDecode("""{"v":3,"blocks":[{"type":"poll",$fields}]}""").blocks.single()

        val placed = block(""""quote":{"depth":2},"listDepth":1""")
        assertEquals(RichTextQuote(depth = 2), placed.quote)
        assertEquals(1, placed.listDepth)

        val odd = block(""""quote":{"depth":0},"listDepth":-1""")
        assertEquals(null, odd.quote)
        assertEquals(0, odd.listDepth)
    }

    @Test
    fun `an unknown block is the same after saving whatever the order of its fields`() {
        val document = codecDecode("""{"v":3,"blocks":[{"id":"b0","text":"a","type":"poll"}]}""")

        assertEquals(document, codecDecode(codecEncode(document)))
    }

    @Test
    fun `an unknown block whose raw json is not an object keeps its type and text`() {
        val block = RichTextBlock(text = "t", type = RichTextBlockType.Unknown("poll", "nonsense"))

        assertEquals(
            """{"v":3,"blocks":[{"id":"b0","type":"poll","text":"t"}]}""",
            codecEncode(RichTextDocument(listOf(block))),
        )
    }

    @Test
    fun `an unknown block in the editor is written as it was read`() {
        val json = """{"v":3,"blocks":[{"id":"b0","type":"paragraph","text":"a","spans":[]},""" +
            """{"id":"b1","type":"poll","quote":{"depth":2,"by":"me"},"text":"Lunch?","votes":[1,{"n":2}]},""" +
            """{"id":"b2","type":"video","url":"u","quote":7,"listDepth":-1}]}"""

        assertEquals(json, RichTextState().setJson(json).toJson())
    }

    @Test
    fun `an unknown block is written in the place it has now`() {
        val state = RichTextState().setJson("""{"v":3,"blocks":[{"type":"poll","text":"t","quote":{"depth":2},"n":1}]}""")

        state.selection = TextRange(0)
        state.removeQuote()
        assertEquals("""{"v":3,"blocks":[{"id":"b0","type":"poll","text":"t","n":1}]}""", state.toJson())
        state.addQuote()
        assertEquals("""{"v":3,"blocks":[{"id":"b0","type":"poll","text":"t","n":1,"quote":{}}]}""", state.toJson())
    }

    @Test
    fun `an unknown block type in an older document is still malformed`() {
        assertFailsWith<MalformedRichTextJsonException> {
            codecDecode("""{"v":2,"blocks":[{"type":"poll","text":"","spans":[]}]}""")
        }
        assertFailsWith<MalformedRichTextJsonException> {
            codecDecode("""{"v":2,"blocks":[{"type":"divider"}]}""")
        }
    }

    @Test
    fun `an older document is read without the fields of version 3`() {
        val document = codecDecode(
            """{"v":1,"blocks":[{"type":"list-item","ordered":false,"checked":"x","quote":1,"listDepth":2,"text":"a"}]}""",
        )

        assertEquals(RichTextDocument(listOf(RichTextBlock("a", RichTextBlockType.ListItem(ordered = false)))), document)
    }

    @Test
    fun `a custom mark named math from an older version is kept`() {
        val json = """{"v":1,"blocks":[{"id":"b0","type":"paragraph","text":"x","spans":[{"k":"math","r":[0,0],"attrs":{"display":"true"}}]}]}"""
        val document = codecDecode(json)

        assertEquals("math", (document.blocks.single().spans.single() as RichTextSpanMark.Unknown).kind)
        assertEquals(json, codecEncode(document))
    }

    @Test
    fun `a table that would grow far beyond its JSON is malformed`() {
        val header = List(1_000) { """{"text":""}""" }.joinToString(",")
        val rows = List(11) { "[]" }.joinToString(",")

        assertMalformed("""{"type":"table","header":[$header],"rows":[$rows]}""")
    }

    @Test
    fun `invalid content is malformed`() {
        assertMalformed("""{"type":"paragraph","quote":{"depth":0},"text":""}""")
        assertMalformed("""{"type":"paragraph","quote":true,"text":""}""")
        assertMalformed("""{"type":"paragraph","quote":{"alert":" "},"text":""}""")
        assertMalformed("""{"type":"paragraph","listDepth":"deep","text":""}""")
        assertMalformed("""{"type":"list-item","ordered":false,"checked":"maybe","text":""}""")
        assertMalformed("""{"type":"list-item","ordered":false,"listDepth":1,"text":""}""")
        assertMalformed("""{"type":"math"}""")
        assertMalformed("""{"type":"poll","n":1e999}""")
        assertMalformed("""{"type":"paragraph","text":"a","spans":[{"k":"app:x","r":[0,0],"n":1e999}]}""")
        assertMalformed("""{"type":"table","header":[],"rows":[]}""")
        assertMalformed("""{"type":"table","rows":[]}""")
        assertMalformed("""{"type":"table","header":[{"text":"a"}]}""")
        assertMalformed("""{"type":"table","header":["a"],"rows":[]}""")
        assertMalformed("""{"type":"table","header":[{"text":"a"}],"rows":[],"columnAligns":["middle"]}""")
        assertMalformed("""{"type":"table","header":[{"text":"a","spans":[{"k":"bold","r":[0,3]}]}],"rows":[]}""")
    }

    @Test
    fun `the editor keeps tasks`() {
        val json = """{"v":3,"blocks":[""" +
            """{"id":"b0","type":"list-item","ordered":false,"indent":0,"checked":true,"text":"a","spans":[]},""" +
            """{"id":"b1","type":"list-item","ordered":true,"indent":1,"start":4,"checked":false,"text":"b","spans":[]}]}"""

        val state = RichTextState().setJson(json)

        assertEquals(codecDecode(json), state.toRichTextDocument())
        assertEquals(json, state.toJson())
    }

    @Test
    fun `the editor loads the text of the new content`() {
        val state = RichTextState().setJson(
            """{"v":3,"blocks":[{"type":"poll","text":"Lunch?"},{"type":"math","latex":"x"}]}""",
        )

        assertEquals("Lunch?\n$$\nx\n$$", state.toText())
    }
}
