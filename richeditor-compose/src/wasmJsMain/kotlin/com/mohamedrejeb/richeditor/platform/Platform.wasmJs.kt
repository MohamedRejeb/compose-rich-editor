package com.mohamedrejeb.richeditor.platform

import androidx.compose.ui.text.TextRange

internal actual val currentPlatform: Platform = Platform.WebWasm

internal actual val usesAppleFonts: Boolean = false

internal actual fun selectInBrowser(selection: TextRange) = selectInFocusedField(selection.min, selection.max)

// The text field of Compose is inside a shadow root.
@OptIn(ExperimentalWasmJsInterop::class)
private fun selectInFocusedField(start: Int, end: Int) {
    js(
        """
        var field = document.activeElement;
        while (field && field.shadowRoot && field.shadowRoot.activeElement) field = field.shadowRoot.activeElement;
        if (field && field.setSelectionRange) field.setSelectionRange(start, end);
        """
    )
}
