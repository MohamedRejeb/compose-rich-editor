# Mentions, hashtags and slash commands

A trigger is a character that starts a query while the user types. Picking a suggestion replaces the query with a token, which is edited as one unit. All of this API is experimental.

```kotlin
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichSpanStyle
import com.mohamedrejeb.richeditor.model.rememberRichTextState
import com.mohamedrejeb.richeditor.model.trigger.Trigger
import com.mohamedrejeb.richeditor.ui.material3.OutlinedRichTextEditor
import com.mohamedrejeb.richeditor.ui.material3.TriggerSuggestions

data class Person(val id: String, val name: String)

@OptIn(ExperimentalRichTextApi::class, ExperimentalMaterial3Api::class)
@Composable
fun CommentEditor(people: List<Person>) {
    val state = rememberRichTextState()

    LaunchedEffect(state) {
        state.registerTrigger(Trigger(id = "mention", char = '@'))
    }

    Box {
        OutlinedRichTextEditor(state = state)

        TriggerSuggestions(
            state = state,
            triggerId = "mention",
            suggestions = { query -> people.filter { it.name.contains(query, ignoreCase = true) } },
            onSelect = { person ->
                RichSpanStyle.Token(
                    triggerId = "mention",
                    id = person.id,
                    label = "@${person.name}",
                )
            },
            item = { person -> Text(person.name) },
        )
    }
}
```

Rules:

- The token's `label` must start with the trigger character. Otherwise the insert throws.
- `triggerId` in the token must be the `id` of the trigger. Neither that id nor the token's id may contain `:`.
- Put `TriggerSuggestions` in the same `Box` as the editor, with one `TriggerSuggestions` for each trigger.
- `suggestions` is a plain function that returns a list, so it cannot suspend. For a server search, observe `state.activeTriggerQuery?.query`, load the results into Compose state, and return that state. It can run several times per query, so do not start the search in it. Before 1.4 the popup asks for suggestions once per query, so results that arrive later are not shown unless you wrap the call: `key(results) { TriggerSuggestions(suggestions = { results }, ...) }`.
- `TriggerSuggestions` is Material 3. For another design, draw your own popup from `state.activeTriggerQuery` and commit with `state.insertToken(triggerId, id, label)`. That call throws when no query for the trigger is active.
- Two triggers on one state cannot share a character. Registering a trigger with an `id` that is already used replaces the old one. Do that when the theme changes, then call `state.invalidateStyles()` to redraw the tokens.

## A slash menu that changes the line

`TriggerSuggestions` always commits a token. For a `/` menu that makes a heading or inserts a block, register the trigger and draw the menu from `state.activeTriggerQuery`, whose `caretRect` is in the coordinates of the editor. When the user picks a command:

```kotlin
val query = state.activeTriggerQuery ?: return
state.removeTextRange(query.range) // the slash and what was typed after it
state.cancelActiveTrigger()
state.setHeadingStyle(HeadingStyle.H2) // or insertTable(table), addTaskList(), insertDivider()
```

- Give the items `Modifier.focusProperties { canFocus = false }`, or the editor loses the caret and the keyboard.
- Handle Enter, the arrow keys and Escape in `Modifier.onPreviewKeyEvent` of the editor while the query is active.

## Show tokens and handle clicks

Clicks work in `RichText`, not in the editors.

```kotlin
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.rememberRichTextState
import com.mohamedrejeb.richeditor.model.trigger.Trigger
import com.mohamedrejeb.richeditor.ui.material3.RichText

@OptIn(ExperimentalRichTextApi::class)
@Composable
fun CommentBody(html: String, openProfile: (userId: String) -> Unit) {
    val state = rememberRichTextState()

    LaunchedEffect(state, html) {
        state.registerTrigger(
            Trigger(id = "mention", char = '@', style = { SpanStyle(color = Color(0xFF0969DA)) }),
        )
        state.setHtml(html)
    }

    RichText(
        state = state,
        onTokenClick = { token, _ ->
            if (token.triggerId == "mention") openProfile(token.id)
        },
    )
}
```

Register the trigger before loading, on viewers too, because the trigger holds the token's style. Without it the token is still a token, drawn in `config.linkColor`.

## Stored form

- HTML: `<span data-trigger="mention" data-id="u1">@Amy</span>`
- Markdown: `[@Amy](trigger:mention:u1)`

A mention picked in the editor also stores the color that the trigger had, as `style="color: ..."`. The trigger's own style wins when it is drawn. Do not compare the HTML with a fixed string.

To find who was mentioned, read the `RichTextSpanMark.Token` marks in `state.toRichTextDocument().blocks`. Do not search the text for `@`.
