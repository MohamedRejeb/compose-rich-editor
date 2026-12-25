package com.mohamedrejeb.richeditor.model

import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.toMarkdown
import com.mohamedrejeb.richeditor.model.trigger.Trigger
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalRichTextApi::class)
class RichTextSuggestedEditTest {

    private fun state(markdown: String) = RichTextState().setMarkdown(markdown)

    private fun lines(vararg lines: String) = RichTextState().setText(lines.joinToString("\n"))

    private val RichTextState.text get() = annotatedString.text

    private fun RichTextState.rangeOf(part: String): TextRange =
        text.indexOf(part).let { TextRange(it, it + part.length) }

    private val RichTextState.markedText: String?
        get() = suggestedEdit?.takeIf { it.isShown }?.textRange?.let { text.substring(it.min, it.max) }

    @Test
    fun `the new text replaces the range and waits`() {
        val state = lines("One", "Two three", "Four")
        state.selection = state.rangeOf("Two three")

        state.suggestMarkdown("Two **better** words")

        val edit = assertNotNull(state.suggestedEdit)
        assertEquals("One Two better words Four", state.text)
        assertEquals("Two better words", state.markedText)
        assertEquals("Two three", edit.originalDocument.toMarkdown())
        assertFalse(edit.isStreaming)
        assertEquals(TextRange(edit.textRange.max), state.selection)
    }

    @Test
    fun `accept makes one undo step`() {
        val state = lines("One", "Two", "Three")
        state.selection = state.rangeOf("Two")
        val before = state.toHtml()
        state.suggestMarkdown("- a\n- b")
        val after = state.toHtml()

        state.suggestedEdit?.accept()

        assertNull(state.suggestedEdit)
        assertEquals(after, state.toHtml())
        assertTrue(state.history.undo())
        assertEquals(before, state.toHtml())
        assertEquals(state.rangeOf("Two"), state.selection)
        assertFalse(state.history.canUndo)
        assertTrue(state.history.redo())
        assertEquals(after, state.toHtml())
    }

    @Test
    fun `reject brings back content and selection and leaves the history alone`() {
        val state = lines("One", "Two")
        state.addSpanStyle(SpanStyle(fontWeight = FontWeight.Bold), state.rangeOf("One"))
        state.addSpanStyle(SpanStyle(fontWeight = FontWeight.Bold), state.rangeOf("Two"))
        state.history.undo()
        val before = state.toHtml()
        state.selection = state.rangeOf("Two")

        state.suggestMarkdown("# New\n\ntext")
        assertFalse(state.history.canRedo)
        state.suggestedEdit?.reject()

        assertNull(state.suggestedEdit)
        assertEquals(before, state.toHtml())
        assertEquals(state.rangeOf("Two"), state.selection)
        assertTrue(state.history.canUndo)
        assertTrue(state.history.canRedo, "a step undone before the edit can still be done again")
    }

    @Test
    fun `undo rejects`() {
        val state = state("One")
        state.suggestMarkdown("Two", textRange = TextRange(0, 3))
        assertTrue(state.history.canUndo)

        assertTrue(state.history.undo())

        assertEquals("One", state.text)
        assertNull(state.suggestedEdit)
        assertFalse(state.history.canUndo)
        assertFalse(state.history.canRedo)
    }

    @Test
    fun `another change accepts the text first`() {
        val state = state("One")
        state.suggestMarkdown("Two", textRange = TextRange(0, 3))

        state.addTextAfterSelection("!")

        assertNull(state.suggestedEdit)
        assertEquals("Two!", state.text)
        state.history.undo()
        assertEquals("Two", state.text)
        state.history.undo()
        assertEquals("One", state.text)
    }

    @Test
    fun `another suggestion accepts the one before`() {
        val state = state("One")
        state.suggestMarkdown("Two", textRange = TextRange(0, 3))
        val first = assertNotNull(state.suggestedEdit)
        state.suggestMarkdown("Three", textRange = first.textRange)

        first.reject()
        assertEquals("Three", state.text, "the first one has ended")
        state.suggestedEdit?.reject()
        assertEquals("Two", state.text)
        state.history.undo()
        assertEquals("One", state.text)
    }

    @Test
    fun `loading content ends the edit`() {
        val loads = listOf<RichTextState.() -> Unit>(
            { setMarkdown("New") }, { setHtml("<p>New</p>") }, { setText("New") },
        )
        loads.forEach { load ->
            val state = state("One")
            state.suggestMarkdown("Two", textRange = TextRange(0, 3))
            val edit = assertNotNull(state.suggestedEdit)
            state.load()
            assertNull(state.suggestedEdit)
            edit.reject()
            assertEquals("New", state.text)
            assertFalse(state.history.canUndo)
        }
        val state = state("One")
        state.suggestMarkdown("Two", textRange = TextRange(0, 3))
        state.clear()
        assertNull(state.suggestedEdit)
        assertEquals("", state.text)
    }

    @Test
    fun `without text nothing changes`() {
        listOf("", " \n", "\n\n").forEach { markdown ->
            val state = state("One")
            val before = state.toHtml()
            state.suggestMarkdown(markdown, textRange = TextRange(0, 3))
            assertNull(state.suggestedEdit)
            assertEquals(before, state.toHtml())
            assertFalse(state.history.canUndo)
        }
    }

    @Test
    fun `reject works without a history`() {
        val state = RichTextState(historyLimit = 0)
        state.setMarkdown("One")
        state.suggestMarkdown("Two", textRange = TextRange(0, 3))
        assertFalse(state.history.canUndo)
        assertFalse(state.history.undo())
        assertEquals("Two", state.text)
        state.suggestedEdit?.reject()
        assertEquals("One", state.text)
        state.suggestMarkdown("Two", textRange = TextRange(0, 3))
        state.suggestedEdit?.accept()
        assertFalse(state.history.canUndo)
    }

    @Test
    fun `a collapsed range adds text`() {
        val state = lines("One", "Two")
        state.suggestMarkdown(" more", textRange = TextRange(3))
        assertEquals("One more Two", state.text)
        assertEquals("", state.suggestedEdit?.originalDocument?.toMarkdown())
        state.suggestedEdit?.reject()
        assertEquals("One Two", state.text)
    }

    @Test
    fun `line breaks at the edges of the range stay`() {
        val state = lines("One", "Two", "Three")
        // From the end of the first line to the start of the last one.
        state.suggestMarkdown("New", textRange = TextRange(3, 8))
        assertEquals("One New Three", state.text)
        assertEquals("New", state.markedText)
        assertEquals("One\n\nNew\n\nThree", state.toRichTextDocument().toMarkdown())
    }

    @Test
    fun `spaces around the replaced words stay`() {
        val state = state("One two three")
        state.suggestMarkdown("**2**", textRange = TextRange(3, 8))
        assertEquals("One 2 three", state.text)
        assertEquals("2", state.markedText)
        state.suggestedEdit?.reject()

        state.suggestMarkdown(" more ", textRange = TextRange(1))
        assertEquals("O more ne two three", state.text)
        assertEquals(" more ", state.markedText)
    }

    @Test
    fun `a range outside of the text is moved into it`() {
        val state = state("One")
        state.suggestMarkdown("Two", textRange = TextRange(1, 90))
        assertEquals("OTwo", state.text)
    }

    @Test
    fun `list items below keep the mark in place when their numbers get longer`() {
        val state = state((1..9).joinToString("\n") { "$it. item$it" })
        state.suggestMarkdown("1. x\n2. y\n3. z", textRange = state.rangeOf("item2"))
        assertTrue(state.text.endsWith("11. item9"), state.text)
        assertEquals("x 3. y 4. z", state.markedText)
    }

    @Test
    fun `a list marker that comes with the text is marked too`() {
        val state = lines("One", "Two", "Three")
        state.suggestMarkdown("- a\n- b", textRange = state.rangeOf("Two"))
        assertEquals("• a • b", state.markedText)
    }

    @Test
    fun `the mark is drawn and not exported`() {
        val state = state("One two")
        val mine = RichTextHighlight(TextRange(0, 1), SpanStyle(color = Color.Red))
        state.highlights = listOf(mine)
        state.config.suggestedEditStyle = SpanStyle(background = Color.Yellow)
        state.suggestMarkdown("**new**", textRange = state.rangeOf("two"))

        assertEquals(
            listOf(RichTextHighlight(TextRange(4, 7), SpanStyle(background = Color.Yellow)), mine),
            state.renderedHighlights,
        )
        assertEquals(listOf(mine), state.highlights)
        assertEquals("One **new**", state.toMarkdown())
        assertFalse("background" in state.toHtml())
        assertEquals(Color.Yellow, state.copy().config.suggestedEditStyle.background)
        state.suggestedEdit?.accept()
        assertEquals(listOf(mine), state.renderedHighlights)
    }

    @Test
    fun `features leave out formatting`() {
        val state = state("One")
        state.config.features = setOf(RichTextFeature.Bold)
        state.suggestMarkdown("**a** *b*\n\n- c", textRange = TextRange(0, 3))
        assertEquals("a b  c", state.text)
        assertEquals("**a** b\n\n<br>\n\nc", state.toRichTextDocument().toMarkdown())
    }

    @Test
    fun `an at sign in the text opens no suggestions`() {
        val state = state("One")
        state.registerTrigger(Trigger(id = "mention", char = '@'))
        state.suggestMarkdown("Ask @ann", textRange = TextRange(0, 3))
        assertNull(state.activeTriggerQuery)
        state.selection = TextRange(state.text.length)
        assertNull(state.activeTriggerQuery)
    }

    @Test
    fun `only the original is saved`() {
        val state = lines("One", "Two")
        state.selection = state.rangeOf("Two")
        state.suggestMarkdown("Three")
        @Suppress("UNCHECKED_CAST")
        val saver = RichTextState.Saver as Saver<RichTextState, Any>
        val saved = with(saver) { SaverScope { true }.save(state) }
        val restored = assertNotNull(saver.restore(assertNotNull(saved)))
        assertEquals("One Two", restored.text)
        assertEquals(lines("One", "Two").toHtml(), restored.toHtml())
        assertEquals(TextRange(4, 7), restored.selection)
        assertEquals("One Three", state.text, "saving changes nothing")
        assertNotNull(state.suggestedEdit)
    }

    private fun assertSuggests(expected: String, markdown: String, part: String, original: String) {
        val state = state(original)
        state.suggestMarkdown(markdown, textRange = state.rangeOf(part))
        val case = "$part in:\n$original"
        assertEquals(expected, state.toRichTextDocument().toMarkdown(), case)
        state.suggestedEdit?.reject()
        assertEquals(state(original).toHtml(), state.toHtml(), case)

        // The same in pieces, each one shown.
        val edit = RichTextSuggestedEditDriver(state, state.rangeOf(part))
        for (end in 1..markdown.length) edit.show(markdown.substring(0, end))
        edit.finish()
        assertEquals(expected, state.toRichTextDocument().toMarkdown(), case)
    }

    @Test
    fun `a rewritten list item stays an item at its level`() {
        val list = "- one\n- two\n    - three\n- four"
        assertSuggests("- one\n- **new**\n    - three\n- four", "**new**", "two", list)
        assertSuggests("- one\n- new\n    - three\n- four", "- new", "two", list)
        assertSuggests("- one\n- two\n    - new\n- four", "new", "three", list)
        assertSuggests("- one\n- two\n    - new\n- four", "- new", "three", list)
        assertSuggests("- one\n- two\n    - a\n        - b\n    - c\n- four", "- a\n    - b\n- c", "three", list)
        assertSuggests("- new two\n- three", "new", "one", "- one two\n- three")
        assertSuggests("1. one\n2. new\n3. three", "new", "two", "1. one\n2. two\n3. three")
        assertSuggests("- [x] one\n- [x] new", "new", "two", "- [x] one\n- [x] two")
    }

    @Test
    fun `code is taken as it is`() {
        val code = "```kotlin\nval a = 1\nval b = 2\n```"
        assertSuggests("```kotlin\nval a = 2 * 3 * 4\nval b = 2\n```", "val a = 2 * 3 * 4", "val a = 1", code)
        assertSuggests("```kotlin\nval a = __x__\nval c = 3\nval b = 2\n```", "Sure:\n\n```\nval a = __x__\nval c = 3\n```", "val a = 1", code)
        assertSuggests("```kotlin\n# no heading\n```", "# no heading", "val a = 1 val b = 2", code)
        assertSuggests("```python\na = 1\n```", "```python\na = 1\n```", "val a = 1 val b = 2", code)
        assertSuggests("Here:\n\n```python\na = 1\n```", "Here:\n```python\na = 1\n```", "val a = 1 val b = 2", code)
    }

    @Test
    fun `a table stays a table`() {
        val table = "| Name | Age |\n| --- | --- |\n| Mia | 30 |"
        assertSuggests(table.replace("Mia", "**Maya**"), "**Maya**", "Mia", table)
        assertSuggests(table.replace("Mia", "Maya or Ada"), "Maya\n\nor Ada", "Mia", table)
        assertSuggests(table.replace("Mia", "a\\|b"), "a|b", "Mia", table)
        assertSuggests(table.replace("Mia | 30", "Ada | 40"), "Ada | 40", "Mia | 30", table)
        assertSuggests("$table\n| Ada | 40 |", "| Mia | 30 |\n| Ada | 40 |", "| Mia | 30 |", table)
        assertSuggests("Mia is *30*.", "Mia is *30*.", "| Name | Age | | --- | --- | | Mia | 30 |", table)
    }

    @Test
    fun `random edits in random documents`() {
        val blocks = listOf(
            "Plain text", "**Bold** and *it*", "# Heading", "- a\n- b\n  - c", "8. x\n9. y", "> quote\n>\n> more",
            "```kotlin\nval a = 1\n```", "---", "| a | b |\n|---|---|\n| 1 | 2 |", "- [ ] task", "\$\$\nx^2\n\$\$", "[link](https://a.b)",
        )
        repeat(Runs) { seed ->
            val random = Random(seed)
            fun document() = List(random.nextInt(1, 5)) { blocks.random(random) }.joinToString("\n\n")
            val original = document()
            val new = document()
            val state = state(original)
            val length = state.text.length
            val range = TextRange(random.nextInt(length + 1), random.nextInt(length + 1))
            state.selection = range
            val before = state.toHtml()
            val textBefore = state.text
            val selectionBefore = state.selection
            val case = "seed $seed, $range of:\n$original\n--- with:\n$new"

            val edit = RichTextSuggestedEditDriver(state, state.selection)
            var end = 0
            while (end < new.length) {
                end = (end + random.nextInt(1, 9)).coerceAtMost(new.length)
                edit.show(new.substring(0, end))
                assertEquals(state.text, state.textFieldState.text.toString(), case)
                assertEquals(state.text.length, state.richParagraphList.sumOf { state.paragraphLength(it) } + state.richParagraphList.lastIndex, case)
            }
            edit.finish()
            val after = state.toHtml()

            // In pieces or at once, the result is the same.
            val atOnce = state(original)
            atOnce.selection = range
            atOnce.suggestMarkdown(new)
            assertEquals(atOnce.toHtml(), after, case)
            assertEquals(atOnce.suggestedEdit?.textRange, state.suggestedEdit?.textRange, case)

            if (random.nextBoolean()) {
                state.suggestedEdit?.reject()
            } else {
                state.suggestedEdit?.accept()
                assertEquals(after, state.toHtml(), case)
                assertTrue(state.history.undo(), case)
                assertTrue(state.history.redo(), case)
                assertEquals(after, state.toHtml(), case)
                assertTrue(state.history.undo(), case)
            }
            assertEquals(before, state.toHtml(), case)
            assertEquals(textBefore, state.text, case)
            assertEquals(selectionBefore, state.selection, case)
            assertFalse(state.history.canUndo, case)
        }
    }

    @Test
    fun `the mark is exactly the new text`() {
        val blocks = listOf("NEW1", "- NEW2\n- NEW3", "1. NEW4\n2. NEW5", "# NEW6", "> NEW7", "```\nNEW8\n```", "NEW9\n\nNEWA")
        val around = listOf("old", "- old\n- old", "9. old\n10. old", "# old", "> old", "```\nold\n```", "old\n\n---\n\nold")
        for (new in blocks) for (above in around) for (target in around) for (below in around) {
            val state = state("$above\n\n${target.replaceFirst("old", "xTARGETx")}\n\n$below")
            for (part in listOf("xTARGETx", "TARGET")) {
                state.suggestMarkdown(new, textRange = state.rangeOf(part))
                val case = "$part in $above / $target / $below with $new: ${state.text}, marked: ${state.markedText}"
                val marked = assertNotNull(state.markedText, case)
                assertFalse("old" in marked || 'x' in marked, case)
                assertEquals(new.count { it == 'N' }, marked.count { it == 'N' }, case)
                assertTrue(marked.last().let { it.isLetterOrDigit() }, case)
                state.suggestedEdit?.reject()
            }
        }
    }

    private companion object {
        const val Runs = 400
    }
}

/** Shows a text piece by piece without a coroutine, which common tests can't wait for on every platform. */
@OptIn(ExperimentalRichTextApi::class)
internal class RichTextSuggestedEditDriver(state: RichTextState, range: TextRange) {
    private val edit = state.startSuggestedEdit(range, isStreaming = true)
    private var length = 0

    fun show(markdown: String) {
        edit.append(markdown.substring(length))
        length = markdown.length
        edit.showUnfinished()
    }

    fun finish() = edit.finish(isWhole = true)
}
