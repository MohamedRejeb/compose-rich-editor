package com.mohamedrejeb.richeditor.clipboard

import androidx.compose.runtime.Composable
import com.mohamedrejeb.richeditor.model.RichTextState

/**
 * Registers platform-specific clipboard event handlers for keyboard shortcuts (Ctrl+C/V/X) in the text field that
 * [textField] holds.
 *
 * On web platforms (JS/WasmJS), the browser handles Ctrl+C/V/X at the DOM level,
 * bypassing Compose's [Clipboard] interface. This intercepts those DOM clipboard
 * events to handle rich text copy/paste with HTML formatting. The handlers write through the
 * public mutators, outside the InputTransformation, so [readOnly] has to be honored here:
 * a read-only editor can be copied from, never pasted into or cut from. The same goes for [maxLength].
 *
 * On native platforms (Android/iOS/Desktop), this is a no-op since the OS routes clipboard
 * operations through the Compose framework.
 */
@Composable
internal expect fun HandleClipboardEvents(
    richTextState: RichTextState,
    readOnly: Boolean,
    maxLength: Int,
    textField: @Composable () -> Unit,
)

/**
 * Wraps the [content] that an app puts around the text field of [HandleClipboardEvents]. A dialog opened there has text
 * fields of its own, whose clipboard events are not for the editor.
 */
@Composable
internal expect fun OutsideOfClipboardEvents(content: @Composable () -> Unit)
