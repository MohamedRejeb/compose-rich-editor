package com.mohamedrejeb.richeditor.document

import com.mohamedrejeb.richeditor.paragraph.type.Checked
import androidx.compose.ui.text.TextRange
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichTextFeature
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.paragraph.type.assertTask
import kotlin.test.Test
import kotlin.test.assertEquals

/** Issue 126: a task is a [RichTextBlockType.ListItem] with a checked state, in the document and in the editor. */
@OptIn(ExperimentalRichTextApi::class)
class TaskListDocumentTest {

    @Test
    fun `task items encode to list items with a checked state`() {
        val state = RichTextState().apply { setMarkdown("- [ ] a\n  - [x] b\n- c") }

        val blocks = state.toRichTextDocument().blocks

        assertEquals(
            listOf(
                RichTextBlock(text = "a", type = RichTextBlockType.ListItem(ordered = false, checked = false)),
                RichTextBlock(text = "b", type = RichTextBlockType.ListItem(ordered = false, checked = true, indent = 1)),
                RichTextBlock(text = "c", type = RichTextBlockType.ListItem(ordered = false)),
            ),
            blocks,
        )
    }

    @Test
    fun `list items with a checked state decode to tasks`() {
        val document = RichTextDocument(
            blocks = listOf(
                RichTextBlock(text = "a", type = RichTextBlockType.ListItem(ordered = false, checked = true)),
                RichTextBlock(text = "b", type = RichTextBlockType.ListItem(ordered = false, checked = false, indent = 2)),
            ),
        )

        val state = RichTextState().setRichTextDocument(document)

        val first = assertTask(state.richParagraphList[0].type)
        val second = assertTask(state.richParagraphList[1].type)
        assertEquals(true, first.checked)
        assertEquals(1, first.level)
        assertEquals(false, second.checked)
        assertEquals(3, second.level)
        assertEquals("$Checked a ☐ b", state.annotatedString.text)
    }

    @Test
    fun `the document round trip is the identity`() {
        val state = RichTextState().apply {
            setMarkdown("1. one\n2. two\n\n- [x] **done**\n  - [ ] todo\n- plain\n\n3. three")
        }

        val document = state.toRichTextDocument()
        val rebuilt = RichTextState().setRichTextDocument(document)

        assertEquals(document, rebuilt.toRichTextDocument())
        assertEquals(state.annotatedString.text, rebuilt.annotatedString.text)
    }

    @Test
    fun `a task item ends the numbering of the ordered list around it`() {
        val document = RichTextDocument(
            blocks = listOf(
                RichTextBlock(text = "a", type = RichTextBlockType.ListItem(ordered = true)),
                RichTextBlock(text = "b", type = RichTextBlockType.ListItem(ordered = false, checked = false)),
                RichTextBlock(text = "c", type = RichTextBlockType.ListItem(ordered = true)),
            ),
        )

        val state = RichTextState().setRichTextDocument(document)

        assertEquals("1. a ☐ b 1. c", state.annotatedString.text)
        assertEquals(document, state.toRichTextDocument())
    }

    @Test
    fun `a numbered task keeps its number`() {
        val document = RichTextDocument(
            blocks = listOf(
                RichTextBlock(text = "a", type = RichTextBlockType.ListItem(ordered = true, startNumber = 3, checked = true)),
                RichTextBlock(text = "b", type = RichTextBlockType.ListItem(ordered = true, checked = false)),
                RichTextBlock(text = "c", type = RichTextBlockType.ListItem(ordered = true)),
            ),
        )

        val state = RichTextState().setRichTextDocument(document)

        assertEquals("3. $Checked a 4. ☐ b 5. c", state.annotatedString.text)
        assertEquals(document, state.toRichTextDocument())
    }

    @Test
    fun `a part of the document keeps the checked state`() {
        val state = RichTextState().apply { setMarkdown("- [x] a\n- [ ] b\n- [x] c") }
        val start = state.annotatedString.text.indexOf("☐")

        val blocks = state.toRichTextDocument(TextRange(start, state.annotatedString.text.length)).blocks

        assertEquals(listOf(false, true), blocks.map { (it.type as RichTextBlockType.ListItem).checked })
    }

    @Test
    fun `without the feature a task loads as a plain list item`() {
        val state = RichTextState().apply {
            config.features = RichTextFeature.All - RichTextFeature.TaskList
        }

        state.setRichTextDocument(
            RichTextDocument(
                blocks = listOf(
                    RichTextBlock(text = "a", type = RichTextBlockType.ListItem(ordered = false, checked = true)),
                    RichTextBlock(text = "b", type = RichTextBlockType.ListItem(ordered = false)),
                ),
            )
        )

        assertEquals(
            listOf(RichTextBlockType.ListItem(ordered = false), RichTextBlockType.ListItem(ordered = false)),
            state.toRichTextDocument().blocks.map { it.type },
        )
    }

    @Test
    fun `a task needs the feature of its list too`() {
        val state = RichTextState().apply { config.features = setOf(RichTextFeature.TaskList) }

        state.setMarkdown("- [x] a\n- b")

        assertEquals(
            listOf(RichTextBlockType.Paragraph, RichTextBlockType.Paragraph),
            state.toRichTextDocument().blocks.map { it.type },
        )
    }
}
