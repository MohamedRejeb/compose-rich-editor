package com.mohamedrejeb.richeditor.clipboard

import androidx.compose.ui.text.TextRange
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.model.applyTypingShortcuts
import com.mohamedrejeb.richeditor.model.autoLinkInsertedText
import com.mohamedrejeb.richeditor.model.history.CommitTrigger
import com.mohamedrejeb.richeditor.model.richPasteEnabled

/**
 * Replaces the selection with what the browser's clipboard holds, as a paste through Compose does: one undo step, plain
 * text takes the style of the text it replaces, and a paste that makes the text longer than [maxLength] does nothing.
 *
 * Returns false when there is nothing to paste.
 */
@OptIn(ExperimentalRichTextApi::class)
internal fun RichTextState.pasteFromClipboard(html: String?, plainText: String?, maxLength: Int): Boolean {
    val richText = html?.takeIf { config.richPasteEnabled && it.isNotBlank() }
    val text = plainText?.normalizeNewlinesForPaste()
    if (richText == null && text.isNullOrBlank()) return false

    // The length of the result is only known afterwards: HTML brings list markers, and its text is not the plain text.
    val fits = maxLength == Int.MAX_VALUE || copy().let { trial ->
        trial.singleParagraphMode = singleParagraphMode
        trial.replaceSelectionWith(richText, text)
        trial.textFieldValue.text.length <= maxLength
    }
    if (fits) {
        val start = selection.min
        replaceSelectionWith(richText, text)
        if (text != null) autoLinkInsertedText(at = start, inserted = text)
    }
    return true
}

private fun RichTextState.replaceSelectionWith(html: String?, text: String?) {
    if (html != null) {
        recordHistoryForInput(CommitTrigger.Paste) { handleRecognizedPaste(html) }
    } else if (text != null) {
        replaceExactly(selection, text)
    }
}

/** Replaces all of [range], also what [text] has in common with it: a link that is replaced must not stay. */
private fun RichTextState.replaceExactly(range: TextRange, text: String) {
    val styles = if (range.collapsed) null else captureReplacedSelectionStyles(range, insertedLength = text.length)
    recordHistoryForInput(CommitTrigger.Paste) {
        applyChange(originalRange = range, newText = text)
        if (styles != null) applyReplacedSelectionStyles(styles)
    }
    applyTypingShortcuts(inserted = text)
}

/**
 * Whether a clipboard event of the browser belongs to an editor, and not to a field in a dialog above it, which leaves
 * the editor focused.
 *
 * [isOwnFieldFocused] says it for an editor that takes input. Without a browser field of its own, the editor goes by the
 * keys, which only reach the top layer: [isShortcut] when one caused the event, [sawShortcutKey] when the editor got it.
 * The browser field that is focused then is one that Compose made for the event.
 */
internal fun ownsClipboardEvent(
    isEditorFocused: Boolean,
    isOwnFieldFocused: Boolean,
    isAnyFieldFocused: Boolean,
    isShortcut: Boolean,
    sawShortcutKey: Boolean,
): Boolean =
    when {
        !isEditorFocused -> false
        isOwnFieldFocused -> true
        isShortcut -> sawShortcutKey
        else -> !isAnyFieldFocused
    }
