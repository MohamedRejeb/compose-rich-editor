package com.mohamedrejeb.richeditor.document

import com.mohamedrejeb.richeditor.model.RichTextState
import kotlin.test.Test
import kotlin.test.assertEquals

class Issue885MarkMarkerDocumentTest {

    private fun docOf(html: String): RichTextDocument =
        RichTextDocumentEncoder.encode(RichTextState().apply { setHtml(html) })

    // V10: colored mark is a Highlight with its own color and no Custom mark leaks.
    @Test
    fun `colored mark encodes as highlight with its color and no custom mark`() {
        val block = docOf("<p><mark style=\"background-color:#bbf7d0\">x</mark></p>").blocks.single()
        assertEquals(
            listOf(RichTextSpanMark.Highlight(range = 0..0, argb = 0xFFBBF7D0)),
            block.spans,
        )
    }
}
