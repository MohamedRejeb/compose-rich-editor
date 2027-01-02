package com.mohamedrejeb.richeditor.parser.html

import androidx.compose.ui.text.style.TextAlign
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichTextState
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * A block takes its paragraph style from the blocks it is in, never from the one before it (#989).
 */
@OptIn(ExperimentalRichTextApi::class)
class HtmlParagraphStyleInheritanceTest {

    private fun alignments(html: String): List<Pair<String, TextAlign>> =
        RichTextState().setHtml(html).richParagraphList.map { paragraph ->
            paragraph.children.joinToString("") { it.text } to paragraph.paragraphStyle.textAlign
        }

    @Test
    fun testAlignmentDoesNotLeakIntoTheNextParagraphs() {
        val html = "<p style=\"text-align: center;\">A</p><p>B</p><p>C</p>"

        assertEquals(html, RichTextState().setHtml(html).toHtml())
    }

    @Test
    fun testLineHeightDoesNotLeakIntoTheNextParagraph() {
        val paragraphs = RichTextState().setHtml("<p style=\"line-height: 2em\">A</p><p>B</p>").richParagraphList

        assertEquals(RichTextState().setHtml("<p>B</p>").richParagraphList.single().paragraphStyle, paragraphs[1].paragraphStyle)
    }

    @Test
    fun testAlignmentDoesNotLeakIntoHeadingsAndListItems() {
        assertEquals(
            listOf("A" to TextAlign.Center, "B" to TextAlign.Unspecified),
            alignments("<p style=\"text-align: center\">A</p><h2>B</h2>"),
        )
        assertEquals(
            listOf("A" to TextAlign.Center, "B" to TextAlign.Unspecified, "C" to TextAlign.Unspecified),
            alignments("<p style=\"text-align: center\">A</p><ul><li>B</li><li>C</li></ul>"),
        )
    }

    @Test
    fun testAlignmentDoesNotLeakOutOfAClosedContainer() {
        assertEquals(
            listOf("A" to TextAlign.Center, "B" to TextAlign.Unspecified),
            alignments("<div style=\"text-align: center\"><p>A</p></div><p>B</p>"),
        )
    }

    @Test
    fun testAlignmentDoesNotLeakThroughALineBreak() {
        assertEquals(
            TextAlign.Unspecified,
            alignments("<p style=\"text-align: center\">A<br></p><p>B</p>").last().second,
        )
    }

    @Test
    fun testEveryBlockInAContainerTakesItsAlignment() {
        assertEquals(
            listOf("A" to TextAlign.Center, "B" to TextAlign.Center),
            alignments("<div style=\"text-align: center\"><p>A</p><p>B</p></div>"),
        )
        assertEquals(
            listOf("A" to TextAlign.Center, "B" to TextAlign.Center),
            alignments("<div style=\"text-align: center\">A<p>B</p></div>"),
        )
        assertEquals(
            listOf("A" to TextAlign.Right, "B" to TextAlign.Center),
            alignments("<div style=\"text-align: center\"><p style=\"text-align: right\">A</p><p>B</p></div>"),
        )
    }

    /** Text with no block of its own is an implicit paragraph break, which carries the style on purpose. */
    @Test
    fun testTextWithoutABlockKeepsTheAlignment() {
        assertEquals(
            listOf("A" to TextAlign.Center, "B" to TextAlign.Center),
            alignments("<p style=\"text-align: center\">A</p>B"),
        )
    }
}
