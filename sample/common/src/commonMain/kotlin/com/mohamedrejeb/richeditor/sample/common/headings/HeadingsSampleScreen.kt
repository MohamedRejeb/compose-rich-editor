package com.mohamedrejeb.richeditor.sample.common.headings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.unit.dp
import com.mohamedrejeb.richeditor.model.HeadingStyle
import com.mohamedrejeb.richeditor.model.rememberRichTextState
import com.mohamedrejeb.richeditor.sample.common.components.OutputPanel
import com.mohamedrejeb.richeditor.sample.common.components.SampleColumn
import com.mohamedrejeb.richeditor.sample.common.components.SampleEditor
import com.mohamedrejeb.richeditor.sample.common.components.SampleIntro
import com.mohamedrejeb.richeditor.sample.common.components.SamplePanel
import com.mohamedrejeb.richeditor.sample.common.components.SampleScaffold

private const val SeedHtml = """
<h1>Release notes</h1>
<p>Put the caret in any paragraph and pick a level.</p>
<h2>New in 1.3.0</h2>
<p>Code blocks, automatic links and Markdown shortcuts.</p>
<h3>Fixes</h3>
<p>Headings keep their level in HTML and Markdown.</p>
"""

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HeadingsSampleScreen(navigateBack: () -> Unit) {
    val state = rememberRichTextState()

    LaunchedEffect(Unit) {
        state.setHtml(SeedHtml)
    }

    SampleScaffold(
        title = "Headings",
        navigateBack = navigateBack,
    ) { paddingValues ->
        SampleColumn(paddingValues) {
            SampleIntro("Put the caret in a paragraph and pick a level. Headings keep their level in HTML and Markdown.")

            SamplePanel(title = null) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    HeadingStyle.entries.forEach { style ->
                        FilterChip(
                            selected = state.currentHeadingStyle == style,
                            onClick = { state.setHeadingStyle(style) },
                            label = { Text(if (style == HeadingStyle.Normal) "Normal" else "H${style.level}") },
                            modifier = Modifier.focusProperties { canFocus = false },
                        )
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 12.dp))
                SampleEditor(state, Modifier.heightIn(min = 200.dp))
            }

            OutputPanel(title = "HTML", content = remember(state.annotatedString) { state.toHtml() })
            OutputPanel(title = "Markdown", content = remember(state.annotatedString) { state.toMarkdown() })
        }
    }
}
