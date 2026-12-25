package com.mohamedrejeb.richeditor.model

import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextBlock
import com.mohamedrejeb.richeditor.document.RichTextBlockType
import com.mohamedrejeb.richeditor.document.RichTextSpanMark
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals

/** Random edits in and around formulas: what the editor saves is what it loads. */
@OptIn(ExperimentalRichTextApi::class)
class FormulaSourceFuzzTest {

    private fun RichTextBlock.shape(): String = buildString {
        append(quote?.depth ?: 0).append('/').append(listDepth).append(' ')
        when (val type = type) {
            is RichTextBlockType.Math -> append("math(").append(type.latex).append(')')
            is RichTextBlockType.CodeBlock -> append("code ")
            is RichTextBlockType.ListItem -> append("item ")
            else -> Unit
        }
        append(text).append(' ')
        append(spans.filter { it is RichTextSpanMark.Math }.map { it.range })
        // HTML has no link in code.
        if (type !is RichTextBlockType.CodeBlock) append(spans.filter { it is RichTextSpanMark.Link }.map { it.range })
    }

    /** The formulas in this text without spaces: Markdown drops those at the edges, and one breaks up a tag. */
    private fun RichTextState.formulas(): List<String> = toRichTextDocument().blocks.flatMap { block ->
        val inText = block.spans.filterIsInstance<RichTextSpanMark.Math>().map { "in text: " + block.text.substring(it.range).filterNot(Char::isWhitespace) }
        val type = block.type
        if (type is RichTextBlockType.Math) listOf(type.latex.filterNot(Char::isWhitespace)) else inText
    }

    private fun RichTextState.shape() = toRichTextDocument().blocks.joinToString("\n") { it.shape() }

    @Test
    fun editedFormulasAreSaved() {
        repeat(500) { seed ->
            val random = Random(seed)
            val state = RichTextState().setMarkdown(
                "a \$x\$ **b \\(h\\)**\n\n$$\ny\nz\n$$\n\n1. c \\(v\\)\\(w\\)\n\n    $$\n    u\n    $$\n\n> $$\n> t\n> $$\n\n```kt\nf\n```\n\n\$g\$ d",
            )
            // HTML puts a formula in the span of the text around it.
            if (seed % 2 == 1) state.setHtml(state.toHtml())
            repeat(8) {
                val text = state.textFieldValue.text
                val at = random.nextInt(text.length + 1)
                when (random.nextInt(10)) {
                    in 0..2 -> {
                        val typed = listOf("$", "x", " ", "\\", "\n", "<").random(random)
                        state.onTextFieldValueChange(TextFieldValue(text.replaceRange(at, at, typed), TextRange(at + 1)))
                    }
                    in 3..5 -> {
                        val end = minOf(text.length, at + 1 + random.nextInt(4))
                        state.onTextFieldValueChange(TextFieldValue(text.removeRange(at, end), TextRange(at)))
                    }
                    6 -> {
                        state.selection = TextRange(at, minOf(text.length, at + 1 + random.nextInt(4)))
                        state.toggleSpanStyle(SpanStyle(fontWeight = FontWeight.Bold))
                    }
                    7 -> state.addLinkToTextRange("https://a.b", TextRange(at, minOf(text.length, at + 1 + random.nextInt(4))))
                    8 -> {
                        state.selection = TextRange(at)
                        state.addLink("l", "https://l.k")
                    }
                    else -> state.insertHtml("<p>e</p><div data-type=\"block-math\" data-latex=\"s\"></div>", at)
                }
            }
            val shape = state.shape()
            assertEquals(shape, RichTextState().setRichTextDocument(state.toRichTextDocument()).shape(), "document, seed $seed")
            assertEquals(shape, RichTextState().setHtml(state.toHtml()).shape(), "HTML, seed $seed\n${state.toHtml()}")
            // Dollar signs that are typed around a text can make it a formula when it is loaded again.
            if (state.toRichTextDocument().blocks.none { '$' in it.text }) {
                assertEquals(state.formulas(), RichTextState().setMarkdown(state.toMarkdown()).formulas(), "Markdown, seed $seed\n${state.toMarkdown()}")
            }
        }
    }
}
