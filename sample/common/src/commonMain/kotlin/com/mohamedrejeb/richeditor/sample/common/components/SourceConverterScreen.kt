package com.mohamedrejeb.richeditor.sample.common.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.coil3.Coil3ImageLoader
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.model.rememberRichTextState
import com.mohamedrejeb.richeditor.ui.material3.RichText

/**
 * Converts between rich text and a source format (HTML, Markdown). One side is edited at a time,
 * and the other side follows.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalRichTextApi::class)
@Composable
fun SourceConverterScreen(
    format: String,
    seed: String,
    toSource: RichTextState.() -> String,
    fromSource: RichTextState.(String) -> Unit,
    navigateBack: () -> Unit,
) {
    val state = rememberRichTextState()
    var editSource by remember { mutableStateOf(false) }
    var source by remember { mutableStateOf(seed) }
    val linkColor = MaterialTheme.colorScheme.primary

    LaunchedEffect(Unit) {
        state.config.linkColor = linkColor
        state.fromSource(seed)
    }

    LaunchedEffect(state.annotatedString, editSource) {
        if (!editSource) source = state.toSource()
    }

    SampleScaffold(
        title = format,
        navigateBack = navigateBack,
    ) { paddingValues ->
        SampleColumn(paddingValues) {
            SampleIntro("Write rich text and get $format, or write $format and see it as rich text.")

            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = !editSource,
                    onClick = { editSource = false },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                ) {
                    Text("Edit rich text")
                }
                SegmentedButton(
                    selected = editSource,
                    onClick = { editSource = true },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                ) {
                    Text("Edit $format")
                }
            }

            if (editSource) {
                SamplePanel(title = format) {
                    BasicTextField(
                        value = source,
                        onValueChange = {
                            source = it
                            state.fromSource(it)
                        },
                        textStyle = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 200.dp),
                    )
                }
                SamplePanel(title = "Rich text") {
                    RichText(
                        state = state,
                        imageLoader = Coil3ImageLoader,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            } else {
                SamplePanel(title = null) {
                    RichTextStyleRow(state = state)
                    HorizontalDivider(Modifier.padding(vertical = 12.dp))
                    SampleEditor(state, Modifier.heightIn(min = 200.dp))
                }
                OutputPanel(title = format, content = source)
            }
        }
    }
}
