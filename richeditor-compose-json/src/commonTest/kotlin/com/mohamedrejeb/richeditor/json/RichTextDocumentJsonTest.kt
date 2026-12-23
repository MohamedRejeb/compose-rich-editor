package com.mohamedrejeb.richeditor.json

import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextBlock
import com.mohamedrejeb.richeditor.document.RichTextDocument
import com.mohamedrejeb.richeditor.document.RichTextSpanMark
import com.mohamedrejeb.richeditor.document.fromMarkdown
import com.mohamedrejeb.richeditor.model.RichSpanStyle
import com.mohamedrejeb.richeditor.model.RichSpanStyleRegistry
import com.mohamedrejeb.richeditor.model.RichTextConfig
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.model.richSpanStyleDescriptor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

@OptIn(ExperimentalRichTextApi::class)
class RichTextDocumentJsonTest {

    @Test
    fun `a document keeps what the editor has no form for`() {
        val document = RichTextDocument.fromMarkdown("| a | \$x\$ |\n|---|---|\n\n> b\n\n- [x] c\n\n---")

        assertEquals(document, RichTextDocument.fromJson(document.toJson()))
    }

    @Test
    fun `JSON that is not a document throws`() {
        assertFailsWith<MalformedRichTextJsonException> { RichTextDocument.fromJson("[]") }
        assertFailsWith<UnsupportedRichTextJsonVersionException> { RichTextDocument.fromJson("{\"v\":1000,\"blocks\":[]}") }
    }

    @Test
    fun `a registered style is read and written and without one it is kept as unknown`() {
        val registry = RichSpanStyleRegistry()
        registry.register(
            richSpanStyleDescriptor<NoteStyle>(kind = "note", encode = { mapOf("id" to it.id) }, decode = { NoteStyle(it["id"].orEmpty()) }),
        )
        val document = RichTextDocument(listOf(RichTextBlock("a", spans = listOf(RichTextSpanMark.Custom(0..0, NoteStyle("7"))))))
        val json = document.toJson(registry)

        assertEquals(document, RichTextDocument.fromJson(json, registry))
        val unknown = RichTextDocument.fromJson(json)
        assertIs<RichTextSpanMark.Unknown>(unknown.blocks.single().spans.single())
        assertEquals(document, RichTextDocument.fromJson(unknown.toJson(), registry))
        assertEquals(emptyList(), RichTextDocument.fromJson(document.toJson()).blocks.single().spans)
    }

    @Test
    fun `a document with a size too large for a TextUnit loads and is written without it`() {
        val size = """{"value":1e39,"unit":"sp"}"""
        listOf(
            """"spans":[{"k":"font-size","r":[0,0],"value":1e39,"unit":"sp"}]""",
            """"spans":[{"k":"letter-spacing","r":[0,0],"value":-1e39,"unit":"em"}]""",
            """"spans":[{"k":"image","r":[0,0],"url":"u","width":$size}]""",
            """"spans":[{"k":"image","r":[0,0],"url":"u","height":$size}]""",
            """"lineHeight":$size""",
            """"textIndent":{"firstLine":$size}""",
            """"textIndent":{"restLine":$size}""",
        ).forEach { field ->
            val json = """{"v":1,"blocks":[{"type":"paragraph","text":"ab",$field}]}"""
            val written = RichTextDocument.fromJson(json).toJson()
            assertFalse("value" in written, written)
            assertEquals("ab", RichTextDocument.fromJson(written).blocks.single().text)
            // An image stands in for its character in the editor.
            assertTrue(RichTextState().also { it.setJson(json) }.toText().endsWith("b"), field)
        }
    }

    @Test
    fun `numbers that JSON cannot hold are left out`() {
        val infinite = Float.POSITIVE_INFINITY.sp
        val marks = listOf(
            RichTextSpanMark.FontSize(0..0, TextUnit.Unspecified),
            RichTextSpanMark.FontSize(0..0, infinite),
            RichTextSpanMark.LetterSpacing(0..0, infinite),
            RichTextSpanMark.FontWeight(0..0, 0),
            RichTextSpanMark.FontWeight(0..0, 1001),
            RichTextSpanMark.BaselineShift(0..0, Float.NaN),
            RichTextSpanMark.Shadow(0..0, argb = 0, offsetX = 0f, offsetY = Float.NEGATIVE_INFINITY, blurRadius = 0f),
        )
        val image = RichTextSpanMark.Image(0..0, url = "u", width = infinite, height = 2.sp, description = null)
        val unknown = RichTextSpanMark.Unknown(0..0, kind = "x", rawJson = """{"n":1e999}""")
        val document = RichTextDocument(
            listOf(
                RichTextBlock("a", spans = marks + image + unknown, lineHeight = infinite, textIndent = TextIndent(infinite, 1.sp)),
            ),
        )

        assertEquals(
            RichTextBlock(
                "a",
                spans = listOf(image.copy(width = TextUnit.Unspecified), unknown.copy(rawJson = """{"k":"x","r":[0,0]}""")),
                textIndent = TextIndent(TextUnit.Unspecified, 1.sp),
            ),
            RichTextDocument.fromJson(document.toJson()).blocks.single(),
        )
    }

    @Test
    fun `the largest and smallest numbers that JSON can hold are kept`() {
        val largest = Float.MAX_VALUE
        val marks = listOf(
            RichTextSpanMark.FontSize(0..0, largest.sp),
            RichTextSpanMark.LetterSpacing(0..0, -largest.sp),
            RichTextSpanMark.FontWeight(0..0, 1),
            RichTextSpanMark.FontWeight(0..0, 1000),
            RichTextSpanMark.BaselineShift(0..0, largest),
            RichTextSpanMark.Shadow(0..0, argb = 0, offsetX = largest, offsetY = -largest, blurRadius = largest),
            RichTextSpanMark.Image(0..0, url = "u", width = largest.sp, height = largest.sp, description = null),
        )
        val document = RichTextDocument(
            listOf(RichTextBlock("a", spans = marks, lineHeight = largest.sp, textIndent = TextIndent(largest.sp, -largest.sp))),
        )

        assertEquals(document, RichTextDocument.fromJson(document.toJson()))
    }

    private data class NoteStyle(val id: String) : RichSpanStyle {
        override fun getSpanStyle(config: RichTextConfig): SpanStyle = SpanStyle()
    }
}
