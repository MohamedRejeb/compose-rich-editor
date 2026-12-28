@file:OptIn(ExperimentalWasmJsInterop::class, com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi::class)

package com.mohamedrejeb.richeditor.clipboard

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.PlatformTextInputInterceptor
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.compose.ui.platform.PlatformTextInputSession
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.platform.focusedTextField
import kotlinx.browser.document
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.w3c.dom.Element
import org.w3c.dom.events.Event
import org.w3c.dom.events.KeyboardEvent

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal actual fun HandleClipboardEvents(
    richTextState: RichTextState,
    readOnly: Boolean,
    maxLength: Int,
    textField: @Composable () -> Unit,
) {
    val isReadOnly by rememberUpdatedState(readOnly)
    val currentMaxLength by rememberUpdatedState(maxLength)
    val ownField = remember { OwnTextField() }
    DisposableEffect(richTextState) {
        // A dialog or popup is its own layer with its own focus, so the editor underneath stays focused while a field
        // in that layer is used. The browser's field tells them apart: Compose makes a new one for each text field that
        // takes input, and sends its clipboard events there.
        //
        // Without that field, as in a read-only editor or after a dialog closed, it goes by the keys. They only reach
        // the top layer, so an event that follows a shortcut the editor never received belongs to that layer. The keys
        // can't tell for an editor with a browser field, where Compose delivers them a frame after the clipboard event.
        // An event with no shortcut (browser menu, touch) falls back to focus.
        var shortcutPressed = false

        val keyDownHandler: (Event) -> Unit = { event ->
            if (isClipboardShortcut(event as KeyboardEvent)) {
                shortcutPressed = true
                richTextState.sawClipboardShortcutKey = false
            }
        }

        val keyUpHandler: (Event) -> Unit = { shortcutPressed = false }

        fun ownsClipboardEvents(): Boolean {
            val focused = focusedTextField()
            return ownsClipboardEvent(
                isEditorFocused = richTextState.isFocused,
                isOwnFieldFocused = focused != null && focused === ownField.element,
                isAnyFieldFocused = focused != null,
                isShortcut = shortcutPressed,
                sawShortcutKey = richTextState.sawClipboardShortcutKey,
            )
        }

        val pasteHandler: (Event) -> Unit = { event ->
            if (ownsClipboardEvents() && !isReadOnly) richTextState.pasteFrom(event, currentMaxLength)
        }

        val copyHandler: (Event) -> Unit = { event ->
            if (ownsClipboardEvents()) richTextState.copySelectionTo(event)
        }

        val cutHandler: (Event) -> Unit = { event ->
            if (ownsClipboardEvents() && !isReadOnly && richTextState.copySelectionTo(event)) {
                richTextState.removeSelectedText()
            }
        }

        // Use capture phase (true) to intercept before the browser's default handler
        document.addEventListener("paste", pasteHandler, true)
        document.addEventListener("copy", copyHandler, true)
        document.addEventListener("cut", cutHandler, true)
        // Capture phase so the reset in keyDownHandler runs before Compose delivers the key.
        document.addEventListener("keydown", keyDownHandler, true)
        document.addEventListener("keyup", keyUpHandler, true)

        onDispose {
            document.removeEventListener("paste", pasteHandler, true)
            document.removeEventListener("copy", copyHandler, true)
            document.removeEventListener("cut", cutHandler, true)
            document.removeEventListener("keydown", keyDownHandler, true)
            document.removeEventListener("keyup", keyUpHandler, true)
        }
    }

    CompositionLocalProvider(LocalOwnTextField provides ownField) {
        InterceptPlatformTextInput(interceptor = ownField, content = textField)
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal actual fun OutsideOfClipboardEvents(content: @Composable () -> Unit) {
    val ownField = LocalOwnTextField.current
    val interceptor = remember(ownField) {
        PlatformTextInputInterceptor { request, nextHandler ->
            ownField?.outsideRequest = request
            nextHandler.startInputMethod(request)
        }
    }
    InterceptPlatformTextInput(interceptor = interceptor, content = content)
}

private val LocalOwnTextField = staticCompositionLocalOf<OwnTextField?> { null }

/**
 * Knows the field of the browser that takes the input for one text field of Compose, while there is one.
 *
 * The interceptor is experimental in Compose, and this relies on a new field for each session. Try copy and paste in a
 * browser after an update of Compose.
 */
@OptIn(ExperimentalComposeUiApi::class)
private class OwnTextField : PlatformTextInputInterceptor {
    var element: Element? = null
        private set

    /** The last request from a text field inside [OutsideOfClipboardEvents]. */
    var outsideRequest: PlatformTextInputMethodRequest? = null

    override suspend fun interceptStartInputMethod(
        request: PlatformTextInputMethodRequest,
        nextHandler: PlatformTextInputSession,
    ): Nothing = coroutineScope {
        if (request === outsideRequest) nextHandler.startInputMethod(request)
        val before = focusedTextField()
        // Runs until it waits for input. By then Compose has made and focused a new field, unless the app has an
        // interceptor of its own around the editor: then it takes a moment.
        launch(start = CoroutineStart.UNDISPATCHED) { nextHandler.startInputMethod(request) }
        var started: Element? = null
        try {
            var wait = 16L
            while (true) {
                started = focusedTextField().takeIf { it !== before }
                if (started != null || wait > 1000) break
                delay(wait)
                wait *= 2
            }
            element = started
            awaitCancellation()
        } finally {
            if (element === started) element = null
        }
    }
}

private val clipboardKeys = setOf("c", "x", "v")

private val clipboardKeyCodes = setOf("KeyC", "KeyX", "KeyV")

private fun isClipboardShortcut(event: KeyboardEvent): Boolean {
    val command = event.ctrlKey || event.metaKey
    val key = event.key.lowercase()
    return when {
        key == "insert" -> command || event.shiftKey
        key == "delete" -> event.shiftKey
        // On a layout of another script, such as Russian, the shortcut is on the same key with another letter.
        else -> command && (key in clipboardKeys || event.code in clipboardKeyCodes)
    }
}

private fun RichTextState.pasteFrom(event: Event, maxLength: Int) {
    val isPaste = pasteFromClipboard(
        html = getClipboardDataHtml(event)?.toString(),
        plainText = getClipboardDataText(event)?.toString(),
        maxLength = maxLength,
    )
    if (!isPaste) return

    event.preventDefault()
    event.stopPropagation()
}

/** Returns false, leaving the event to the browser, when there is nothing to copy. */
private fun RichTextState.copySelectionTo(event: Event): Boolean {
    val selection = domClipboardSelection() ?: return false
    event.preventDefault()
    event.stopPropagation()
    if (config.richClipboardEnabled) {
        setClipboardData(event, "text/html".toJsString(), toHtml(selection).toJsString())
    }
    setClipboardData(event, "text/plain".toJsString(), toText(selection).toJsString())
    return true
}

private fun getClipboardDataHtml(event: Event): JsString? =
    getClipboardData(event, "text/html".toJsString())

private fun getClipboardDataText(event: Event): JsString? =
    getClipboardData(event, "text/plain".toJsString())

@Suppress("UNUSED_PARAMETER")
private fun getClipboardData(event: Event, format: JsString): JsString? =
    js("event.clipboardData && event.clipboardData.getData(format)")

@Suppress("UNUSED_PARAMETER")
private fun setClipboardData(event: Event, format: JsString, data: JsString) {
    js("event.clipboardData && event.clipboardData.setData(format, data)")
}
