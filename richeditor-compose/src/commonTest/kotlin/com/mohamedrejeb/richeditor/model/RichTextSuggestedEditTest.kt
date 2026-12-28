package com.mohamedrejeb.richeditor.model

import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.style.TextAlign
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

    private fun RichTextState.toMarkdownDocument(): String = toRichTextDocument().toMarkdown()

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
    fun `a group of changes keeps the accepted text as a step of its own`() {
        val bold = SpanStyle(fontWeight = FontWeight.Bold)
        fun suggested() = state("One").also { it.suggestMarkdown("Two", textRange = TextRange(0, 3)) }

        val state = suggested()
        state.history.group { state.addSpanStyle(bold, TextRange(0, 3)); state.addTextAfterSelection("!") }
        assertEquals("**Two!**", state.toMarkdown())
        state.history.undo()
        assertEquals("Two", state.toMarkdown())
        state.history.undo()
        assertEquals("One", state.toMarkdown())
        assertFalse(state.history.canUndo)
        state.history.redo()
        state.history.redo()
        assertEquals("**Two!**", state.toMarkdown())

        val accepted = suggested()
        accepted.history.group { accepted.suggestedEdit?.accept() }
        accepted.history.undo()
        assertEquals("One", accepted.text)
        assertFalse(accepted.history.canUndo)

        val rejected = suggested()
        rejected.history.group { rejected.suggestedEdit?.reject(); rejected.addSpanStyle(bold, TextRange(0, 3)) }
        assertEquals("**One**", rejected.toMarkdown())
        rejected.history.undo()
        assertEquals("One", rejected.toMarkdown())
        assertFalse(rejected.history.canUndo)

        val inside = state("One")
        inside.history.group {
            inside.suggestMarkdown("Two", textRange = TextRange(0, 3))
            inside.suggestedEdit?.accept()
            inside.addSpanStyle(bold, TextRange(0, 3))
        }
        inside.history.undo()
        assertEquals("One", inside.toMarkdown(), "all of it began in the group")
        assertFalse(inside.history.canUndo)

        val second = suggested()
        second.history.group {
            second.suggestMarkdown("Three", textRange = TextRange(0, 3))
            second.suggestedEdit?.accept()
            second.addSpanStyle(bold, TextRange(0, 5))
        }
        assertEquals("**Three**", second.toMarkdown())
        second.history.undo()
        assertEquals("Two", second.toMarkdown())
        second.history.undo()
        assertEquals("One", second.toMarkdown())
        assertFalse(second.history.canUndo)

        val untouched = suggested()
        untouched.history.group { }
        assertNotNull(untouched.suggestedEdit)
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
    fun `a range of only spaces is not replaced`() {
        val lines = lines("One", "", "Two")
        for (range in listOf(TextRange(4, 5), TextRange(3, 5), TextRange(3, 4))) {
            lines.suggestMarkdown("New", textRange = range)
            assertEquals("One New Two", lines.text, "$range")
            assertEquals(3, lines.richParagraphList.size, "$range")
            assertEquals("New", lines.markedText, "$range")
            lines.suggestedEdit?.reject()
        }
        val words = state("One Two")
        words.suggestMarkdown("New", textRange = TextRange(3, 4))
        assertEquals("OneNew Two", words.text)
        val list = state("- one\n- two")
        list.suggestMarkdown("New", textRange = TextRange(5, 6))
        assertEquals("• oneNew • two", list.text)
    }

    @Test
    fun `a range with an edge in a mention goes around it`() {
        fun mention() = RichTextState().apply {
            registerTrigger(Trigger(id = "mention", char = '@'))
            setText("hi ")
            addTextAfterSelection("@m")
            insertToken("mention", "1", "@mohammed")
        }
        assertTrue(mention().text.startsWith("hi @mohammed"), mention().text)
        val added = mention()
        added.suggestMarkdown("New", textRange = TextRange(4))
        assertEquals("New", added.markedText)
        assertTrue(added.text.startsWith("hi New@mohammed"), added.text)
        val replaced = mention()
        replaced.suggestMarkdown("New", textRange = TextRange(0, 5))
        assertEquals("New", replaced.text.trim())
        assertTrue("mohammed" in assertNotNull(replaced.suggestedEdit).originalDocument.toMarkdown())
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
    fun `the caret below stays in place when the numbers of the items change`() {
        for ((range, new) in listOf("item2" to "1. x\n2. y\n3. z", "item2 3. item3 4. item4" to "x")) {
            for (fromEnd in listOf(0, 2, 5, "9. item9".length)) {
                val state = state((1..11).joinToString("\n") { "$it. item$it" })
                val wordEnd = state.rangeOf("item9").max
                state.selection = TextRange(wordEnd - fromEnd, state.text.length)
                val behind = state.text.substring(wordEnd - minOf(fromEnd, 5), wordEnd)
                state.suggestMarkdown(new, textRange = state.rangeOf(range))
                val case = "$range, $fromEnd: ${state.text}, ${state.selection}"
                assertEquals(state.text.length, state.selection.end, case)
                if (fromEnd <= 5) assertEquals(behind, state.text.substring(state.selection.start, state.rangeOf("item9").max), case)
                else assertEquals(state.rangeOf("item8").max + 1, state.selection.start, case)
            }
        }
    }

    @Test
    fun `the caret goes behind the new text also when the selection went on to the next item`() {
        for (reversed in listOf(false, true)) {
            val state = state("- one\n- two")
            state.selection = if (reversed) TextRange(8, 2) else TextRange(2, 8)
            state.suggestMarkdown("new")
            assertEquals("• new • two", state.text)
            assertEquals(TextRange(5), state.selection)
        }
        val state = lines("One", "", "", "Two")
        state.selection = TextRange(0, 5)
        state.suggestMarkdown("New")
        assertEquals(TextRange(3), state.selection)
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

    @Test
    fun `a selection made while the text arrives stays`() {
        val state = lines("One", "Two")
        state.selection = state.rangeOf("Two")
        val edit = RichTextSuggestedEditDriver(state, state.selection)
        edit.show("New")
        assertEquals(TextRange(7), state.selection)
        state.selection = TextRange(0, 7)
        edit.show("New text")
        assertEquals(TextRange(0, 12), state.selection)
        state.selection = TextRange(4, 12)
        edit.finish()
        assertEquals(TextRange(4, 12), state.selection)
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
        // With the marker, as a drag from the edge of the line selects it.
        for (new in listOf("new", "- new")) assertSuggests("- one\n- two\n    - new\n- four", new, state(list).text.substringAfter("two ").substringBefore(" •"), list)
        for (new in listOf("new", "2. new")) assertSuggests("1. one\n2. new\n3. three", new, "2. two", "1. one\n2. two\n3. three")
        assertSuggests("- [x] one\n- [x] new", "new", state("- [x] two").text, "- [x] one\n- [x] two")
        assertSuggests("new", "new", "• one • two", "- one\n- two")
        val deep = "- a\n- b\n    - c\n        - d\n    - e\n- f"
        assertSuggests("- a\n- b2\n    - c2\n        - d\n    - e\n- f", "- b2\n    - c2", state(deep).text.run { substring(indexOf('b'), indexOf('c') + 1) }, deep)
        // Several nested items with their markers.
        for (marker in listOf("-", "1.")) {
            val nested = "- one\n- two\n    $marker three\n    $marker four\n- five"
            val text = state(nested).text
            for (part in listOf(text.substringAfter("two ").substringBefore(" • five"), text.substringAfter("two").substringBefore(" • five")))
                for (answer in listOf("$marker a\n$marker b", "$marker a\n    - c\n$marker b"))
                    assertSuggests(state("- one\n- two\n${answer.prependIndent("    ")}\n- five").toMarkdownDocument(), answer, part, nested)
        }
        val quoted = "- a\n\n    > - b\n    > - c"
        for (answer in listOf("new", "- new")) assertSuggests(state(quoted.replace("c", "new")).toMarkdownDocument(), answer, "c", quoted)
        for (answer in listOf("new", "- new")) assertSuggests(state(quoted.replace("b", "new")).toMarkdownDocument(), answer, "b", quoted)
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
    fun `a rewritten list item keeps the style of its list`() {
        listOf("ol" to "lower-alpha", "ul" to "square").forEach { (list, style) ->
            val html = "<$list style=\"list-style-type: $style\"><li>one</li><li>two</li><li>three</li></$list>"
            for (new in listOf("new", if (list == "ol") "1. new" else "- new")) {
                val state = RichTextState().setHtml(html)
                state.suggestMarkdown(new, textRange = state.rangeOf("two"))
                assertEquals(RichTextState().setHtml(html.replace("two", "new")).text, state.text)
                assertEquals(RichTextState().setHtml(html.replace("two", "new")).toHtml(), state.toHtml())
            }
        }
    }

    @Test
    fun `rewritten code keeps its indentation`() {
        val code = "```\nif (a) {\n    val b = 1\n    val c = 2\n}\n```"
        val new = code.replace("b = 1", "b = 3").replace("c = 2", "c = 4")
        val lines = "    val b = 3\n    val c = 4"
        for (part in listOf("    val b = 1     val c = 2", " ".repeat(5) + "val b = 1     val c = 2")) {
            assertSuggests(new, lines, part, code)
            assertSuggests(new, "```\n$lines\n```", part, code)
        }
        assertSuggests(code.replace("b = 1", "b = 3"), "val b = 3", "val b = 1", code)
        assertSuggests("```\n  a\n```", "```\n  a\n```", "  b", "```\n  b\n```")
    }

    @Test
    fun `code that is nothing in Markdown is still code`() {
        val code = "```html\n<p>\nold\n</p>\n```"
        for (new in listOf("<input type=\"email\" required>", "</div>", "<!-- old -->", "#", "-", "[a]: b"))
            assertSuggests(code.replace("old", new), new, "old", code)
        for (new in listOf("<div>\n<pre>x</pre>\n</div>", "/**\n * ```kotlin\n * foo()\n * ```\n */\nfun foo() {}"))
            assertSuggests(code.replace("old", new).let { if ("```kotlin" in new) it.replace("```html", "````html").removeSuffix("```") + "````" else it }, new, "old", code)
        assertSuggests("```html\n<!-- old -->\n```", "<!-- old -->", "<p> old </p>", code)
    }

    @Test
    fun `a table stays a table`() {
        val table = "| Name | Age |\n| --- | --- |\n| Mia | 30 |"
        assertSuggests(table.replace("Mia", "**Maya**"), "**Maya**", "Mia", table)
        assertSuggests(table.replace("Mia", "Maya or Ada"), "Maya\n\nor Ada", "Mia", table)
        assertSuggests(table.replace("Mia", "a\\|b"), "a|b", "Mia", table)
        assertSuggests(table.replace("Mia", "Maya or Ada"), "```\nMaya\nor Ada\n```", "Mia", table)
        assertSuggests(table.replace("Mia", "a\\|b"), "Here it is:\n\n```\na|b\n```", "Mia", table)
        assertSuggests(table.replace("Mia | 30", "Ada | 40"), "Ada | 40", "Mia | 30", table)
        assertSuggests("$table\n| Ada | 40 |", "| Mia | 30 |\n| Ada | 40 |", "| Mia | 30 |", table)
        assertSuggests("Mia is *30*.", "Mia is *30*.", "| Name | Age | | --- | --- | | Mia | 30 |", table)
    }

    /** A heading looks like one on its text, so a text that joins it without that look would change when it is loaded again. */
    private fun assertHeadingsLookRight(state: RichTextState, message: String? = null) {
        for (paragraph in state.richParagraphList) for (span in paragraph.children) if (span.text.isNotBlank())
            assertEquals(paragraph.headingStyle.defaultSpanStyle.fontSize, span.fullSpanStyle.fontSize, "$message: ${span.text}")
    }

    @Test
    fun `a heading stays one`() {
        for ((part, new, expected) in listOf(
            Triple("title", "name", "# Big name here"),
            Triple("Big", "Small", "# Small title here"),
            Triple("Big title here", "New", "# New"),
            Triple("Big title here", "## New", "## New"),
            Triple("title", "a\n\nb", null),
            Triple("Big title here", "- a\n- b", "- a\n- b"),
            Triple("Big title here", "> a", "> a"),
            Triple("Big", "- a", null),
            Triple("Big title here Text", "New", "New"),
            Triple("title here Text", "name", "# Big name"),
            Triple("Big title here Te", "Ne", "Next"),
        )) {
            val state = state("# Big title here\nText")
            state.suggestMarkdown(new, textRange = state.rangeOf(part))
            assertHeadingsLookRight(state, "$part, $new")
            if (expected != null) assertEquals(expected, state.toMarkdownDocument().removeSuffix("Text").trim(), "$part, $new")
        }
    }

    @Test
    fun `the alignment stays`() {
        val center = ParagraphStyle(textAlign = TextAlign.Center)
        fun RichTextState.alignments() = richParagraphList.map { it.paragraphStyle.textAlign }
        for (markdown in listOf("Hello world", "# Hello world", "- Hello world")) for (part in listOf("Hello", "world", "Hello world")) {
            val state = state(markdown)
            state.addParagraphStyle(center)
            state.suggestMarkdown("Hi", textRange = state.rangeOf(part))
            assertEquals(listOf(TextAlign.Center), state.alignments(), "$part in $markdown")
            state.suggestedEdit?.reject()
            state.suggestMarkdown("Hi\n\nyou", textRange = state.rangeOf(part))
            assertEquals(setOf(TextAlign.Center), state.alignments().toSet(), "$part in $markdown")
        }
        val state = state("Title\n\nText")
        state.selection = TextRange.Zero
        state.addParagraphStyle(center)
        state.suggestMarkdown("Summary", textRange = TextRange(0, state.text.length))
        assertEquals(listOf(TextAlign.Unspecified), state.alignments())
    }

    @Test
    fun `in front of a list marker the text goes behind it`() {
        for ((markdown, range, expected) in listOf(
            Triple("- one", TextRange(0), "• newone"),
            Triple("- one", TextRange(1), "• newone"),
            Triple("- one\n- two", TextRange(6), "• one • newtwo"),
            Triple("1. one", TextRange(0), "1. newone"),
        )) for (isSelection in listOf(true, false)) {
            val state = state(markdown)
            state.selection = if (isSelection) range else TextRange(state.text.length)
            state.suggestMarkdown("new", textRange = range)
            assertEquals(expected, state.text)
            assertEquals("new", state.markedText)
            if (isSelection) assertEquals(TextRange(expected.indexOf("new") + 3), state.selection)
        }
        val state = RichTextState().setHtml("<ul><li></li></ul>")
        state.suggestMarkdown("new", textRange = TextRange(0, state.text.length))
        assertEquals("• new", state.text)
        assertEquals("new", state.markedText)
        assertEquals("- new", state.toMarkdownDocument())
    }

    @Test
    fun `random edits in random documents`() {
        val blocks = listOf(
            "Plain text", "**Bold** and *it*", "# Heading", "- a\n- b\n  - c", "8. x\n9. y", "> quote\n>\n> more",
            "```kotlin\nval a = 1\n```", "---", "| a | b |\n|---|---|\n| 1 | 2 |", "- [ ] task", "- d\n\n    > - e\n    > - f", "```\n  x\n    y\n```", "\$\$\nx^2\n\$\$", "[link](https://a.b)",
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

            assertHeadingsLookRight(state, case)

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
                assertHeadingsLookRight(state, case)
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
