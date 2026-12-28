# Compose Rich Editor

A rich text editor for Jetpack Compose and Compose Multiplatform, on Android, iOS, desktop and the web.

[![Kotlin](https://img.shields.io/badge/kotlin-2.4.20-blue.svg?logo=kotlin)](http://kotlinlang.org)
[![Compose](https://img.shields.io/badge/compose-1.12.1-blue.svg?logo=jetpackcompose)](https://www.jetbrains.com/lp/compose-multiplatform)
[![Apache-2.0](https://img.shields.io/badge/License-Apache%202.0-green.svg)](https://opensource.org/licenses/Apache-2.0)
[![Maven Central](https://img.shields.io/maven-central/v/com.mohamedrejeb.richeditor/richeditor-compose)](https://search.maven.org/search?q=g:%22com.mohamedrejeb.richeditor%22%20AND%20a:%22richeditor-compose%22)

![Compose Rich Editor: an editor with a toolbar, a heading, a mention, an automatic link, a list and a code block](images/cover-light.png#only-light)
![Compose Rich Editor: an editor with a toolbar, a heading, a mention, an automatic link, a list and a code block](images/cover-dark.png#only-dark)

You keep the document in a `RichTextState` and show it in an editor or a read-only view. Your toolbar calls the state to format text, and the state tells the toolbar what the selection looks like. The same state loads and saves HTML, Markdown and JSON.

## Features

- **One state, any editor**: edit with `RichTextEditor`, `OutlinedRichTextEditor` or the undecorated `BasicRichTextEditor`, all built on the state-based `BasicTextField`, and show the result read-only with `RichText`. See [RichTextState](rich_text_state.md).
- **Text and paragraphs**: bold, italic, underline, strikethrough, colours, alignment, [headings](headings.md) H1 to H6, [numbered and bulleted lists](ordered_unordered_lists.md) with your own markers and indents, and [task lists](task_lists.md).
- **[Quotes](quotes.md), [dividers](dividers.md), [tables](tables.md) and [formulas](formulas.md)**: they stay in the document through HTML, Markdown and JSON. The editor shows a table as its Markdown and a formula as its LaTeX.
- **[Document viewer](viewer.md)**: `RichTextViewer` shows a whole document block by block, with tables drawn as tables, and Markdown from an AI model while it is still being written. See [Build an AI chat](ai_chat.md).
- **[Code blocks](code_blocks.md)**: syntax highlighting for 16 languages, with colours, shapes and tokenizers you can replace. The read-only `RichText` can also show a copy button and scroll long lines sideways.
- **[Links](links.md)**: add, edit and remove links. A URL you type or paste becomes a link on its own.
- **[Images](images.md)**: inline images loaded by an `ImageLoader` you choose, with Coil 3 support in `richeditor-compose-coil3`.
- **Markdown shortcuts**: `- ` and `1. ` start a list as you type, and you can turn on `# ` for headings and `**bold**` style marks. See [Editor features](features.md).
- **[Mentions and triggers](mentions_and_triggers.md)**: `@` mentions, `#` tags and `/` commands that become single tokens.
- **[Highlights](highlights.md)**: draw marks such as search matches over the text without changing the document.
- **Import and export**: [HTML](html_import_export.md) and [Markdown](markdown_import_export.md) in the core library, and lossless [JSON](json_import_export.md) in `richeditor-compose-json`.
- **Undo and redo**: an edit history that includes formatting changes.

![Four screens of the sample app: headings, code blocks, mentions and Markdown export](images/screenshots-light.png#only-light)
![Four screens of the sample app: headings, code blocks, mentions and Markdown export](images/screenshots-dark.png#only-dark)

These screens come from the [sample app](https://github.com/MohamedRejeb/compose-rich-editor/tree/main/sample). [Try it in your browser](https://compose-richeditor.netlify.app/).

## Platform support

| Platform | Targets |
|----------|---------|
| Android  | API 23 and up |
| iOS      | `iosArm64`, `iosSimulatorArm64` |
| Desktop  | JVM 17 and up |
| Web      | `js`, `wasmJs` |

## Compatibility

| Kotlin version | Compose version | Compose Rich Editor version |
|----------------|-----------------|-----------------------------|
| 2.4.20         | 1.12.1          | 1.4.0                       |
| 2.4.20         | 1.12.1          | 1.3.0                       |
| 2.4.10         | 1.12.0          | 1.2.1                       |
| 2.4.10         | 1.11.1          | 1.1.0                       |
| 2.4.0          | 1.11.1          | 1.0.0                       |

## Quick start

Add the dependency to your module `build.gradle.kts` file (`commonMain` in a multiplatform project):

```kotlin
implementation("com.mohamedrejeb.richeditor:richeditor-compose:1.4.0")
```

Create a state and give it to an editor:

```kotlin
val state = rememberRichTextState()

RichTextEditor(state = state)
```

Format the selection from your toolbar, and read the current format to show which buttons are on:

```kotlin
state.toggleSpanStyle(SpanStyle(fontWeight = FontWeight.Bold))
state.toggleUnorderedList()
state.setHeadingStyle(HeadingStyle.H2)

val isBold = state.currentSpanStyle.fontWeight == FontWeight.Bold
```

Load and save HTML or Markdown:

```kotlin
state.setHtml("<p>Hello <b>world</b></p>")
val markdown = state.toMarkdown()
```

## Next steps

- [Getting started](getting_started.md) walks through styling text and paragraphs. [Links](links.md) and [lists](ordered_unordered_lists.md) have their own pages.
- [Using a coding agent](coding_agents.md) adds a skill that teaches your agent this library.
- [Upgrading to 1.4](upgrading_1_4.md) lists what changed since 1.3.
- [The sample code](https://github.com/MohamedRejeb/compose-rich-editor/tree/main/sample/common/src/commonMain/kotlin/com/mohamedrejeb/richeditor/sample/common) has focused demos of most features.

## License

```markdown
Copyright 2023 Mohamed Rejeb

Licensed under the Apache License, Version 2.0 (the "License");
you may not use this file except in compliance with the License.
You may obtain a copy of the License at

   http://www.apache.org/licenses/LICENSE-2.0

Unless required by applicable law or agreed to in writing, software
distributed under the License is distributed on an "AS IS" BASIS,
WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
See the License for the specific language governing permissions and
limitations under the License.
```
