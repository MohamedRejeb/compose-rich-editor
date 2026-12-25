---
name: compose-rich-editor
description: Builds, fixes and upgrades rich text editors and viewers with Compose Rich Editor (com.mohamedrejeb.richeditor, RichTextState, RichTextEditor, RichText) in Jetpack Compose and Compose Multiplatform. Use when code imports com.mohamedrejeb.richeditor, or when a Compose app needs a WYSIWYG editor, a formatting toolbar, HTML or Markdown display and editing, @mentions, or syntax-highlighted code blocks.
license: Apache-2.0
metadata:
  library: com.mohamedrejeb.richeditor:richeditor-compose
  library-version: "1.3.0"
---

# Compose Rich Editor

One class, `RichTextState`, holds the document. Editors and viewers draw it, a toolbar calls methods on it, and it loads and saves HTML, Markdown and JSON.

## Before writing code

1. Find the version the project uses (`libs.versions.toml` or `build.gradle.kts`). This skill describes 1.3.0. If the project is on another version, read [references/upgrading.md](references/upgrading.md) first.
2. Check the Kotlin and Compose versions. 1.3.0 is built with Kotlin 2.4.20 and Compose Multiplatform 1.12.1. Do not raise the project's Kotlin or Compose version without telling the user.
3. Use the import package that matches the app's design system. `ui.material3`, `ui.material` and `ui` contain composables with similar names.

## Dependencies

All artifacts are on Maven Central and share one version. In a multiplatform project they go in `commonMain`.

| Artifact | Add it for |
|---|---|
| `com.mohamedrejeb.richeditor:richeditor-compose:1.3.0` | Everything except the two rows below |
| `com.mohamedrejeb.richeditor:richeditor-compose-coil3:1.3.0` | Showing network images with Coil 3 |
| `com.mohamedrejeb.richeditor:richeditor-compose-json:1.3.0` | `toJson()` and `setJson()`, and since 1.4.0 `RichTextDocument.fromJson()` |

Targets: Android (API 23+), iOS (`iosArm64`, `iosSimulatorArm64`), desktop JVM 17+, `js` and `wasmJs`.

## Smallest editor

```kotlin
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import com.mohamedrejeb.richeditor.model.rememberRichTextState
import com.mohamedrejeb.richeditor.ui.material3.RichTextEditor

@Composable
fun NoteEditor(onSave: (html: String) -> Unit) {
    val state = rememberRichTextState()

    Column {
        TextButton(
            onClick = { state.toggleSpanStyle(SpanStyle(fontWeight = FontWeight.Bold)) },
            // Keeps focus, and with it the selection, in the editor.
            modifier = Modifier.focusProperties { canFocus = false },
        ) {
            Text("Bold")
        }
        RichTextEditor(state = state, modifier = Modifier.fillMaxWidth())
        TextButton(onClick = { onSave(state.toHtml()) }) {
            Text("Save")
        }
    }
}
```

## Pick a composable

| Need | Composable | Package |
|---|---|---|
| Material 3 editor | Filled: `RichTextEditor`. Outlined: `OutlinedRichTextEditor`, which needs `@OptIn(ExperimentalMaterial3Api::class)` | `com.mohamedrejeb.richeditor.ui.material3` |
| Material 2 editor | `OutlinedRichTextEditor` only. The filled `RichTextEditor` there is deprecated and does not compile | `com.mohamedrejeb.richeditor.ui.material` |
| Editor with your own design | `BasicRichTextEditor` | `com.mohamedrejeb.richeditor.ui` |
| Read-only text | `RichText` | `ui.material3` or `ui.material` |
| Read-only text without Material | `BasicRichText` | `com.mohamedrejeb.richeditor.ui` |
| The Markdown answer of an AI model, also while it comes in, since 1.4.0 | `RichTextViewer(markdown = text, isStreaming = isGenerating)`, or `BasicRichTextViewer` without Material, see [references/viewer.md](references/viewer.md) | `ui.material3` or `ui` |
| A whole `RichTextDocument` with tables, quotes, tasks or formulas, since 1.4.0 | `RichTextViewer`, or `BasicRichTextViewer` without Material, see [references/viewer.md](references/viewer.md) | `ui.material3` or `ui` |
| Tables, images, or the app's own blocks as composables inside an editor, since 1.5.0 | The editors above with `blocks = { }`, see [references/code-and-images.md](references/code-and-images.md) | |
| Read-only text with "See more" | `ExpandableRichText` | `ui.material3` |

To show the content of a `RichTextState`, use `RichText`. Do not use an editor with `readOnly = true` for that: an editor draws no images unless `config.embeddedBlocks` turns them on (since 1.5.0), and does not react to taps on links and tokens.

## Rules that prevent the common mistakes

- **There is no `value` or `onValueChange`.** Pass a `RichTextState`. Read changes from the state, see [references/content.md](references/content.md).
- **`state.annotatedString` is read-only output.** Load content with `setHtml`, `setMarkdown`, `setText`, `setJson`, `setRichTextDocument` or `setAnnotatedString`. There is no `VisualTransformation`.
- **Toolbar buttons must not take focus.** A focused button collapses the selection, so the style applies to nothing. Put `Modifier.focusProperties { canFocus = false }` on each one.
- **Test decorations with `contains`.** Underline and strikethrough share `textDecoration`, so `== TextDecoration.Underline` is false when both are on.
- **Use the dedicated calls for structure.** Headings are `setHeadingStyle(HeadingStyle.H1)`, not a large bold `SpanStyle`. Lists are `toggleUnorderedList()` and `toggleOrderedList()`, not typed bullet characters.
- **Inline code and code blocks are different.** `toggleCodeSpan()` is inline code. A code block is only created by loading or pasting one, or since 1.5.0 with `insertCodeBlock(code, language)`; no call turns a paragraph into a code block.
- **Loading replaces everything.** The `set...` functions clear the undo history. Use `insertHtml` or `insertMarkdown` to add to what is there. Each call is one undo step. Before 1.4 those two do not record a step, and the next undo also discards what they inserted.
- **Ranges count list markers.** Selections, ranges and highlights are offsets in `annotatedString.text`, where a list item starts with its marker, such as `• `. The `text` of a `RichTextBlock` has no markers, so its offsets differ.
- **Experimental API needs an opt-in.** Annotate with `@OptIn(ExperimentalRichTextApi::class)` from `com.mohamedrejeb.richeditor.annotation`. `RichText` and `BasicRichText` need it too, because some of their parameters have experimental types. It is also needed for JSON, the document model, mentions, images, code block options, highlights and `config.features`.
- **The library does not sanitize HTML.** It does not run scripts, but link URLs are kept as they are. For untrusted content, check the URL in a custom `UriHandler`. Images load without a click: leave `RichTextFeature.Image` out of `config.features`, or use an `ImageLoader` that accepts only your own hosts. Sanitize `toHtml()` output before a website shows it. Some content also crashes or freezes the app in layout or on paste, and before 1.4 while loading. Load it as shown under "Content from other people" in [references/content.md](references/content.md).

## Formatting calls

| Task | Call | Read it back |
|---|---|---|
| Bold, italic, color, size | `toggleSpanStyle(SpanStyle(...))` | `currentSpanStyle` |
| Alignment, line height, direction | `toggleParagraphStyle(ParagraphStyle(...))` | `currentParagraphStyle` |
| Heading | `setHeadingStyle(HeadingStyle.H2)`, back with `HeadingStyle.Normal` | `currentHeadingStyle` |
| Bulleted, numbered list | `toggleUnorderedList()`, `toggleOrderedList()` | `isUnorderedList`, `isOrderedList` |
| Quote (since 1.4.0, experimental) | `toggleQuote()` | `isQuote` |
| Divider (since 1.4.0, experimental) | `insertDivider()` | none |
| Task list, a checkbox per item (since 1.4.0, experimental) | `toggleTaskList()`, `toggleTaskListItemChecked()` | `isTaskList`, `isTaskListItemChecked` |
| List nesting | `increaseListLevel()`, `decreaseListLevel()` | `canIncreaseListLevel`, `canDecreaseListLevel` |
| Inline code | `toggleCodeSpan()` | `isCodeSpan` |
| Link on the selection | `addLinkToSelection(url)` | `isLink`, `selectedLinkUrl`, `selectedLinkText` |
| Table, image, formula, code block (since 1.5.0, experimental) | `insertTable(table)`, `insertImage(url)`, `insertMathBlock(latex)`, `insertCodeBlock(code, language)` | none |
| Link with new text | `addLink(text, url)` | |
| Change, remove a link | `updateLink(url)`, `removeLink()` | |
| Undo, redo | `history.undo()`, `history.redo()` | `history.canUndo`, `history.canRedo` |

The toggles act on the selection. With no selection they set the style of the text typed next. `addSpanStyle` and `removeSpanStyle` also take a `TextRange`.

## Read the file for the task

- Toolbar, link dialog, Material icons: [references/toolbar.md](references/toolbar.md)
- Load, save, observe, restore and test content: [references/content.md](references/content.md)
- `@mentions`, `#tags`, `/commands`: [references/mentions.md](references/mentions.md)
- Code blocks, syntax highlighting, images: [references/code-and-images.md](references/code-and-images.md)
- Show an AI answer or a document with tables, quotes and tasks, or replace how blocks, formulas and links are drawn (since 1.4.0): [references/viewer.md](references/viewer.md)
- Limit formatting, Markdown shortcuts, colors, lists, search highlights, custom spans: [references/configuration.md](references/configuration.md)
- Another library version, or code that no longer compiles: [references/upgrading.md](references/upgrading.md)

The full documentation for a version is Markdown in its Git tag, for example `https://raw.githubusercontent.com/MohamedRejeb/compose-rich-editor/v1.3.0/docs/links.md`. Read it from the project's own version when a detail is not here. Do not guess a function name: if it is not in this skill or in the documentation, look in the library's sources.

## Check the result

Compile the module. Then check the behavior in a unit test on `RichTextState`, which needs no UI, as shown in [references/content.md](references/content.md).
