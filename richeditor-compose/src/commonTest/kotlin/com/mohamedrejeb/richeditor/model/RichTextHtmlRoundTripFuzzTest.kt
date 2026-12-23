package com.mohamedrejeb.richeditor.model

import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.QuoteCounters
import com.mohamedrejeb.richeditor.paragraph.depthInItem
import com.mohamedrejeb.richeditor.paragraph.isDivider
import com.mohamedrejeb.richeditor.paragraph.nesting
import com.mohamedrejeb.richeditor.paragraph.type.DefaultParagraph
import com.mohamedrejeb.richeditor.paragraph.type.OrderedList
import com.mohamedrejeb.richeditor.paragraph.type.UnorderedListStyleType
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.fail

/**
 * Fuzz round 3: HTML export round-trip stability. Builds documents through random edits
 * and style toggles, then checks: toHtml() must not crash, setHtml(toHtml()) must
 * preserve the visible text, and toHtml -> setHtml -> toHtml must be idempotent (one
 * normalization pass allowed). Distinct failure classes get deterministic pins in
 * RichTextStateCorruptionCollectionTest.
 */
@OptIn(ExperimentalRichTextApi::class)
class RichTextHtmlRoundTripFuzzTest {

    @Test
    fun `html export round trip must preserve text and be idempotent`() {
        val scenarios = 1000
        val stepsPerScenario = 12

        for (seed in 0 until scenarios) {
            val random = Random(seed)
            val opLog = mutableListOf<String>()
            val state = RichTextState()

            fun letters(count: Int): String =
                buildString { repeat(count) { append('a' + random.nextInt(26)) } }

            fun finding(message: String): Nothing =
                fail(
                    buildString {
                        appendLine("Round-trip finding, seed=$seed")
                        appendLine(message)
                        appendLine("Op log (${opLog.size} ops):")
                        opLog.forEach { appendLine("  $it") }
                    },
                )

            try {
                when (random.nextInt(13)) {
                    12 -> state.setHtml(
                        "<ol><li>aa<blockquote><ul><li>bb</li></ul><blockquote><p>cc</p><ol><li>dd</li></ol></blockquote><p>ee</p>" +
                            "</blockquote></li><li>ff</li></ol>",
                    )
                    11 -> state.setHtml(
                        "<ol><li>aa<blockquote><p>bb<br>cc</p><ul><li>dd<br>ee</li><li>ff</li></ul></blockquote><p>gg</p></li>" +
                            "<li>hh</li></ol>",
                    )
                    10 -> state.setHtml(
                        "<ol><li>aa<p>bb</p><ul><li>cc<pre><code>dd</code></pre></li></ul><p>ee</p></li><li>ff<br>ii<hr>" +
                            "<blockquote><p>gg</p></blockquote></li></ol><p>hh</p>",
                    )
                    9 -> state.setHtml("<p>aa</p><hr><hr><ul><li>bb</li></ul><hr><blockquote><p>cc</p><hr></blockquote><h2>dd</h2>")
                    8 -> state.setHtml(
                        "<ol><li>aa</li></ol><blockquote><ol><li>bb<br>cc</li><li>dd</li></ol><blockquote><p>ee</p></blockquote>" +
                            "<p>ff</p></blockquote><blockquote><p>gg</p></blockquote><ol><li>hh</li></ol>",
                    )
                    0 -> state.setText("plain text content here")
                    1 -> state.setMarkdown("- item one\n- item two")
                    2 -> state.setMarkdown("1. first\n2. second\n3. third")
                    3 -> state.setHtml("<p>before <b>bold</b> after</p><p>second paragraph</p>")
                    4 -> Unit
                    // #734 shape: ordered items with continuation text and blank lines
                    5 -> state.setMarkdown(
                        "intro line\n\n1. first title\ncontinuation text here\n\n" +
                            "2. second title\n\n3. third title\nmore continuation",
                    )
                    // Items with a line break, which the editor keeps as paragraphs of their own
                    7 -> state.setHtml(
                        "<ol><li>aa</li><li>bb<br>cc</li><li>dd</li></ol><ul><li>ee<br>ff</li></ul><ol><li>gg</li></ol>",
                    )
                    // #736 shape: nested list levels (built via the level API below)
                    6 -> {
                        state.setMarkdown("1. aa\n2. bb\n3. cc\n4. dd\n5. ee")
                        val t = state.textFieldValue.text
                        state.onTextFieldValueChange(TextFieldValue(t, TextRange(t.indexOf("cc") + 1)))
                        state.increaseListLevel()
                        val t2 = state.textFieldValue.text
                        state.onTextFieldValueChange(TextFieldValue(t2, TextRange(t2.indexOf("dd") + 1)))
                        state.increaseListLevel()
                        state.increaseListLevel()
                    }
                }
                opLog += "init text=${state.textFieldValue.text.replace('\n', '|')}"

                repeat(stepsPerScenario) {
                    val text = state.textFieldValue.text
                    // Now and then the user puts the caret somewhere else.
                    if (random.nextInt(5) == 0) state.selection = TextRange(random.nextInt(text.length + 1))
                    val caret = state.selection.min.coerceIn(0, text.length)

                    when (random.nextInt(13)) {
                        in 0..3 -> {
                            val ch = 'a' + random.nextInt(26)
                            opLog += "type '$ch'@$caret"
                            state.onTextFieldValueChange(
                                TextFieldValue(
                                    text.substring(0, caret) + ch + text.substring(caret),
                                    TextRange(caret + 1),
                                ),
                            )
                        }

                        4 -> {
                            opLog += "space@$caret"
                            state.onTextFieldValueChange(
                                TextFieldValue(
                                    text.substring(0, caret) + ' ' + text.substring(caret),
                                    TextRange(caret + 1),
                                ),
                            )
                        }

                        5 -> {
                            opLog += "newline@$caret"
                            state.onTextFieldValueChange(
                                TextFieldValue(
                                    text.substring(0, caret) + '\n' + text.substring(caret),
                                    TextRange(caret + 1),
                                ),
                            )
                        }

                        in 6..7 -> {
                            if (text.isNotEmpty()) {
                                val a = random.nextInt(text.length)
                                val b = (a + 1 + random.nextInt(text.length - a)).coerceAtMost(text.length)
                                opLog += "style[$a,$b]"
                                state.onTextFieldValueChange(TextFieldValue(text, TextRange(a, b)))
                                when (random.nextInt(4)) {
                                    0 -> state.toggleSpanStyle(SpanStyle(fontWeight = FontWeight.Bold))
                                    1 -> state.toggleSpanStyle(SpanStyle(fontStyle = FontStyle.Italic))
                                    2 -> state.toggleCodeSpan()
                                    3 -> state.addLinkToSelection("https://example.com/${letters(4)}")
                                }
                            }
                        }

                        8, in 10..12 -> {
                            if (text.isNotEmpty() && random.nextInt(3) == 0) {
                                val a = random.nextInt(text.length)
                                val b = a + random.nextInt(text.length - a + 1)
                                opLog += "select[$a,$b]"
                                state.selection = TextRange(a, b)
                            }
                            when (random.nextInt(10)) {
                                9 -> {
                                    opLog += "insertHtml@$caret"
                                    val pasted = listOf(
                                        "<hr>",
                                        "<p>xx</p><hr><p>yy</p>",
                                        "<p>xx</p><p>yy</p>",
                                        "<ul><li>xx</li><li>yy</li></ul>",
                                        "<blockquote><p>xx</p><p>yy</p></blockquote>",
                                    )
                                    state.insertHtml(pasted[random.nextInt(pasted.size)], caret)
                                }
                                8 -> {
                                    opLog += "insertDivider"
                                    state.insertDivider()
                                }
                                6, 7 -> {
                                    opLog += "toggleQuote"
                                    state.toggleQuote()
                                }
                                0 -> {
                                    opLog += "toggleUnorderedList"
                                    state.toggleUnorderedList()
                                }
                                1 -> {
                                    opLog += "toggleOrderedList"
                                    state.toggleOrderedList()
                                }
                                4 -> {
                                    opLog += "toggleTaskList"
                                    state.toggleTaskList()
                                }
                                5 -> {
                                    opLog += "toggleTaskListItemChecked"
                                    state.toggleTaskListItemChecked()
                                }
                                2 -> {
                                    opLog += "increaseListLevel"
                                    state.increaseListLevel()
                                }
                                else -> {
                                    opLog += "decreaseListLevel"
                                    state.decreaseListLevel()
                                }
                            }
                        }

                        else -> {
                            if (text.length >= 2) {
                                val a = random.nextInt(text.length)
                                val b = (a + 1 + random.nextInt((text.length - a).coerceAtMost(5)))
                                    .coerceAtMost(text.length)
                                opLog += "delete[$a,$b)"
                                state.onTextFieldValueChange(
                                    TextFieldValue(text.removeRange(a, b), TextRange(a)),
                                )
                            }
                        }
                    }
                }

                val text0 = state.textFieldValue.text
                val html1 = state.toHtml()
                val dividers = state.richParagraphList.count { it.isDivider }
                if (state.styledRichSpanList.count { it.richSpanStyle is DividerSpanStyle } != dividers)
                    finding("a divider is drawn where none is:\n  $html1")
                state.richParagraphList.forEach {
                    if (it.isDivider && (it.children.size != 1 || it.children[0].text != "---" || it.type !is DefaultParagraph))
                        finding("a divider is not alone in its paragraph:\n  $html1")
                }

                // The numbers are those that the kinds and the places of the paragraphs give, after each kind of edit.
                val counters = QuoteCounters()
                state.richParagraphList.forEachIndexed { index, paragraph ->
                    counters.crossEdge(state.richParagraphList, index)
                    counters.endLists(paragraph)
                    val type = paragraph.type as? OrderedList ?: return@forEachIndexed
                    val above = counters.counters[type.level]
                    val number = above?.let { type.restartNumberAfter(it) ?: (it + 1) } ?: type.startFrom
                    if (type.number != number) finding("item $index has ${type.number}, not $number:\n  text=$text0\n  html=$html1")
                    counters.counters[type.level] = type.number
                }
                val loaded = RichTextState().setRichTextDocument(state.toRichTextDocument())
                if (loaded.textFieldValue.text != text0)
                    finding("the document has another text:\n  before=$text0\n  after =${loaded.textFieldValue.text}\n  html=$html1")

                val state2 = RichTextState()
                state2.setHtml(html1)
                val text1 = state2.textFieldValue.text
                if (text1 != text0) {
                    finding(
                        "round-trip changed the visible text:\n" +
                            "  before=\"${text0.replace("\n", "\\n")}\"\n" +
                            "  after =\"${text1.replace("\n", "\\n")}\"\n" +
                            "  html  =$html1",
                    )
                }

                // The editor has every block where the export puts it.
                val (places, places2) = listOf(state, state2).map { edited ->
                    edited.richParagraphList.map { maxOf(it.nesting, it.depthInItem) to it.quote?.depth }
                }
                if (places2 != places)
                    finding("round-trip moved a block:\n  before=$places\n  after =$places2\n  html  =$html1")

                val html2 = state2.toHtml()
                val state3 = RichTextState()
                state3.setHtml(html2)
                val html3 = state3.toHtml()
                if (html3 != html2) {
                    finding(
                        "html round-trip is not idempotent:\n  html2=$html2\n  html3=$html3",
                    )
                }
            } catch (t: Throwable) {
                if (t is AssertionError) throw t
                // Edit-pipeline crashes (tree/text desync families) are already pinned
                // by Issue716StringIndexFuzzTest and RichTextEditCorruptionFuzzTest;
                // this harness hunts the export surface, so skip the scenario when the
                // crash came from onTextFieldValueChange.
                val isKnownEditPipelineCrash = t is IndexOutOfBoundsException &&
                    t.stackTraceToString().contains("onTextFieldValueChange")
                if (!isKnownEditPipelineCrash) {
                    finding("CRASH: ${t.stackTraceToString()}")
                }
            }
        }
    }
}
