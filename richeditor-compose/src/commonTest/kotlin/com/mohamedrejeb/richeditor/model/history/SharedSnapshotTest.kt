package com.mohamedrejeb.richeditor.model.history

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextQuote
import com.mohamedrejeb.richeditor.model.HeadingStyle
import com.mohamedrejeb.richeditor.model.RichSpan
import com.mohamedrejeb.richeditor.model.RichSpanStyle
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.paragraph.RichParagraph
import com.mohamedrejeb.richeditor.paragraph.type.OrderedList
import com.mohamedrejeb.richeditor.paragraph.type.UnorderedList
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue

@OptIn(ExperimentalRichTextApi::class)
class SharedSnapshotTest {

    private fun paragraph(text: String): RichParagraph =
        RichParagraph().also { it.children.add(RichSpan(paragraph = it, text = text)) }

    private fun snapshot(paragraphs: List<RichParagraph>, previous: RichTextSnapshot? = null) =
        RichTextSnapshot.capture(
            paragraphs = paragraphs,
            selection = TextRange.Zero,
            composition = null,
            toAddSpanStyle = SpanStyle(),
            toAddRichSpanStyle = RichSpanStyle.Default,
            timestampMs = 0L,
            previous = previous,
        )

    private fun RichTextSnapshot.texts() = paragraphs.map { it.children.single().text }

    @Test
    fun onlyTheChangedParagraphIsCopiedAgain() {
        val live = MutableList(5) { paragraph("p$it") }
        val first = snapshot(live)
        live[2].children[0].text = "changed"
        val second = snapshot(live, first)

        for (index in listOf(0, 1, 3, 4)) assertSame(first.paragraphs[index], second.paragraphs[index])
        assertNotSame(live[2], second.paragraphs[2])
        assertEquals(listOf("p0", "p1", "p2", "p3", "p4"), first.texts())
        assertEquals(listOf("p0", "p1", "changed", "p3", "p4"), second.texts())
    }

    @Test
    fun addedAndRemovedParagraphsKeepTheOthersShared() {
        val live = MutableList(4) { paragraph("same") }
        val first = snapshot(live)
        live.add(2, paragraph("new"))
        val second = snapshot(live, first)
        assertEquals(listOf("same", "same", "new", "same", "same"), second.texts())
        live.subList(1, 4).clear()
        val third = snapshot(live, second)
        assertEquals(listOf("same", "same"), third.texts())
        live.clear()
        assertEquals(emptyList(), snapshot(live, third).texts())
    }

    @Test
    fun everyChangeOfAParagraphIsNoticed() {
        val changes = mapOf<String, (RichParagraph) -> Unit>(
            "text" to { it.children[0].text = "b" },
            "span style" to { it.children[0].spanStyle = SpanStyle(color = Color.Red) },
            "link" to { it.children[0].richSpanStyle = RichSpanStyle.Link("https://example.com") },
            "child" to { it.children[0].children.add(RichSpan(paragraph = it, parent = it.children[0], text = "c")) },
            "another span" to { it.children.add(RichSpan(paragraph = it, text = "c")) },
            "paragraph style" to { it.paragraphStyle = it.paragraphStyle.copy(textAlign = androidx.compose.ui.text.style.TextAlign.End) },
            "type" to { it.type = UnorderedList() },
            "line break" to { it.isFromLineBreak = true },
            "heading" to { it.headingStyle = HeadingStyle.H2 },
            "quote" to { it.quote = RichTextQuote() },
            "list depth" to { it.listDepth = 1 },
        )
        for ((name, change) in changes) {
            val live = paragraph("a")
            val copy = live.deepCopy()
            assertTrue(live.isSameAsCopy(copy), name)
            change(live)
            assertFalse(live.isSameAsCopy(copy), name)
            assertTrue(live.isSameAsCopy(live.deepCopy()), name)
        }
    }

    @Test
    fun theStartNumberOfAListIsNoticed() {
        val live = paragraph("a").also { it.type = OrderedList(number = 3, startFrom = 1) }
        val copy = live.deepCopy()
        live.type = OrderedList(number = 3, startFrom = 3)
        assertFalse(live.isSameAsCopy(copy))
    }

    @Test
    fun undoAndRedoGiveBackEveryStepOfRandomEdits() {
        repeat(8) { seed ->
            val random = Random(seed)
            val state = RichTextState().setMarkdown(
                "# Title\n\nSome **bold** text\n\n- one\n- two\n    - three\n\n1. first\n2. second\n\n> quoted\n\n```kotlin\nval a = 1\n```\n\nend"
            )
            fun content() = state.toHtml() + "\n" + state.toMarkdown() + "\n" + state.annotatedString.text
            val steps = mutableListOf(content())
            // Each edit is a step of its own.
            repeat(30) {
                val length = state.annotatedString.length
                val a = random.nextInt(length + 1)
                val b = (a + random.nextInt(12)).coerceAtMost(length)
                state.selection = TextRange(a, b)
                state.history.sealPendingGroup()
                when (random.nextInt(8)) {
                    0, 1 -> state.addTextAfterSelection("xy")
                    2 -> state.toggleSpanStyle(SpanStyle(color = Color.Red))
                    3 -> state.toggleUnorderedList()
                    4 -> state.toggleOrderedList()
                    5 -> state.setHeadingStyle(HeadingStyle.entries.random(random))
                    6 -> state.removeSelectedText()
                    else -> state.addTextAfterSelection("\n")
                }
                val now = content()
                if (now != steps.last()) steps += now
            }
            val seen = mutableListOf(content())
            while (state.history.canUndo) { state.history.undo(); if (content() != seen.last()) seen += content() }
            assertEquals(steps.reversed(), seen, "undo, seed $seed")
            val again = mutableListOf(content())
            while (state.history.canRedo) { state.history.redo(); if (content() != again.last()) again += content() }
            assertEquals(steps, again, "redo, seed $seed")
        }
    }
}
