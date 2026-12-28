# Toolbar and links

## Formatting toolbar

Read the `current...` and `is...` properties in composition. They are snapshot state, so the buttons update when the selection moves.

```kotlin
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import com.mohamedrejeb.richeditor.model.HeadingStyle
import com.mohamedrejeb.richeditor.model.RichTextState

@Composable
fun FormattingToolbar(state: RichTextState, modifier: Modifier = Modifier) {
    val spanStyle = state.currentSpanStyle

    Row(modifier) {
        ToolbarButton("B", selected = spanStyle.fontWeight == FontWeight.Bold) {
            state.toggleSpanStyle(SpanStyle(fontWeight = FontWeight.Bold))
        }
        ToolbarButton("I", selected = spanStyle.fontStyle == FontStyle.Italic) {
            state.toggleSpanStyle(SpanStyle(fontStyle = FontStyle.Italic))
        }
        ToolbarButton("U", selected = spanStyle.textDecoration?.contains(TextDecoration.Underline) == true) {
            state.toggleSpanStyle(SpanStyle(textDecoration = TextDecoration.Underline))
        }
        ToolbarButton("H2", selected = state.currentHeadingStyle == HeadingStyle.H2) {
            val isH2 = state.currentHeadingStyle == HeadingStyle.H2
            state.setHeadingStyle(if (isH2) HeadingStyle.Normal else HeadingStyle.H2)
        }
        ToolbarButton("List", selected = state.isUnorderedList) { state.toggleUnorderedList() }
        ToolbarButton("Code", selected = state.isCodeSpan) { state.toggleCodeSpan() }
        ToolbarButton("Undo", enabled = state.history.canUndo) { state.history.undo() }
        ToolbarButton("Redo", enabled = state.history.canRedo) { state.history.redo() }
    }
}

@Composable
private fun ToolbarButton(
    label: String,
    selected: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    FilterChip(
        selected = selected,
        enabled = enabled,
        onClick = onClick,
        label = { Text(label) },
        modifier = Modifier.focusProperties { canFocus = false },
    )
}
```

A heading is bold by its level, so `currentSpanStyle.fontWeight` is `Bold` inside one. Expect the bold button to look active in a heading. Before 1.4, turn the button off there (`enabled = state.currentHeadingStyle == HeadingStyle.Normal`): toggling bold in a heading that also has a link or inline code moves its text and links around.

The editor has shortcuts for undo and redo, and Tab and Shift+Tab change the level of a list item. It has none for formatting. For Ctrl+B and others, add `Modifier.onPreviewKeyEvent` to the editor and call the same functions as the buttons.

When a control has to take focus, such as a font size field next to the editor, set `state.config.preserveSelectionOnFocusLoss = true` (experimental), or save `state.selection` before the focus moves and assign it back afterwards.

## Link dialog

A dialog does not take the selection away from the editor under it, so no saving and restoring is needed.

```kotlin
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import com.mohamedrejeb.richeditor.model.RichTextState

@Composable
fun LinkDialog(state: RichTextState, onDismiss: () -> Unit) {
    var url by remember { mutableStateOf(state.selectedLinkUrl.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (state.isLink) "Edit link" else "Add link") },
        text = {
            OutlinedTextField(value = url, onValueChange = { url = it }, label = { Text("URL") })
        },
        confirmButton = {
            TextButton(
                enabled = url.isNotBlank(),
                onClick = {
                    when {
                        state.isLink -> {
                            state.moveCaretIntoLink()
                            state.updateLink(url)
                        }
                        state.selection.collapsed -> state.addLink(text = url, url = url)
                        else -> state.addLinkToSelection(url)
                    }
                    onDismiss()
                },
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            if (state.isLink) {
                TextButton(
                    onClick = {
                        state.moveCaretIntoLink()
                        state.removeLink()
                        onDismiss()
                    },
                ) {
                    Text("Remove")
                }
            }
        },
    )
}

/** Needed before 1.4, where updateLink and removeLink do nothing when exactly the whole link is selected. */
private fun RichTextState.moveCaretIntoLink() {
    if (selection.length > 1) selection = TextRange(selection.min + 1)
}
```

`addLinkToSelection` does nothing when the selection is empty. Before 1.4, a selected link of one character still cannot be changed.

A typed or pasted URL that starts with `http://`, `https://` or `www.` becomes a link on its own. Turn that off with `state.config.autoLinkEnabled = false` (experimental).

## Link clicks

`RichText` opens links with the platform's `UriHandler`. Since 1.4.0, `javascript:`, `vbscript:` and `data:` links do not open. Before 1.4.0 they do, so refuse them in a handler of your own. Provide one to route or check links:

```kotlin
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.ui.material3.RichText

@OptIn(ExperimentalRichTextApi::class)
@Composable
fun SafeLinks(state: RichTextState) {
    val platformHandler = LocalUriHandler.current
    val handler = remember(platformHandler) {
        object : UriHandler {
            override fun openUri(uri: String) {
                if (uri.startsWith("https://")) platformHandler.openUri(uri)
            }
        }
    }

    CompositionLocalProvider(LocalUriHandler provides handler) {
        RichText(state = state)
    }
}
```

Links in the editors are for editing and do not open.
