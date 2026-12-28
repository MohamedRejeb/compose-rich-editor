package com.mohamedrejeb.richeditor.clipboard

import androidx.compose.runtime.Composable
import com.mohamedrejeb.richeditor.model.RichTextState

@Composable
internal actual fun HandleClipboardEvents(
    richTextState: RichTextState,
    readOnly: Boolean,
    maxLength: Int,
    textField: @Composable () -> Unit,
) {
    // Nothing to handle: Android routes clipboard operations through the Compose framework
    textField()
}

@Composable
internal actual fun OutsideOfClipboardEvents(content: @Composable () -> Unit) {
    content()
}
