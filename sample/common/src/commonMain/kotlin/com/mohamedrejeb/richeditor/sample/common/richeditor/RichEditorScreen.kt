package com.mohamedrejeb.richeditor.sample.common.richeditor

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.unit.dp
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.model.rememberRichTextState
import com.mohamedrejeb.richeditor.sample.common.components.RichTextStyleRow
import com.mohamedrejeb.richeditor.sample.common.components.SampleIntro
import com.mohamedrejeb.richeditor.sample.common.components.SamplePanel
import com.mohamedrejeb.richeditor.sample.common.components.SampleScaffold
import com.mohamedrejeb.richeditor.ui.BasicRichTextEditor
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
        LazyColumn(
            contentPadding = PaddingValues(
                start = 20.dp,
                end = 20.dp,
                top = paddingValues.calculateTopPadding(),
                bottom = paddingValues.calculateBottomPadding() + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.ime),
        ) {
            item {
                SampleIntro("Three editors with the same toolbar. RichText shows the filled editor's content, read-only.")
            }

            item {
                EditorPanel("BasicRichTextEditor", basicRichTextState) {
                    BasicRichTextEditor(
                        state = basicRichTextState,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                    )
                }
            }

            item {
                EditorPanel("RichTextEditor", richTextState) {
                    RichTextEditor(
                        state = richTextState,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            item {
                EditorPanel("OutlinedRichTextEditor", outlinedRichTextState) {
                    OutlinedRichTextEditor(
                        state = outlinedRichTextState,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            item {
                SamplePanel(title = "RichText") {
                    RichText(
                        state = richTextState,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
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
