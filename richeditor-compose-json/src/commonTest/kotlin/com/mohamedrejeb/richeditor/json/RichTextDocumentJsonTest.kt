package com.mohamedrejeb.richeditor.json

import androidx.compose.ui.text.SpanStyle
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextBlock
import com.mohamedrejeb.richeditor.document.RichTextDocument
import com.mohamedrejeb.richeditor.document.RichTextSpanMark
import com.mohamedrejeb.richeditor.document.fromMarkdown
import com.mohamedrejeb.richeditor.model.RichSpanStyle
import com.mohamedrejeb.richeditor.model.RichSpanStyleRegistry
import com.mohamedrejeb.richeditor.model.RichTextConfig
import com.mohamedrejeb.richeditor.model.richSpanStyleDescriptor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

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

    private data class NoteStyle(val id: String) : RichSpanStyle {
        override fun getSpanStyle(config: RichTextConfig): SpanStyle = SpanStyle()
    }
}
