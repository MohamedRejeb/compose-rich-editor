package com.mohamedrejeb.richeditor.sample.common.richeditor

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.model.rememberRichTextState
import com.mohamedrejeb.richeditor.sample.common.components.RichTextStyleRow
import com.mohamedrejeb.richeditor.sample.common.components.SampleColumn
import com.mohamedrejeb.richeditor.sample.common.components.SampleEditor
import com.mohamedrejeb.richeditor.sample.common.components.SampleIntro
import com.mohamedrejeb.richeditor.sample.common.components.SamplePanel
import com.mohamedrejeb.richeditor.sample.common.components.SampleScaffold
import com.mohamedrejeb.richeditor.ui.material3.OutlinedRichTextEditor
import com.mohamedrejeb.richeditor.ui.material3.RichText
import com.mohamedrejeb.richeditor.ui.material3.RichTextEditor

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RichEditorScreen(
    navigateBack: () -> Unit
) {
    val basicRichTextState = rememberRichTextState()
    val richTextState = rememberRichTextState()
    val outlinedRichTextState = rememberRichTextState()

    LaunchedEffect(Unit) {
        basicRichTextState.setMarkdown("**BasicRichTextEditor** has no decoration, so it fits any design.")
        richTextState.setMarkdown("**RichTextEditor** is the *filled* Material 3 text field.")
        outlinedRichTextState.setMarkdown("**OutlinedRichTextEditor** is the *outlined* one.")
    }

    SampleScaffold(
        title = "Editors",
        navigateBack = navigateBack,
    ) { paddingValues ->
        SampleColumn(paddingValues) {
            SampleIntro("Three editors with the same toolbar. RichText shows the filled editor's content, read-only.")

            EditorPanel("BasicRichTextEditor", basicRichTextState) {
                SampleEditor(basicRichTextState, Modifier.heightIn(min = 48.dp))
            }

            EditorPanel("RichTextEditor", richTextState) {
                RichTextEditor(
                    state = richTextState,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            EditorPanel("OutlinedRichTextEditor", outlinedRichTextState) {
                OutlinedRichTextEditor(
                    state = outlinedRichTextState,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            SamplePanel(title = "RichText") {
                RichText(
                    state = richTextState,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun EditorPanel(
    title: String,
    state: RichTextState,
    editor: @Composable () -> Unit,
) {
    SamplePanel(title = title) {
        RichTextStyleRow(
            state = state,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        editor()
    }
}
