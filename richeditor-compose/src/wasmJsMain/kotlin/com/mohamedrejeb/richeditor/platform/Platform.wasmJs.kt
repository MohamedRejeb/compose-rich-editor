package com.mohamedrejeb.richeditor.platform

import androidx.compose.ui.text.TextRange
import org.w3c.dom.Element

internal actual val currentPlatform: Platform = Platform.WebWasm

internal actual val usesAppleFonts: Boolean = false

internal actual fun selectInBrowser(selection: TextRange) {
    select(focusedTextField() ?: return, selection.min, selection.max)
}

/** The browser's text field that has the focus. The one of Compose is inside a shadow root. */
@OptIn(ExperimentalWasmJsInterop::class)
internal fun focusedTextField(): Element? = js(
    """
    (function() {
        var field = document.activeElement;
        while (field && field.shadowRoot && field.shadowRoot.activeElement) field = field.shadowRoot.activeElement;
        return field && field.setSelectionRange ? field : null;
    })()
    """
)

@Suppress("UNUSED_PARAMETER")
@OptIn(ExperimentalWasmJsInterop::class)
private fun select(field: Element, start: Int, end: Int) {
    js("field.setSelectionRange(start, end)")
}
