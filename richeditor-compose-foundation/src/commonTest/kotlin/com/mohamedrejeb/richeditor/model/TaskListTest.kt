package com.mohamedrejeb.richeditor.model

import com.mohamedrejeb.richeditor.paragraph.RichParagraph
import com.mohamedrejeb.richeditor.paragraph.type.Checked
import com.mohamedrejeb.richeditor.paragraph.type.UnorderedListStyleType
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.paragraph.type.ConfigurableListLevel
import com.mohamedrejeb.richeditor.paragraph.type.DefaultParagraph
import com.mohamedrejeb.richeditor.paragraph.type.OrderedList
import com.mohamedrejeb.richeditor.paragraph.type.OrderedListStyleType
import com.mohamedrejeb.richeditor.paragraph.type.assertTask
import com.mohamedrejeb.richeditor.paragraph.type.UnorderedList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Issue 126: the editor had ordered and unordered lists but no task list, the checklist of
 * GitHub Markdown, Notion and Google Docs.
 *
 * A task list item is a paragraph type of its own, [TaskList], with a checked state and a
 * nesting level. Its marker is a ballot box character in the text, like a bullet, so Enter,
 * Backspace, indent and outdent behave like they do on the other lists. Checking an item
 * swaps the marker for one of the same length and is one undo step.
 */
@OptIn(ExperimentalRichTextApi::class)
class TaskListTest {

    private fun RichTextState.insert(typed: String) {
        val text = annotatedString.text
        onTextFieldValueChange(
            TextFieldValue(
                text = text.substring(0, selection.min) + typed + text.substring(selection.max),
                selection = TextRange(selection.min + typed.length),
            )
        )
    }

    private fun RichTextState.backspace() {
        val text = annotatedString.text
        val caret = selection.min
        onTextFieldValueChange(
            TextFieldValue(
                text = text.removeRange(caret - 1, caret),
                selection = TextRange(caret - 1),
            )
        )
    }

    private fun RichTextState.taskItem(index: Int): ConfigurableListLevel =
        assertTask(richParagraphList[index].type, "paragraph $index")

    private fun stateOf(text: String): RichTextState =
        RichTextState().apply { setText(text) }

    @Test
    fun `toggleTaskList turns the paragraph into an unchecked item and back`() {
        val state = stateOf("buy milk")

        state.toggleTaskList()

        assertEquals(false, state.taskItem(0).checked)
        assertEquals("☐ buy milk", state.annotatedString.text)
        assertEquals(TextRange(10), state.selection)
        assertTrue(state.isTaskList)
        assertTrue(state.isList)
        assertFalse(state.isUnorderedList)
        assertFalse(state.isTaskListItemChecked)

        state.toggleTaskList()

        assertIs<DefaultParagraph>(state.richParagraphList[0].type)
        assertEquals("buy milk", state.annotatedString.text)
        assertFalse(state.isTaskList)
        assertFalse(state.isList)
    }

    @Test
    fun `toggleTaskList covers every selected paragraph`() {
        val state = stateOf("a")
        state.insert("\n")
        state.insert("b")
        state.selection = TextRange(0, state.annotatedString.text.length)

        state.toggleTaskList()

        assertEquals("☐ a ☐ b", state.annotatedString.text)
        assertTrue(state.isTaskList)
    }

    @Test
    fun `addTaskList converts other lists and keeps their level`() {
        val state = RichTextState()
        state.setHtml("<ul><li>a<ul><li>b</li></ul></li></ul><ol><li>c</li></ol>")
        state.selection = TextRange(0, state.annotatedString.text.length)

        state.addTaskList()

        assertEquals(1, state.taskItem(0).level)
        assertEquals(2, state.taskItem(1).level)
        assertEquals(1, state.taskItem(2).level)
        assertEquals("☐ a ☐ b ☐ c", state.annotatedString.text)
    }

    @Test
    fun `addTaskList keeps the checked state of an item that already is one`() {
        val state = stateOf("a")
        state.addTaskList()
        state.setTaskListItemsChecked(true)

        state.addTaskList()

        assertEquals(true, state.taskItem(0).checked)
    }

    @Test
    fun `removeTaskList leaves other lists alone`() {
        val state = stateOf("a")
        state.toggleUnorderedList()

        state.removeTaskList()

        assertEquals("• a", state.annotatedString.text)
    }

    @Test
    fun `the other list toggles replace a task list`() {
        val state = stateOf("a")
        state.addTaskList()

        state.toggleUnorderedList()
        assertEquals("• a", state.annotatedString.text)
        assertFalse(state.isTaskList)

        state.addTaskList()
        state.toggleOrderedList()
        assertIs<OrderedList>(state.richParagraphList[0].type)
        assertEquals("1. a", state.annotatedString.text)
    }

    @Test
    fun `checking an item swaps the marker and keeps the selection`() {
        val state = stateOf("buy milk")
        state.addTaskList()
        state.selection = TextRange(5)

        state.toggleTaskListItemChecked()

        assertEquals(true, state.taskItem(0).checked)
        assertEquals("$Checked buy milk", state.annotatedString.text)
        assertEquals(TextRange(5), state.selection)
        assertTrue(state.isTaskListItemChecked)

        state.toggleTaskListItemChecked()

        assertEquals(false, state.taskItem(0).checked)
        assertEquals("☐ buy milk", state.annotatedString.text)
        assertFalse(state.isTaskListItemChecked)
    }

    @Test
    fun `setTaskListItemsChecked sets every selected item and skips other paragraphs`() {
        val state = RichTextState()
        state.setMarkdown("- [ ] a\n- [x] b\n- c")
        state.selection = TextRange(0, state.annotatedString.text.length)
        assertFalse(state.isTaskList)

        state.setTaskListItemsChecked(true)

        assertEquals(true, state.taskItem(0).checked)
        assertEquals(true, state.taskItem(1).checked)
        assertIs<UnorderedList>(state.richParagraphList[2].type)
        assertEquals("$Checked a $Checked b • c", state.annotatedString.text)
    }

    @Test
    fun `toggleTaskListItemChecked follows the first selected item`() {
        val state = RichTextState()
        state.setMarkdown("- [x] a\n- [ ] b")
        state.selection = TextRange(0, state.annotatedString.text.length)

        state.toggleTaskListItemChecked()

        assertEquals(false, state.taskItem(0).checked)
        assertEquals(false, state.taskItem(1).checked)
    }

    @Test
    fun `the checked functions do nothing outside a task list`() {
        val state = stateOf("a")

        state.toggleTaskListItemChecked()
        state.setTaskListItemsChecked(true)

        assertIs<DefaultParagraph>(state.richParagraphList[0].type)
        assertFalse(state.history.canUndo)
    }

    @Test
    fun `the toolbar state follows the caret`() {
        val state = RichTextState()
        state.setMarkdown("- [x] a\n- [ ] b\n\nc")

        state.selection = TextRange(3)
        assertTrue(state.isTaskList)
        assertTrue(state.isTaskListItemChecked)

        state.selection = TextRange(7)
        assertTrue(state.isTaskList)
        assertFalse(state.isTaskListItemChecked)

        state.selection = TextRange(state.annotatedString.text.length)
        assertFalse(state.isTaskList)
        assertFalse(state.isTaskListItemChecked)
    }

    @Test
    fun `Enter on a checked item starts an unchecked one`() {
        val state = stateOf("a")
        state.addTaskList()
        state.setTaskListItemsChecked(true)

        state.insert("\n")
        state.insert("b")

        assertEquals(true, state.taskItem(0).checked)
        assertEquals(false, state.taskItem(1).checked)
        assertEquals("$Checked a ☐ b", state.annotatedString.text)
    }

    @Test
    fun `Enter in the middle of an item splits it into two items`() {
        val state = stateOf("ab")
        state.addTaskList()
        state.selection = TextRange(3)

        state.insert("\n")

        assertEquals("☐ a ☐ b", state.annotatedString.text)
        assertEquals(2, state.richParagraphList.size)
    }

    @Test
    fun `Enter on an empty item leaves the list`() {
        val state = stateOf("a")
        state.addTaskList()
        state.insert("\n")
        assertEquals(2, state.richParagraphList.size)

        state.insert("\n")

        assertEquals(2, state.richParagraphList.size)
        assertTask(state.richParagraphList[0].type)
        assertIs<DefaultParagraph>(state.richParagraphList[1].type)
        assertEquals("☐ a ", state.annotatedString.text)
    }

    @Test
    fun `Enter on an empty item stays in the list when exitListOnEmptyItem is off`() {
        val state = stateOf("a")
        state.config.exitListOnEmptyItem = false
        state.addTaskList()
        state.insert("\n")

        state.insert("\n")

        assertEquals(3, state.richParagraphList.size)
        assertTask(state.richParagraphList[2].type)
    }

    @Test
    fun `Backspace at the start of an item turns it into a paragraph`() {
        val state = stateOf("a")
        state.addTaskList()
        state.setTaskListItemsChecked(true)
        state.selection = TextRange(2)

        state.backspace()

        assertIs<DefaultParagraph>(state.richParagraphList[0].type)
        assertEquals("a", state.annotatedString.text)
    }

    @Test
    fun `Backspace at the start of a nested item lifts it one level and keeps its state`() {
        val state = RichTextState()
        state.setMarkdown("- [ ] a\n  - [x] b")
        assertEquals(2, state.taskItem(1).level)
        state.selection = TextRange(6)

        state.backspace()

        assertEquals(1, state.taskItem(1).level)
        assertEquals(true, state.taskItem(1).checked)
        assertEquals("☐ a $Checked b", state.annotatedString.text)
    }

    @Test
    fun `indent and outdent move an item between levels`() {
        val state = RichTextState()
        state.setMarkdown("- [ ] a\n- [x] b")
        state.selection = TextRange(state.annotatedString.text.length)
        assertTrue(state.canIncreaseListLevel)
        assertFalse(state.canDecreaseListLevel)

        state.increaseListLevel()

        assertEquals(2, state.taskItem(1).level)
        assertEquals(true, state.taskItem(1).checked)
        assertTrue(state.canDecreaseListLevel)

        state.decreaseListLevel()

        assertEquals(1, state.taskItem(1).level)
        assertEquals(true, state.taskItem(1).checked)
    }

    @Test
    fun `a task item nests under a bullet item`() {
        val state = RichTextState()
        state.setMarkdown("- a\n- [ ] b")
        state.selection = TextRange(state.annotatedString.text.length)

        state.increaseListLevel()

        assertIs<UnorderedList>(state.richParagraphList[0].type)
        assertEquals(2, state.taskItem(1).level)
    }

    @Test
    fun `a task item between ordered items restarts their numbering like a bullet does`() {
        val state = RichTextState()
        state.setHtml("<ol><li>a</li><li>b</li><li>c</li></ol>")
        state.selection = TextRange(5)

        state.addTaskList()

        assertEquals("1. a ☐ b 1. c", state.annotatedString.text)
    }

    @Test
    fun `turning a paragraph into a task item is one undo step`() {
        val state = stateOf("a")
        state.history.clear()

        state.toggleTaskList()
        state.history.undo()

        assertIs<DefaultParagraph>(state.richParagraphList[0].type)
        assertEquals("a", state.annotatedString.text)
        assertFalse(state.history.canUndo)
    }

    @Test
    fun `checking an item is one undo step`() {
        val state = stateOf("a")
        state.addTaskList()
        state.history.clear()

        state.toggleTaskListItemChecked()
        assertTrue(state.history.canUndo)
        state.history.undo()

        assertEquals(false, state.taskItem(0).checked)
        assertEquals("☐ a", state.annotatedString.text)
        assertFalse(state.history.canUndo)

        state.history.redo()

        assertEquals(true, state.taskItem(0).checked)
        assertEquals("$Checked a", state.annotatedString.text)
    }

    @Test
    fun `typing a box at the start of a paragraph starts a task item`() {
        for ((typed, checked) in listOf("[ ] " to false, "[x] " to true, "[X] " to true)) {
            val state = RichTextState()

            typed.forEach { state.insert(it.toString()) }

            assertEquals(checked, state.taskItem(0).checked, "typed \"$typed\"")
            assertEquals(if (checked) "$Checked " else "☐ ", state.annotatedString.text, "typed \"$typed\"")
            assertEquals(TextRange(2), state.selection, "typed \"$typed\"")
        }
    }

    @Test
    fun `typing the Markdown form goes through a bullet item to a task item`() {
        val state = RichTextState()

        "- [ ] milk".forEach { state.insert(it.toString()) }

        assertEquals(false, state.taskItem(0).checked)
        assertEquals("☐ milk", state.annotatedString.text)
        assertEquals(TextRange(6), state.selection)
    }

    @Test
    fun `a box typed in a nested bullet item keeps the level`() {
        val state = RichTextState()
        state.setMarkdown("- a\n  - b")
        state.selection = TextRange(state.annotatedString.text.length)
        state.backspace()

        "[x] ".forEach { state.insert(it.toString()) }

        assertEquals(2, state.taskItem(1).level)
        assertEquals(true, state.taskItem(1).checked)
        assertEquals("• a $Checked ", state.annotatedString.text)
    }

    @Test
    fun `a box completed from inside its brackets keeps the caret in the item`() {
        val state = RichTextState()
        state.setHtml("<ul><li>[]&#32;</li><li>b</li></ul>")
        state.selection = TextRange(state.annotatedString.text.indexOf("]"))

        state.insert(" ")

        assertEquals("☐  • b", state.annotatedString.text)
        assertEquals(TextRange(2), state.selection)
    }

    @Test
    fun `the style type of a selection counts tasks`() {
        val state = RichTextState()
        state.setMarkdown("- [ ] a\n- [ ] b")
        state.selection = TextRange(0, state.annotatedString.text.length)

        state.setUnorderedListStyleType(UnorderedListStyleType.Square)

        assertEquals(UnorderedListStyleType.Square, state.currentUnorderedListStyleType)
    }

    @Test
    fun `changing many paragraphs is one undo step and keeps the selected text`() {
        val html = "<p>one</p><ol><li>two<br>and</li><li>three<ol><li>four</li></ol></li></ol><p>five</p><ol><li>six</li></ol>"
        val actions = listOf<Pair<String, RichTextState.() -> Unit>>(
            "☐ one ☐ two ☐ and ☐ three ☐ four ☐ five 1. six" to { addTaskList() },
            "• one • two • and • three ◦ four • five 1. six" to { addUnorderedList() },
            "1. one 2. two 3. and 4. three i. four 5. five 6. six" to { addOrderedList() },
            "one two and three four five 1. six" to { removeOrderedList() },
        )

        actions.forEach { (expected, action) ->
            val state = RichTextState().setHtml(html)
            val before = state.annotatedString.text
            state.history.clear()
            state.selection = TextRange(before.indexOf("ne"), before.indexOf("five") + 2)

            state.action()

            val text = state.annotatedString.text
            assertEquals(expected, text)
            assertEquals(TextRange(text.indexOf("ne"), text.indexOf("five") + 2), state.selection, expected)
            assertEquals(text, RichTextState().setHtml(state.toHtml()).annotatedString.text)
            state.history.undo()
            assertEquals(before, state.annotatedString.text)
            assertFalse(state.history.canUndo)
        }
    }

    @Test
    fun `changing plain paragraphs keeps the selected text`() {
        val actions = listOf<Pair<Int, RichTextState.() -> Unit>>(
            2 to { toggleTaskList() },
            2 to { toggleUnorderedList() },
            3 to { toggleOrderedList() },
        )
        listOf("one\ntwo\nx", "a\nb", "\nb", "a\n\nb").forEach { text ->
            actions.forEach { (markerLength, action) ->
                val firstLength = text.indexOf('\n')
                for (start in 0..firstLength) {
                    val state = RichTextState().setText(text)
                    val before = state.annotatedString.text
                    state.selection = TextRange(start, before.length)

                    state.action()

                    val after = state.annotatedString.text
                    val name = "'$after' from $start"
                    assertEquals(before.length + markerLength * state.richParagraphList.size, after.length, name)
                    assertEquals(TextRange(start + markerLength, after.length), state.selection, name)

                    state.action()

                    assertEquals(before, state.annotatedString.text, name)
                    assertEquals(TextRange(start, before.length), state.selection, name)
                }
            }
        }
    }

    @Test
    fun `numbering the items below does not move the caret`() {
        val state = RichTextState().setHtml(
            "<ol start=\"7\" style=\"list-style-type: lower-roman\"><li>a</li></ol><p>b</p>" +
                "<ol style=\"list-style-type: lower-roman\"><li>c</li><li>d</li></ol>"
        )
        state.selection = TextRange(state.annotatedString.text.indexOf("b") + 1)

        state.toggleOrderedList()

        val text = state.annotatedString.text
        assertEquals("vii. a viii. b ix. c x. d", text)
        assertEquals(TextRange(text.indexOf("b") + 1), state.selection)
    }

    @Test
    fun `an item below line breaks is numbered when the last line is not selected`() {
        val actions = listOf<RichTextState.() -> Unit>({ addUnorderedList() }, { addTaskList() })
        actions.forEach { action ->
            val state = RichTextState().setHtml("<ol><li>A<br>B<br>C</li><li>D</li></ol>")
            val text = state.annotatedString.text
            state.selection = TextRange(text.indexOf("A"), text.indexOf("B") + 1)

            state.action()

            assertTrue(state.annotatedString.text.endsWith("B C 1. D"), state.annotatedString.text)
        }
    }

    @Test
    fun `a typed box takes the style type of the list above`() {
        val state = RichTextState().setHtml("<ul style=\"list-style-type: square\"><li>a</li></ul><p></p>")
        state.selection = TextRange(state.annotatedString.text.length)

        "[ ] b".forEach { state.insert(it.toString()) }
        state.toggleUnorderedList()

        assertEquals(RichTextState().setHtml(state.toHtml()).annotatedString.text, state.annotatedString.text)
    }

    @Test
    fun `Enter at the start of a checked task keeps the check with its text`() {
        listOf("- [x] milk", "1. [x] milk").forEach { markdown ->
            val state = RichTextState().setMarkdown(markdown)
            state.selection = TextRange(state.annotatedString.text.indexOf("milk"))

            state.insert("\n")

            assertEquals(listOf(false, true), state.richParagraphList.map { assertTask(it.type).checked })
            assertTrue(state.annotatedString.text.endsWith("$Checked milk"), state.annotatedString.text)
        }
    }

    @Test
    fun `a bullet that becomes a task and back keeps the style type of its list`() {
        val state = RichTextState()
        state.setMarkdown("- a\n- b")
        state.selection = TextRange(0, state.annotatedString.text.length)
        state.setUnorderedListStyleType(UnorderedListStyleType.Square)
        val html = state.toHtml()

        state.toggleTaskList()
        state.toggleUnorderedList()

        assertEquals(html, state.toHtml())
    }

    @Test
    fun `a list function that changes nothing keeps the style chosen for the next text`() {
        val state = stateOf("a")
        state.toggleSpanStyle(SpanStyle(fontWeight = FontWeight.Bold))

        state.removeOrderedList()
        state.removeUnorderedList()
        state.removeTaskList()
        state.insert("b")

        assertEquals("<p>a<b>b</b></p>", state.toHtml())
    }

    @Test
    fun `a box typed later in a paragraph stays text`() {
        val state = stateOf("a ")

        "[ ] ".forEach { state.insert(it.toString()) }

        assertIs<DefaultParagraph>(state.richParagraphList[0].type)
        assertEquals("a [ ] ", state.annotatedString.text)
    }

    @Test
    fun `the typed box stays text when the shortcuts are off`() {
        val state = RichTextState().apply { config.listTypingShortcutsEnabled = false }

        "[ ] ".forEach { state.insert(it.toString()) }

        assertIs<DefaultParagraph>(state.richParagraphList[0].type)
        assertEquals("[ ] ", state.annotatedString.text)
    }

    @Test
    fun `without the feature the mutators and the shortcut do nothing`() {
        val state = stateOf("a")
        state.config.features = RichTextFeature.All - RichTextFeature.TaskList

        state.toggleTaskList()
        state.addTaskList()
        assertIs<DefaultParagraph>(state.richParagraphList[0].type)

        val typed = RichTextState().apply { config.features = RichTextFeature.All - RichTextFeature.TaskList }
        "[ ] ".forEach { typed.insert(it.toString()) }
        assertIs<DefaultParagraph>(typed.richParagraphList[0].type)
        assertEquals("[ ] ", typed.annotatedString.text)
    }

    @Test
    fun `without the feature loaded tasks become plain items`() {
        val state = RichTextState().apply { config.features = RichTextFeature.All - RichTextFeature.TaskList }

        state.setMarkdown("- [x] a\n- b")

        assertEquals("• a • b", state.annotatedString.text)
        assertFalse(state.isTaskList)
    }

    @Test
    fun `an existing task item can still be removed and checked without the feature`() {
        val state = stateOf("a")
        state.addTaskList()
        state.config.features = RichTextFeature.All - RichTextFeature.TaskList

        state.toggleTaskListItemChecked()
        assertEquals(true, state.taskItem(0).checked)

        state.toggleTaskList()
        assertIs<DefaultParagraph>(state.richParagraphList[0].type)
    }

    @Test
    fun `a copy of the state keeps the items and their state`() {
        val state = RichTextState()
        state.setMarkdown("- [x] a\n  - [ ] b")

        val copy = state.copy()

        assertEquals(true, assertTask(copy.richParagraphList[0].type).checked)
        assertEquals(2, assertTask(copy.richParagraphList[1].type).level)
        assertEquals("$Checked a ☐ b", copy.annotatedString.text)
    }

    @Test
    fun `without bullet items there are no tasks`() {
        val state = stateOf("a")
        state.config.features = RichTextFeature.All - RichTextFeature.UnorderedList

        state.toggleTaskList()
        state.addTaskList()

        assertEquals("a", state.annotatedString.text)
    }

    @Test
    fun `a box typed in a numbered item keeps the number`() {
        val state = RichTextState()

        "1. [ ] milk".forEach { state.insert(it.toString()) }
        state.insert("\n")
        state.insert("tea")

        assertEquals("1. ☐ milk 2. ☐ tea", state.annotatedString.text)
        assertEquals(TextRange(state.annotatedString.text.length), state.selection)
        assertTrue(state.isTaskList)
        assertTrue(state.isOrderedList)
    }

    @Test
    fun `renumbering keeps the boxes`() {
        val state = RichTextState()
        state.setMarkdown("1. [ ] a\n2. [x] b\n3. [ ] c")
        state.selection = TextRange(6)

        state.insert("\n")
        state.insert("new")
        assertEquals("1. ☐ a 2. ☐ new 3. $Checked b 4. ☐ c", state.annotatedString.text)

        state.selection = TextRange(state.annotatedString.text.length)
        state.increaseListLevel()
        assertEquals("1. ☐ a 2. ☐ new 3. $Checked b i. ☐ c", state.annotatedString.text)
        state.decreaseListLevel()
        assertEquals("1. ☐ a 2. ☐ new 3. $Checked b 4. ☐ c", state.annotatedString.text)
    }

    // The marker of the new item is longer than the one that stood below it, and the markers
    // further down grow with their number.
    @Test
    fun `new lines in a numbered list leave the caret in the last one`() {
        fun list(first: Int, boxes: String, indent: String = "") =
            boxes.mapIndexed { index, box ->
                val number = first + index
                "$indent$number. " + (if (box == ' ') "" else "[$box] ") + "item $number"
            }.joinToString("\n")

        // o for an open task, x for a checked one and a space for a plain item.
        val boxes = listOf("o ", "x ", " o", "oo", "  ", "   ", " ", "o  ", "o o ", "  o", "o x  ").map { it.replace('o', '_') }
        val lists = boxes.flatMap { b ->
            listOf(
                "one to three" to list(first = 1, boxes = b),
                "to two digits" to list(first = 8, boxes = b),
                "roman" to "1. top\n" + list(first = 1, boxes = b, indent = "    "),
            )
        }.map { (name, markdown) -> name to markdown.replace("[_]", "[ ]") }

        lists.forEach { (name, markdown) ->
            val count = markdown.lines().size
            repeat(count) { item ->
                listOf("\n", "a\nb", "a\nb\nc", "a longer line\nb\n\nc\nd").forEach { typed ->
                    val state = RichTextState()
                    state.setMarkdown(markdown)
                    val label = "$name, item $item, typed ${typed.replace('\n', '|')}:\n$markdown"
                    val texts = state.richParagraphList.map { it.contentText() }
                    val typedLines = typed.split("\n")
                    val expected = texts.take(item) + (texts[item] + typedLines[0]) +
                        typedLines.drop(1).dropLast(1) + (typedLines.last() + "!") + texts.drop(item + 1)

                    state.selection = TextRange(state.richParagraphList[item].contentEnd())
                    state.insert(typed)
                    assertEquals(state.richParagraphList[item + typedLines.lastIndex].contentEnd(), state.selection.min, label)
                    state.insert("!")

                    assertEquals(expected, state.richParagraphList.map { it.contentText() }, label)
                }
            }
        }
    }

    private fun RichParagraph.contentText(): String = children.joinToString("") { it.fullText() }

    private fun RichSpan.fullText(): String = text + children.joinToString("") { it.fullText() }

    private fun RichParagraph.contentEnd(): Int = type.startRichSpan.textRange.max + contentText().length

    @Test
    fun `several new lines at the start of a checked task keep the check with its text`() {
        listOf("\n", "\n\n", "\n\n\n").forEach { typed ->
            val state = RichTextState()
            state.setMarkdown("- [x] milk")
            state.selection = TextRange(2)

            state.insert(typed)

            assertEquals("☐  ".repeat(typed.length) + "$Checked milk", state.annotatedString.text)
        }
    }

    @Test
    fun `removing a numbered task renumbers the items below`() {
        val state = RichTextState()
        state.setMarkdown("1. [ ] a\n2. [x] b\n3. [ ] c")
        state.selection = TextRange(6)

        state.removeTaskList()

        assertEquals("a 1. $Checked b 2. ☐ c", state.annotatedString.text)
    }

    @Test
    fun `undo brings back a checked numbered task`() {
        val state = RichTextState()
        state.setMarkdown("1. [x] a\n2. b")
        state.selection = TextRange(6)

        state.toggleTaskListItemChecked()
        assertEquals("1. ☐ a 2. b", state.annotatedString.text)
        state.history.undo()

        assertEquals("1. $Checked a 2. b", state.annotatedString.text)
    }

    @Test
    fun `setting the style type of a list keeps the boxes`() {
        val state = RichTextState()
        state.setMarkdown("1. [x] a\n2. b")
        state.selection = TextRange(6)

        state.setOrderedListStyleType(OrderedListStyleType.LowerAlpha)

        assertEquals("a. $Checked a b. b", state.annotatedString.text)
    }
}
