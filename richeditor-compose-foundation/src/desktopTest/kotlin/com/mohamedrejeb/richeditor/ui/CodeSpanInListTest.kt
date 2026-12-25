package com.mohamedrejeb.richeditor.ui

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.utils.getBoundingBoxes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** The background of code that wraps inside a list item leaves the indent of the item free. */
@OptIn(ExperimentalTestApi::class, ExperimentalRichTextApi::class)
class CodeSpanInListTest {

    private val code = "val sorted = items.sortedBy { it.name }.take(20)"

    private val documents = listOf(
        "<p>Text $CODE end</p>",
        "<ul><li>Text $CODE end</li></ul>",
        "<ol><li>Text $CODE end</li></ol>",
        "<ul><li>Text<ul><li>Text $CODE end</li></ul></li></ul>",
        "<blockquote><p>Text $CODE end</p></blockquote>",
        "<p style=\"text-align: center\">Text $CODE end</p>",
        "<p style=\"text-align: right\">Text $CODE end</p>",
    ).map { it.replace(CODE, "<code>$code</code>") }

    /** Lays [html] out in the editor and in read-only text. */
    private fun layoutsOf(html: String, check: (RichTextState, TextLayoutResult) -> Unit) {
        listOf(true, false).forEach { isEditor ->
            runDesktopComposeUiTest {
                val state = RichTextState().apply { setHtml(html) }
                var layout: TextLayoutResult? = null
                setContent {
                    val modifier = Modifier.width(220.dp)
                    if (isEditor) BasicRichTextEditor(state, modifier, onTextLayout = { layout = it })
                    else BasicRichText(state, modifier, onTextLayout = { layout = it })
                }
                waitForIdle()
                check(state, assertNotNull(layout))
            }
        }
    }

    @Test
    fun `each line of the background starts at its first character`() = documents.forEach { html ->
        layoutsOf(html) { state, layout ->
            val start = state.annotatedString.text.indexOf(code)
            val boxes = layout.getBoundingBoxes(start, start + code.length)
            assertTrue(boxes.size > 1, html)

            val firstLine = layout.getLineForOffset(start)
            boxes.forEachIndexed { index, box ->
                val first = maxOf(start, layout.getLineStart(firstLine + index))
                assertEquals(layout.getBoundingBox(first).left, box.left, 0.5f, "$html, line $index")
            }
        }
    }

    @Test
    fun `a line that starts with right to left text is covered`() {
        val hebrew = "\u05D0".repeat(16)
        val code = "${"b".repeat(16)} $hebrew ${"c".repeat(16)}"
        layoutsOf("<ul><li>Text <code>$code</code> end</li></ul>") { state, layout ->
            val start = state.annotatedString.text.indexOf(code)
            val offset = start + code.indexOf(hebrew)
            val line = layout.getLineForOffset(offset)
            assertEquals(offset, layout.getLineStart(line))

            val box = layout.getBoundingBoxes(start, start + code.length).single { it.top == layout.getLineTop(line) }
            assertEquals(layout.getBoundingBox(offset + hebrew.lastIndex).left, box.left, 0.5f)
        }
    }

    @Test
    fun `the box of several whole items goes over the full width`() =
        layoutsOf("<ul><li>$code</li><li>$code</li></ul>") { state, layout ->
            val box = layout.getBoundingBoxes(0, state.annotatedString.length, flattenForFullParagraphs = true).single()
            assertEquals(0f to layout.size.width.toFloat(), box.left to box.right)
        }

    @Test
    fun `one background for whole lines starts at the indent`() =
        listOf("ul", "ol", "blockquote").forEach { tag ->
            val item = if (tag == "blockquote") "p" else "li"
            // Only one of the words fits on a line, so the code has the second and the third.
            val words = listOf("a", "b", "c").map { it.repeat(16) }
            val code = "${words[1]} ${words[2]}"
            layoutsOf("<p>Above</p><$tag><$item>Above</$item><$item>${words[0]} <code>$code</code></$item></$tag><p>Below</p>") { state, layout ->
                val start = state.annotatedString.text.indexOf(code)
                assertEquals(start, layout.getLineStart(layout.getLineForOffset(start)), tag)

                val box = layout.getBoundingBoxes(start, start + code.length, flattenForFullParagraphs = true).single()
                assertEquals(layout.getBoundingBox(start).left, box.left, 0.5f, tag)
                assertEquals(layout.size.width.toFloat(), box.right, tag)
            }
        }

    @Test
    fun `the bounds of a whole paragraph leave out its smallest indent`() {
        val hebrew = "\u05D0\u05D0\u05D0\u05D0 ".repeat(20).trim()
        val latin = "aaaa ".repeat(20).trim()
        listOf(
            Triple(latin, TextIndent(10.sp, 30.sp), 10f to 220f),
            Triple(latin, TextIndent(30.sp, 1.em), 20f to 220f),
            Triple(latin, null, 0f to 220f),
            Triple(hebrew, TextIndent(10.sp, 30.sp), 0f to 220f),
        ).forEach { (text, indent, expected) ->
            runDesktopComposeUiTest {
                var layout: TextLayoutResult? = null
                setContent {
                    BasicText(
                        text,
                        Modifier.width(220.dp),
                        style = TextStyle(fontSize = 20.sp, textIndent = indent, textDirection = TextDirection.Content, textAlign = TextAlign.Start),
                        onTextLayout = { layout = it },
                    )
                }
                val box = assertNotNull(layout).getBoundingBoxes(0, text.length, flattenForFullParagraphs = true).single()
                assertEquals(expected, box.left to box.right, "$indent")
            }
        }
    }

    private companion object {
        const val CODE = "{code}"
    }
}
