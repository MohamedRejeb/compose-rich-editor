package com.mohamedrejeb.richeditor.json

import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextDocument
import com.mohamedrejeb.richeditor.document.fromMarkdown
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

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
}
