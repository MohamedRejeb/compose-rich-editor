package com.mohamedrejeb.richeditor.sample.common.markdowneditor

import androidx.compose.runtime.Composable
import com.mohamedrejeb.richeditor.sample.common.components.SourceConverterScreen

private val SeedMarkdown = """
## Weekly update

We shipped **code blocks**, *automatic links* and Markdown shortcuts. Read the [docs](https://mohamedrejeb.github.io/compose-rich-editor/).

- Faster typing
- Smaller exports

Call `state.toMarkdown()` to save it.
""".trimIndent()

@Composable
fun MarkdownEditorContent(navigateBack: () -> Unit) {
    SourceConverterScreen(
        format = "Markdown",
        seed = SeedMarkdown,
        toSource = { toMarkdown() },
        fromSource = { setMarkdown(it) },
        navigateBack = navigateBack,
    )
}
