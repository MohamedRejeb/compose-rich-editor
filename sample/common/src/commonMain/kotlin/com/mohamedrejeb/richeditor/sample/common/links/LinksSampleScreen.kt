package com.mohamedrejeb.richeditor.sample.common.links

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.mohamedrejeb.richeditor.model.rememberRichTextState
import com.mohamedrejeb.richeditor.sample.common.components.OutputPanel
import com.mohamedrejeb.richeditor.sample.common.components.SampleColumn
import com.mohamedrejeb.richeditor.sample.common.components.SampleEditor
import com.mohamedrejeb.richeditor.sample.common.components.SampleIntro
import com.mohamedrejeb.richeditor.sample.common.components.SamplePanel
import com.mohamedrejeb.richeditor.sample.common.components.SampleScaffold
import com.mohamedrejeb.richeditor.ui.material3.RichText

private const val SeedHtml = """
<p>Read the <a href="https://mohamedrejeb.github.io/compose-rich-editor/">documentation</a>
or star the <a href="https://github.com/MohamedRejeb/compose-rich-editor">repository</a>.</p>
<p>Type a URL like www.kotlinlang.org and a space, and it becomes a link.</p>
"""

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LinksSampleScreen(navigateBack: () -> Unit) {
    val state = rememberRichTextState()
    var showDialog by remember { mutableStateOf(false) }
    val linkColor = MaterialTheme.colorScheme.primary

    LaunchedEffect(Unit) {
        state.config.linkColor = linkColor
        state.config.linkTextDecoration = TextDecoration.Underline
        state.setHtml(SeedHtml)
    }

    val isLink = state.isLink
    val noFocus = Modifier.focusProperties { canFocus = false }

    SampleScaffold(
        title = "Links",
        navigateBack = navigateBack,
    ) { paddingValues ->
        SampleColumn(paddingValues) {
            SampleIntro("Select text and add a link, or put the caret in a link to edit it. URLs you type become links on their own.")

            SamplePanel(title = null) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AssistChip(
                        onClick = { showDialog = true },
                        label = { Text(if (isLink) "Edit link" else "Add link") },
                        leadingIcon = {
                            Icon(if (isLink) Icons.Outlined.Edit else Icons.Outlined.Link, contentDescription = null)
                        },
                        modifier = noFocus,
                    )
                    AssistChip(
                        onClick = { state.removeLink() },
                        enabled = isLink,
                        label = { Text("Remove link") },
                        leadingIcon = { Icon(Icons.Outlined.LinkOff, contentDescription = null) },
                        modifier = noFocus,
                    )
                }
                HorizontalDivider(Modifier.padding(vertical = 12.dp))
                SampleEditor(state, Modifier.heightIn(min = 120.dp))
                HorizontalDivider(Modifier.padding(vertical = 12.dp))
                Text(
                    text = if (isLink) "Link: ${state.selectedLinkUrl.orEmpty()}" else "The caret is not in a link.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            SamplePanel(title = "Read-only, links open on click") {
                RichText(
                    state = state,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            OutputPanel(title = "HTML", content = remember(state.annotatedString) { state.toHtml() })
            OutputPanel(title = "Markdown", content = remember(state.annotatedString) { state.toMarkdown() })
        }
    }

    if (showDialog) {
        val selectionCollapsed = state.selection.collapsed
        LinkDialog(
            initialText = state.selectedLinkText.orEmpty().ifEmpty {
                if (selectionCollapsed) "" else state.annotatedString.text.substring(state.selection.min, state.selection.max)
            },
            initialUrl = state.selectedLinkUrl.orEmpty(),
            isEditing = isLink,
            isSelectionCollapsed = selectionCollapsed,
            onSubmit = { text, url ->
                when {
                    isLink -> state.updateLink(url = url)
                    selectionCollapsed -> state.addLink(text = text, url = url)
                    else -> state.addLinkToSelection(url = url)
                }
                showDialog = false
            },
            onDismiss = { showDialog = false },
        )
    }
}

@Composable
private fun LinkDialog(
    initialText: String,
    initialUrl: String,
    isEditing: Boolean,
    isSelectionCollapsed: Boolean,
    onSubmit: (text: String, url: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember(initialText) { mutableStateOf(initialText) }
    var url by remember(initialUrl) { mutableStateOf(initialUrl) }

    val canSubmit = url.isNotBlank() && (isEditing || !isSelectionCollapsed || text.isNotBlank())

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isEditing) "Edit link" else "Add link") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Text") },
                    singleLine = true,
                    enabled = !isEditing && isSelectionCollapsed,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("URL") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSubmit(text, url) }, enabled = canSubmit) {
                Text(if (isEditing) "Save" else "Add")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}
