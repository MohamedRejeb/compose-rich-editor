package com.mohamedrejeb.richeditor.sample.common.htmleditor

import androidx.compose.runtime.Composable
import com.mohamedrejeb.richeditor.sample.common.components.SourceConverterScreen

private val SeedHtml = """
<h2>Weekly update</h2>
<p>We shipped <b>code blocks</b>, <i>automatic links</i> and <u>Markdown shortcuts</u>. Read the <a href="https://mohamedrejeb.github.io/compose-rich-editor/">docs</a>.</p>
<ul>
<li>Faster typing</li>
<li>Smaller exports</li>
</ul>
<p>Call <code>state.toHtml()</code> to save it.</p>
""".trimIndent()

@Composable
fun HtmlEditorContent(navigateBack: () -> Unit) {
    SourceConverterScreen(
        format = "HTML",
        seed = SeedHtml,
        toSource = { toHtml() },
        fromSource = { setHtml(it) },
        navigateBack = navigateBack,
    )
}
