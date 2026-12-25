package com.mohamedrejeb.richeditor.clipboard

import androidx.compose.runtime.Composable
import com.mohamedrejeb.richeditor.model.RichTextState

@Composable
internal actual fun HandleClipboardEvents(
    richTextState: RichTextState,
    readOnly: Boolean,
    textField: @Composable () -> Unit,
) {
    // Nothing to handle: Desktop routes clipboard operations through the Compose framework
    textField()
}
