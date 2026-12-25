package com.mohamedrejeb.richeditor.model

import androidx.compose.ui.text.TextRange
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Issue 856: a numbered item created below a bullet of the same level continued the count of the
 * numbered item above the bullet (`2.`), while `toHtml()` wrote a second list that loads as `1.`.
 *
 * Cause: turning a paragraph into a numbered item looked back over every bullet for a number to
 * continue. Every renumbering pass and every exporter ends a numbered run at a bullet of the same
 * level, so nothing else could derive that number again.
 *
 * Fix: the look back stops at a bullet of the same level too. Bullets nested deeper are still
 * skipped, since they belong to the item above them.
 */
class Issue856OrderedNumberAfterBulletTest {

    private fun RichTextState.toggleOrderedListOn(content: String) {
        selection = TextRange(annotatedString.text.indexOf(content) + 1)
        toggleOrderedList()
    }

    @Test
    fun `a numbered item after a bullet of the same level starts at 1`() {
        val state = RichTextState().apply {
            setHtml("<ol><li>First</li></ol><ul><li>Bullet</li><li>Second</li></ul>")
        }

        state.toggleOrderedListOn("Second")

        assertEquals("1. First • Bullet 1. Second", state.annotatedString.text)
    }

    @Test
    fun `the editor shows the numbers its html loads back`() {
        val state = RichTextState().apply {
            setHtml("<ol><li>First</li></ol><ul><li>Dot</li><li>Second</li><li>Dash</li><li>Third</li></ul>")
        }
        state.toggleOrderedListOn("Second")
        state.toggleOrderedListOn("Third")

        val reloaded = RichTextState().apply { setHtml(state.toHtml()) }

        assertEquals(state.annotatedString.text, reloaded.annotatedString.text)
    }

    @Test
    fun `a numbered item after a nested bullet continues the count`() {
        val state = RichTextState().apply {
            setHtml("<ol><li>First<ul><li>Bullet</li></ul></li></ol><p>Second</p>")
        }

        state.toggleOrderedListOn("Second")

        assertEquals(listOf("1.", "2."), state.annotatedString.text.split(" ").filter { it.endsWith(".") })
        val reloaded = RichTextState().apply { setHtml(state.toHtml()) }
        assertEquals(state.annotatedString.text, reloaded.annotatedString.text)
    }
}
