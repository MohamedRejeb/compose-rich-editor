package com.mohamedrejeb.richeditor.sample.common.expandable

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.rememberRichTextState
import com.mohamedrejeb.richeditor.sample.common.components.SampleColumn
import com.mohamedrejeb.richeditor.sample.common.components.SampleIntro
import com.mohamedrejeb.richeditor.sample.common.components.SamplePanel
import com.mohamedrejeb.richeditor.sample.common.components.SampleScaffold
import com.mohamedrejeb.richeditor.ui.material3.ExpandableRichText

private val longPlainHtml = """
<p>Composable functions are the building blocks of Jetpack Compose. They describe a piece of UI by
emitting nodes into the layout tree, and they recompose whenever the state they read changes. Once
you internalize that mental model, the rest of the framework, modifiers, slots and effects, falls
into place. Keep your composables small, free of side effects, and built around state hoisting so
the surrounding code can drive their behaviour.</p>
""".trimIndent()

private val shortHtml = """
<p>This paragraph fits in three lines, so there is nothing to expand.</p>
""".trimIndent()

private val longRichHtml = """
<p><b>Compose Rich Editor</b> keeps <i>span styles</i> and links like
<a href="https://github.com/MohamedRejeb/compose-rich-editor">the project repo</a> when it shortens
text. Use <b><i>ExpandableRichText</i></b> for posts, comments and bios. It does not draw code span
pills, list markers or paragraph backgrounds yet, so a full Markdown viewer should use RichText.</p>
""".trimIndent()

@Composable
fun ExpandableTextSampleScreen(navigateBack: () -> Unit) {
    SampleScaffold(
        title = "Expandable text",
        navigateBack = navigateBack,
    ) { paddingValues ->
        SampleColumn(paddingValues) {
            SampleIntro("Long text shows three lines and a See more link. Tap it to expand, and See less to collapse.")
            ExpandablePanel(title = "Long text", html = longPlainHtml)
            ExpandablePanel(title = "Short text", html = shortHtml)
            ExpandablePanel(title = "Styled text", html = longRichHtml)
        }
    }
}

@OptIn(ExperimentalRichTextApi::class)
@Composable
private fun ExpandablePanel(
    title: String,
    html: String,
) {
    val state = rememberRichTextState()
    var expanded by rememberSaveable(html) { mutableStateOf(false) }
    val linkColor = MaterialTheme.colorScheme.primary

    LaunchedEffect(html) {
        state.config.linkColor = linkColor
        state.setHtml(html)
    }

    SamplePanel(title = title) {
        ExpandableRichText(
            state = state,
            expanded = expanded,
            onExpandedChange = { expanded = it },
            collapsedMaxLines = 3,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
