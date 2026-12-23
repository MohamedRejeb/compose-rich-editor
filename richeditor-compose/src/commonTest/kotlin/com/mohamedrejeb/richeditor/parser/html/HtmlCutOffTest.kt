package com.mohamedrejeb.richeditor.parser.html

import com.mohamedrejeb.richeditor.model.RichTextState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** HTML that ends anywhere loads, as it does in an answer that is still being written. */
class HtmlCutOffTest {

    @Test
    fun `HTML that is cut off at any place loads`() {
        val html = "<p>a &amp; b &#38; <b class=\"x\" id='y' z=w>c</b \n x y=\"q\"><!-- c --><br/><ul><li>i</li ></ul></ b></1>" +
            "<script>x</script ><title>t</title ><style>q</style><textarea>r</textarea><![CDATA[x]]><?pi?><!DOCTYPE html></p >"
        for (before in listOf("", "<div>\n", "a", "a</ b ", "<!-- c\n--", "<script>a", "<title>", "<style>x</")) {
            for (end in 0..html.length) RichTextState().setHtml(before + html.substring(0, end))
        }
    }

    @Test
    fun `what follows a cut off closing tag is left out`() {
        for (end in listOf("</b </i", "</b </", "</b</i ", "</b more words", "</ </b ", "</ b ", "</ \nb x"))
            assertEquals("a", RichTextState().setHtml("a$end").annotatedString.text.trim().removeSuffix("</").trim(), end)
    }

    @Test
    fun `the text in front of a cut off closing tag is kept`() {
        val state = RichTextState().setHtml("<p>a <b>bold</b ")

        assertEquals("a bold", state.annotatedString.text.trim())
        assertTrue(state.toHtml().contains("<b>bold</b>"))
    }
}
