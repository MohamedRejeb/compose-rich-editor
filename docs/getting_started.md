# Getting Started

## Artifacts

Compose Rich Editor is published to `mavenCentral()` as three artifacts that share one version:

| Artifact | Contains |
|---|---|
| `com.mohamedrejeb.richeditor:richeditor-compose` | The editors, the read-only views, and HTML and Markdown import and export |
| `com.mohamedrejeb.richeditor:richeditor-compose-coil3` | An image loader for network images, built on Coil 3. See [Images](images.md) |
| `com.mohamedrejeb.richeditor:richeditor-compose-json` | JSON import and export. See [JSON import/export](json_import_export.md) |

Add the first one to your module's `build.gradle.kts` (`commonMain` in a multiplatform project), and the others when you need them:

```kotlin
implementation("com.mohamedrejeb.richeditor:richeditor-compose:1.3.0")
```

If you work with a coding agent, install the library's skill too. See [Using a coding agent](coding_agents.md).

## RichTextState

[`RichTextState`](rich_text_state.md) is a class that manages the state of the editor.

The `RichTextEditor` composable requires a `RichTextState` to manage the editor's state.

To create a `RichTextState`, use the `rememberRichTextState` function:

```kotlin
val state = rememberRichTextState()

RichTextEditor(
    state = state,
)
```

To start with content, pass an initializer. See [Starting with content](rich_text_state.md#starting-with-content):

```kotlin
@OptIn(ExperimentalRichTextApi::class)
val state = rememberRichTextState { setHtml(html) }
```

Check out [the full documentation](rich_text_state.md) for more info.

## Styling Spans

To style spans, `RichTextState` provides `toggleSpanStyle` method:

```kotlin
// Toggle a span style.
richTextState.toggleSpanStyle(SpanStyle(fontWeight = FontWeight.Bold))
```

To get the current span style of the selection, use `RichTextState.currentSpanStyle`:

```kotlin
// Get the current span style.
val currentSpanStyle = richTextState.currentSpanStyle
val isBold = currentSpanStyle.fontWeight == FontWeight.Bold
```

Check out [the full documentation](span_style.md) for more info.

## Styling Paragraphs

To style paragraphs, `RichTextState` provides `toggleParagraphStyle` method:

```kotlin
// Toggle a paragraph style.
richTextState.toggleParagraphStyle(ParagraphStyle(textAlign = TextAlign.Center))
```

To get the current paragraph style of the selection, use `RichTextState.currentParagraphStyle`:

```kotlin
// Get the current paragraph style.
val currentParagraphStyle = richTextState.currentParagraphStyle
val isCentered = currentParagraphStyle.textAlign == TextAlign.Center
```

Check out [the full documentation](paragraph_style.md) for more info.

## Supported Styling Formats

The styling formats supported by Compose Rich Editor:

### Text Formatting
* Bold
* Italic
* Underline
* Strikethrough
* Text color
* Background color
* Font size
* Any custom style using `SpanStyle`

### Paragraph Formatting
* Text Align
* Headings (H1..H6) - see [Headings](headings.md)
* Any custom style using `ParagraphStyle`

### Lists and Blocks
* Ordered List
* Unordered List
* Task List - see [Task Lists](task_lists.md)
* Quotes - see [Quotes](quotes.md)
* Dividers - see [Dividers](dividers.md)
* Formulas, shown as their LaTeX source - see [Formulas](formulas.md)
* Code spans and code blocks with syntax highlighting - see [Code Blocks](code_blocks.md)

### Links
* Hyperlinks - see [Links](links.md)

### Rich Content
* Images (with pluggable `ImageLoader`, Coil3 integration) - see [Images](images.md)
* Mentions, hashtags, slash commands via triggers - see [Mentions & Triggers](mentions_and_triggers.md)

The editor does not support these formats yet. A `RichTextDocument` that holds them can be shown with [`RichTextViewer`](viewer.md):

* Tables
