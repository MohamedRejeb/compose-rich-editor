package com.mohamedrejeb.richeditor.sample.common.undoredo

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.unit.dp
import com.mohamedrejeb.richeditor.model.rememberRichTextState
import com.mohamedrejeb.richeditor.sample.common.components.RichTextStyleButton
import com.mohamedrejeb.richeditor.sample.common.components.RichTextStyleRow
import com.mohamedrejeb.richeditor.sample.common.components.SampleColumn
import com.mohamedrejeb.richeditor.sample.common.components.SampleEditor
import com.mohamedrejeb.richeditor.sample.common.components.SampleIntro
import com.mohamedrejeb.richeditor.sample.common.components.SamplePanel
import com.mohamedrejeb.richeditor.sample.common.components.SampleScaffold

@Composable
fun UndoRedoSampleScreen(navigateBack: () -> Unit) {
    val state = rememberRichTextState()

    LaunchedEffect(Unit) {
        state.setMarkdown("Type a few words, make one **bold**, then undo.")
        state.history.clear()
    }

    SampleScaffold(
        title = "Undo and redo",
        navigateBack = navigateBack,
    ) { paddingValues ->
        SampleColumn(paddingValues) {
            SampleIntro("Every edit and every format change can be undone. Ctrl or Cmd + Z undoes, and Ctrl or Cmd + Shift + Z redoes.")

            SamplePanel(title = null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RichTextStyleButton(
                        onClick = { state.history.undo() },
                        icon = Icons.AutoMirrored.Outlined.Undo,
                        enabled = state.history.canUndo,
                    )
                    RichTextStyleButton(
                        onClick = { state.history.redo() },
                        icon = Icons.AutoMirrored.Outlined.Redo,
                        enabled = state.history.canRedo,
                    )
                    RichTextStyleRow(state = state, modifier = Modifier.weight(1f))
                }
                HorizontalDivider(Modifier.padding(vertical = 12.dp))
                SampleEditor(state, Modifier.heightIn(min = 160.dp))
                TextButton(
                    onClick = { state.history.clear() },
                    modifier = Modifier
                        .align(Alignment.End)
                        .focusProperties { canFocus = false },
                ) {
                    Text("Clear history")
                }
            }
        }
    }
}
