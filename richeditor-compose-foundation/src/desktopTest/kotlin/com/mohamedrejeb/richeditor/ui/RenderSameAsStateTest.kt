@file:OptIn(ExperimentalRichTextApi::class)

package com.mohamedrejeb.richeditor.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.unit.sp
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.CodeBlockTokenCache
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.model.render
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals

/** With the look of `state.config`, a composable draws what 1.x draws, for every mix of blocks and marks. */
class RenderSameAsStateTest {

    private val blocks = listOf(
        "plain text", "# Title with *italic*", "### Small **bold**", "- one\n- two\n    - nested `code`",
        "1. a\n2. b [link](https://a.b) **bold *both***\n\n    ```\n    in item\n    ```", "> quote with ~~strike~~\n>\n> > deeper",
        "```kotlin\nval a = 1\nfun b() = 2\n```", "---", "- [x] done\n- [ ] open", "| a | b |\n|---|---|\n| 1 | 2 |",
        "text with `code` and [`code link`](https://a.b)", "$$\nx^2\n$$", "> - list in quote\n>   more",
    )

    private fun AnnotatedString.look(): List<Any?> = text.indices.map { i ->
        val span = spanStyles.filter { i in it.start until it.end }.fold(SpanStyle()) { all, it -> all.merge(it.item) }
        // Left out or transparent is the same drawing.
        val background = span.background.takeIf { it != Color.Transparent } ?: Color.Unspecified
        span.copy(background = background) to paragraphStyles.first { i in it.start until it.end }.item
    }

    @Test
    fun `every pair and many random mixes`() {
        val random = Random(1)
        val mixes = blocks.flatMap { a -> blocks.map { b -> listOf(a, b) } } + List(300) { List(6) { blocks.random(random) } }
        mixes.forEach { mix ->
            val markdown = mix.joinToString("\n\n")
            val state = RichTextState().setMarkdown(markdown)
            val rendered = state.render(state.config, CodeBlockTokenCache()) { _, _ -> 0.sp }.text
            assertEquals(state.annotatedString.text, rendered.text)
            val expected = state.annotatedString.look()
            rendered.look().forEachIndexed { i, look -> assertEquals(expected[i], look, "at $i of ${rendered.text}\n--- from\n$markdown") }
        }
    }
}
