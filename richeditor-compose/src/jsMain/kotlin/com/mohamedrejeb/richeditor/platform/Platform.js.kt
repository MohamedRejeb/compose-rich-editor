package com.mohamedrejeb.richeditor.platform

import androidx.compose.ui.text.TextRange
import org.w3c.dom.Element

internal actual val currentPlatform: Platform = Platform.WebJs

internal actual val usesAppleFonts: Boolean = false

internal actual fun selectInBrowser(selection: TextRange) {
    select(focusedTextField() ?: return, selection.min, selection.max)
}

/** The browser's text field that has the focus. The one of Compose is inside a shadow root. */
internal fun focusedTextField(): Element? = js(
    """
    (function() {
        var field = document.activeElement;
        while (field && field.shadowRoot && field.shadowRoot.activeElement) field = field.shadowRoot.activeElement;
        return field && field.setSelectionRange ? field : null;
    })()
    """
).unsafeCast<Element?>()

@Suppress("UNUSED_PARAMETER")
private fun select(field: Element, start: Int, end: Int) {
    js("field.setSelectionRange(start, end)")
}
