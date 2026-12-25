# Mentions & Triggers

The Rich Text Editor has first-class support for **trigger-driven token insertion**,
the pattern behind `@mentions`, `#hashtags`, and `/commands` in tools like Slack,
GitHub, and Notion.

A **trigger** is a single character (`@`, `#`, `/`, ...) that activates a query
session while the user types. A suggestions popup lists candidates; on commit the
typed range is replaced with an atomic **token** span that behaves as a single
unit for editing (backspace deletes the whole token, selections snap to its edges,
typing adjacent to it creates a sibling span).

A trigger does not open inside a [code block](code_blocks.md), a [formula](formulas.md) or a [table](tables.md), so `@Composable` stays code. `activeTriggerQuery`
is null there, so check it before you call `insertToken` yourself.

> **Note:** The trigger APIs are marked `@ExperimentalRichTextApi` and may change
> in a future release.

## Quick Start

```kotlin
@OptIn(ExperimentalRichTextApi::class, ExperimentalMaterial3Api::class)
@Composable
fun MentionsSample() {
    val state = rememberRichTextState()

    LaunchedEffect(Unit) {
        state.registerTrigger(
            Trigger(
                id = "mention",
                char = '@',
                style = { SpanStyle(color = Color(0xFF0969DA), fontWeight = FontWeight.Medium) },
            )
        )
    }

    Box {
        OutlinedRichTextEditor(state = state)

        TriggerSuggestions(
            state = state,
            triggerId = "mention",
            suggestions = { query ->
                users.filter { it.handle.contains(query, ignoreCase = true) }
            },
            onSelect = { user ->
                RichSpanStyle.Token(
                    triggerId = "mention",
                    id = user.id,
                    label = user.handle, // must start with '@'
                )
            },
            item = { user ->
                Column {
                    Text(user.handle, fontWeight = FontWeight.Medium)
                    Text(user.name, style = MaterialTheme.typography.bodySmall)
                }
            },
        )
    }
}
```

## Registering Triggers

Register one or more triggers on the state. Each trigger has a unique [`id`],
a unique [`char`], and an optional [`style`] that is re-evaluated whenever
`RichTextConfig` changes so token colors follow the editor theme.

```kotlin
// @mention
state.registerTrigger(
    Trigger(
        id = "mention",
        char = '@',
        style = { SpanStyle(color = it.linkColor, fontWeight = FontWeight.Medium) },
    )
)

// #hashtag
state.registerTrigger(
    Trigger(
        id = "hashtag",
        char = '#',
        style = { SpanStyle(color = Color.Magenta) },
    )
)

// /command
state.registerTrigger(
    Trigger(
        id = "command",
        char = '/',
        style = { SpanStyle(color = Color(0xFF009688), fontFamily = FontFamily.Monospace) },
    )
)
```

### Trigger options

| Property | Default | Description |
|---|---|---|
| `id` | required | Stable identifier. Used as the map key for tokens and for HTML/Markdown round-trip. Must not contain `:`. |
| `char` | required | The character that activates this trigger. Must be unique per state. |
| `style` | `{ SpanStyle(color = it.linkColor) }` | Visual style applied to committed tokens. Receives the live `RichTextConfig`. |
| `drawStyle` | `null` | Optional custom draw pass beneath the token (e.g. to draw a pill background). |
| `stopChars` | `{' ', '\n', '\t'}` | Characters that cancel an in-progress query. |
| `requireWordBoundary` | `true` | When true, `foo@bar` does not activate - the char before `@` must be whitespace, a paragraph boundary, or nothing. |
| `maxQueryLength` | `50` | Cap on query characters after the trigger char before detection gives up. |

### Unregistering

```kotlin
state.unregisterTrigger("mention")
```

If the currently active query belongs to the removed trigger, it is cleared.

## Observing the Active Query

`state.activeTriggerQuery` is a `TriggerQuery?` that updates after every edit
and selection change. When non-null it describes the in-progress query:

```kotlin
data class TriggerQuery(
    val triggerId: String,    // which trigger is active
    val query: String,        // characters typed after the trigger char
    val range: TextRange,     // the range that will be replaced on commit
    val caretRect: Rect?,     // caret position in editor-local coords (for popup anchoring)
)
```

Most apps do not read this directly - [`TriggerSuggestions`](#trigger-suggestions-material-3)
wires it up for you. You can also build a fully custom popup against it.

## Trigger Suggestions (Material 3)

`TriggerSuggestions` is a Material 3 popup that renders suggestions for a single
trigger while its query is active. It handles keyboard navigation, caret anchoring,
and commit:

| Key | Action |
|---|---|
| `↓` / `↑` | Move the highlighted row |
| `Enter` | Commit the highlighted row |
| `Esc` | Cancel the active query (leaves typed text in place) |
| Click | Commit the clicked row |

### API

```kotlin
@Composable
fun <T> TriggerSuggestions(
    state: RichTextState,
    triggerId: String,
    suggestions: (query: String) -> List<T>,
    onSelect: (T) -> RichSpanStyle.Token,
    modifier: Modifier = Modifier,
    verticalOffset: Dp = 4.dp,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    highlightColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    shape: Shape = RoundedCornerShape(8.dp),
    maxVisibleItems: Int = 5,
    item: @Composable (T) -> Unit,
)
```

`suggestions` can read snapshot state. Results that load asynchronously show as soon as the state
that holds them changes. It can run several times for one query, so start the loading outside it:

```kotlin
var users by remember { mutableStateOf(emptyList<User>()) }
val query = state.activeTriggerQuery?.takeIf { it.triggerId == "mention" }?.query
LaunchedEffect(query) { users = if (query == null) emptyList() else api.searchUsers(query) }

TriggerSuggestions(
    state = state,
    triggerId = "mention",
    suggestions = { users },
    // ...
)
```

Before 1.4 the popup calls `suggestions` once per query. There, wrap the call in `key(users) { ... }`, so that
results arriving later are shown.

Place `TriggerSuggestions` inside a `Box` alongside the editor so its popup is
parented to the same layout. Render one `TriggerSuggestions` per registered
trigger - each one checks `activeTriggerQuery.triggerId` and shows nothing when
its trigger is not active.

```kotlin
Box {
    OutlinedRichTextEditor(state = state)

    TriggerSuggestions(state = state, triggerId = "mention", ...)
    TriggerSuggestions(state = state, triggerId = "hashtag", ...)
    TriggerSuggestions(state = state, triggerId = "command", ...)
}
```

### onSelect contract

`onSelect` must return a `RichSpanStyle.Token` whose `triggerId` matches the
popup's `triggerId` and whose `label` **starts with the trigger's character**:

```kotlin
onSelect = { user ->
    RichSpanStyle.Token(
        triggerId = "mention",
        id = user.id,              // stable id for serialization
        label = "@" + user.handle, // MUST begin with '@'
    )
}
```

## Slash Menu

A `/` menu that changes the line or adds a block is a trigger without a token. `TriggerSuggestions` always commits a token, so draw the menu yourself from `activeTriggerQuery`. When the user picks a command, remove the text of the query, cancel the trigger, and call the function on the state:

```kotlin
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.HeadingStyle
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.model.trigger.Trigger
import com.mohamedrejeb.richeditor.ui.material3.RichTextEditor

private class Command(val label: String, val run: RichTextState.() -> Unit)

private val commands = listOf(
    Command("Heading") { setHeadingStyle(HeadingStyle.H2) },
    Command("Bulleted list") { addUnorderedList() },
    Command("Task") { addTaskList() },
    Command("Divider") { insertDivider() },
    Command("Formula") { insertMathBlock("x^2") },
)

@OptIn(ExperimentalRichTextApi::class)
private fun RichTextState.commit(command: Command) {
    val query = activeTriggerQuery ?: return
    removeTextRange(query.range) // the slash and what was typed after it
    cancelActiveTrigger()
    command.run(this)
}

@OptIn(ExperimentalRichTextApi::class)
@Composable
fun SlashEditor(state: RichTextState) {
    LaunchedEffect(state) { state.registerTrigger(Trigger(id = "command", char = '/')) }

    val query = state.activeTriggerQuery?.takeIf { it.triggerId == "command" }
    val matches = if (query == null) emptyList() else commands.filter { it.label.contains(query.query, ignoreCase = true) }

    Box {
        RichTextEditor(
            state = state,
            modifier = Modifier.fillMaxWidth().onPreviewKeyEvent { event ->
                val first = matches.firstOrNull()
                if (first == null || event.key != Key.Enter) return@onPreviewKeyEvent false
                if (event.type == KeyEventType.KeyDown) state.commit(first)
                true
            },
        )

        val caret = query?.caretRect
        if (caret != null && matches.isNotEmpty()) {
            Popup(offset = IntOffset(caret.left.toInt(), caret.bottom.toInt())) {
                Surface(shadowElevation = 8.dp) {
                    Column(Modifier.width(200.dp)) {
                        matches.forEach { command ->
                            Text(
                                text = command.label,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusProperties { canFocus = false } // the editor keeps the focus
                                    .clickable { state.commit(command) }
                                    .padding(12.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
```

- `caretRect` is in the coordinates of the editor, so the popup is in the same `Box`.
- Items that take the focus would close the keyboard and move the caret, so they have `canFocus = false`.
- [Tables, images, formulas and blocks of your app](editor_blocks.md#inserting-blocks) can be commands too, since version 1.5.
- Removing the query and running the command are separate undo steps.

The Notion demo in the [sample app](https://github.com/MohamedRejeb/compose-rich-editor/tree/main/sample/common/src/commonMain/kotlin/com/mohamedrejeb/richeditor/sample/common/notion) has a full menu with a highlighted row and arrow keys.

## Committing a Token Programmatically

You can bypass the popup and commit a token directly:

```kotlin
state.insertToken(
    triggerId = "mention",
    id = "u123",
    label = "@mohamed",
)
```

Preconditions (enforced at runtime):

- a matching query must be active (`state.activeTriggerQuery?.triggerId == triggerId`);
- the trigger must be registered on the state;
- `label` must start with the trigger's character.

On commit, the query range (trigger char + typed chars) is replaced atomically
with the token span followed by a trailing space.

## Cancelling a Query

```kotlin
state.cancelActiveTrigger()
```

Dismisses the current query without inserting a token. The typed text is left
in place (so `@moh` stays as plain text) and detection is suppressed until the
cursor leaves the typed range.

## Handling Token Clicks and Hover

Tokens in **read-only** `RichText` (and `BasicRichText`) surfaces can be wired
to click and hover handlers to drive things like profile popovers, hashtag
navigation, or command dispatch.

### onTokenClick

```kotlin
RichText(
    state = state,
    onTokenClick = { token, tapOffset ->
        when (token.triggerId) {
            "mention" -> openProfile(token.id)
            "hashtag" -> navigateToTag(token.id)
            "command" -> runCommand(token.id)
        }
    },
)
```

`tapOffset` is in the rich-text composable's local coordinates - useful for
anchoring a popover at the tap point.

### onTokenHover

Fires on **enter** (token becomes non-null), **exit** (token becomes null), and
**change** (pointer moves between adjacent tokens). Does not fire on every
pointer-move event while staying over the same token:

```kotlin
RichText(
    state = state,
    onTokenHover = { token, pointerOffset ->
        hoveredToken = token
    },
)
```

Typical use: drive a GitHub-style `@user` / `#issue` preview popup.

### Screen-wide defaults

`LocalTokenClickHandler` and `LocalTokenHoverHandler` let you provide a default
for every `RichText` on a screen, without wiring the parameter each time:

```kotlin
CompositionLocalProvider(
    LocalTokenClickHandler provides TokenClickHandler { token, _ ->
        openReferenceSheet(token)
    },
) {
    // every RichText here inherits the handler
    RichText(state = commentState)
    RichText(state = replyState)
}
```

Per-composable `onTokenClick` / `onTokenHover` take precedence over the
`CompositionLocal`.

## Serialization

Tokens round-trip through both HTML and Markdown, preserving `triggerId` and `id`
so server-side rendering stays consistent.

### HTML

Committed tokens are serialized as `<span>` elements carrying `data-trigger`
and `data-id` attributes. On `setHtml` they become tokens again, even when
no trigger with that id is registered. An unregistered token is drawn in
`config.linkColor`, because its style comes from the trigger, so call
`registerTrigger(...)` **before** loading content that contains tokens, or call
`state.invalidateStyles()` after registering it.

### Markdown

Tokens serialize to a link-shaped form that survives other Markdown renderers
as a readable label:

```
[@mohamed](trigger:mention:u-mohamed)
[#release](trigger:hashtag:release)
[/heading](trigger:command:heading)
```

Format: `[label](trigger:<triggerId>:<tokenId>)`. Because `:` is the separator,
trigger ids and token ids must not contain `:` (enforced by `Trigger`'s
constructor and `insertToken`).

## Sample

See the [Mentions & Triggers sample][mentions-sample] for a full working demo
with `@mentions`, `#hashtags`, and `/commands` in one editor.

[mentions-sample]: https://github.com/MohamedRejeb/Compose-Rich-Editor/blob/main/sample/common/src/commonMain/kotlin/com/mohamedrejeb/richeditor/sample/common/mentions/MentionsSampleScreen.kt
