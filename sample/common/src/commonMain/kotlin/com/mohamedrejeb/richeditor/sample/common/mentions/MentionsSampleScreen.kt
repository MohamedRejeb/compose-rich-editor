package com.mohamedrejeb.richeditor.sample.common.mentions

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichSpanStyle
import com.mohamedrejeb.richeditor.model.rememberRichTextState
import com.mohamedrejeb.richeditor.model.trigger.Trigger
import com.mohamedrejeb.richeditor.sample.common.components.OutputPanel
import com.mohamedrejeb.richeditor.sample.common.components.SampleColumn
import com.mohamedrejeb.richeditor.sample.common.components.SampleEditor
import com.mohamedrejeb.richeditor.sample.common.components.SampleIntro
import com.mohamedrejeb.richeditor.sample.common.components.SamplePanel
import com.mohamedrejeb.richeditor.sample.common.components.SampleScaffold
import com.mohamedrejeb.richeditor.ui.material3.TriggerSuggestions

private data class MentionUser(val id: String, val name: String, val handle: String)
private data class SlashCommand(val id: String, val label: String, val description: String)

private val sampleUsers = listOf(
    MentionUser("u-alice", "Alice Johnson", "@alice"),
    MentionUser("u-bob", "Bob Smith", "@bob"),
    MentionUser("u-carol", "Carol Diaz", "@carol"),
    MentionUser("u-david", "David Lee", "@david"),
    MentionUser("u-mohamed", "Mohamed Rejeb", "@mohamed"),
)

private val sampleHashtags = listOf(
    "release", "rfc", "design", "bug", "good-first-issue", "discussion",
)

private val slashCommands = listOf(
    SlashCommand("heading", "/heading", "Insert a heading"),
    SlashCommand("code", "/code", "Insert a code block"),
    SlashCommand("divider", "/divider", "Insert a horizontal rule"),
    SlashCommand("date", "/date", "Insert today's date"),
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalRichTextApi::class)
@Composable
fun MentionsSampleScreen(
    navigateBack: () -> Unit,
) {
    val state = rememberRichTextState()
    val scheme = MaterialTheme.colorScheme

    LaunchedEffect(Unit) {
        state.registerTrigger(
            Trigger(
                id = "mention",
                char = '@',
                style = { SpanStyle(color = scheme.primary, fontWeight = FontWeight.Medium) },
            )
        )
        state.registerTrigger(
            Trigger(
                id = "hashtag",
                char = '#',
                style = { SpanStyle(color = scheme.primary, fontWeight = FontWeight.Medium) },
            )
        )
        state.registerTrigger(
            Trigger(
                id = "command",
                char = '/',
                style = { SpanStyle(color = scheme.primary, fontWeight = FontWeight.Medium) },
            )
        )
        state.setMarkdown(
            "Run [/heading](trigger:command:heading) to add a title, then ask " +
                "[@mohamed](trigger:mention:u-mohamed) about [#release](trigger:hashtag:release)."
        )
    }

    SampleScaffold(
        title = "Mentions and triggers",
        navigateBack = navigateBack,
    ) { paddingValues ->
        SampleColumn(paddingValues) {
            SampleIntro("Type @ for people, # for tags or / for commands, then pick a suggestion. Each one becomes a single token.")

            SamplePanel(title = null) {
                // The popups anchor to the caret inside this Box, so the Box wraps only the editor.
                Box {
                    SampleEditor(state, Modifier.heightIn(min = 120.dp))

                    TriggerSuggestions(
                        state = state,
                        triggerId = "mention",
                        suggestions = { query ->
                            sampleUsers.filter {
                                query.isEmpty() ||
                                    it.handle.contains(query, ignoreCase = true) ||
                                    it.name.contains(query, ignoreCase = true)
                            }
                        },
                        onSelect = { user ->
                            RichSpanStyle.Token(
                                triggerId = "mention",
                                id = user.id,
                                label = user.handle,
                            )
                        },
                        item = { user ->
                            Column {
                                Text(user.handle, fontWeight = FontWeight.Medium)
                                Text(user.name, style = MaterialTheme.typography.bodySmall)
                            }
                        },
                    )

                    TriggerSuggestions(
                        state = state,
                        triggerId = "hashtag",
                        suggestions = { query ->
                            sampleHashtags.filter { query.isEmpty() || it.contains(query, ignoreCase = true) }
                        },
                        onSelect = { tag ->
                            RichSpanStyle.Token(
                                triggerId = "hashtag",
                                id = tag,
                                label = "#$tag",
                            )
                        },
                        item = { tag ->
                            Text("#$tag")
                        },
                    )

                    TriggerSuggestions(
                        state = state,
                        triggerId = "command",
                        suggestions = { query ->
                            slashCommands.filter { query.isEmpty() || it.label.contains(query, ignoreCase = true) }
                        },
                        onSelect = { cmd ->
                            RichSpanStyle.Token(
                                triggerId = "command",
                                id = cmd.id,
                                label = cmd.label,
                            )
                        },
                        item = { cmd ->
                            Column {
                                Text(cmd.label, fontFamily = FontFamily.Monospace)
                                Text(cmd.description, style = MaterialTheme.typography.bodySmall)
                            }
                        },
                    )
                }
            }

            OutputPanel(title = "HTML", content = remember(state.annotatedString) { state.toHtml() })
            OutputPanel(title = "Markdown", content = remember(state.annotatedString) { state.toMarkdown() })
        }
    }
}
