# Compose Rich Editor

A rich text editor for Jetpack Compose and Compose Multiplatform, on Android, iOS, desktop and the web.

[![Kotlin](https://img.shields.io/badge/kotlin-2.4.20-blue.svg?logo=kotlin)](http://kotlinlang.org)
[![Compose](https://img.shields.io/badge/compose-1.12.1-blue.svg?logo=jetpackcompose)](https://www.jetbrains.com/lp/compose-multiplatform)
[![MohamedRejeb](https://raw.githubusercontent.com/MohamedRejeb/MohamedRejeb/main/badges/mohamedrejeb.svg)](https://github.com/MohamedRejeb)
[![Apache-2.0](https://img.shields.io/badge/License-Apache%202.0-green.svg)](https://opensource.org/licenses/Apache-2.0)
[![API](https://img.shields.io/badge/API-23%2B-brightgreen.svg?style=flat)](https://android-arsenal.com/api?level=23)
[![Maven Central](https://img.shields.io/maven-central/v/com.mohamedrejeb.richeditor/richeditor-compose)](https://search.maven.org/search?q=g:%22com.mohamedrejeb.richeditor%22%20AND%20a:%22richeditor-compose%22)

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/images/cover-dark.png">
  <img src="docs/images/cover-light.png" alt="Compose Rich Editor: an editor with a toolbar showing a heading, a mention, a highlight, an automatic link, a list and a Kotlin code block" width="880">
</picture>

**[Documentation](https://mohamedrejeb.github.io/compose-rich-editor/)** · **[Getting started](https://mohamedrejeb.github.io/compose-rich-editor/getting_started/)** · **[Web demo](https://compose-richeditor.netlify.app/)** · **[Releases](https://github.com/MohamedRejeb/compose-rich-editor/releases)**

- **One state, any editor**: `RichTextState` holds the document. Edit it with `RichTextEditor`, `OutlinedRichTextEditor` or the undecorated `BasicRichTextEditor`, all built on the state-based `BasicTextField`, and show it read-only with `RichText`.
- **Text and paragraphs**: bold, italic, underline, strikethrough, colours, alignment, headings H1 to H6, and numbered, bulleted and task lists with your own markers and indents.
- **Quotes, dividers, tables and formulas**: they stay in the document through HTML, Markdown and JSON. The editor shows a table as its Markdown and a formula as its LaTeX.
- **Document viewer**: `RichTextViewer` shows a whole document block by block, with tables drawn as tables, and Markdown from an AI model while it is still being written.
- **Code blocks**: syntax highlighting for 16 languages, with colours, shapes and tokenizers you can replace. The read-only `RichText` can also show a copy button and scroll long lines sideways.
- **Links**: add, edit and remove links. A URL you type or paste becomes a link on its own.
- **Images**: inline images loaded by an `ImageLoader` you choose, with Coil 3 support in `richeditor-compose-coil3`.
- **Markdown shortcuts**: `- ` and `1. ` start a list as you type, and you can turn on `# ` for headings and `**bold**` style marks.
- **Mentions and triggers**: `@` mentions, `#` tags and `/` commands that become single tokens.
- **Highlights**: draw marks such as search matches over the text without changing the document.
- **Import and export**: HTML and Markdown in the core library, and lossless JSON in `richeditor-compose-json`.
- **Undo and redo**: an edit history that includes formatting changes.

<div align="center"><a href="https://github.com/Safouene1/support-palestine-banner/blob/master/Markdown-pages/Support.md"><img src="https://raw.githubusercontent.com/Safouene1/support-palestine-banner/master/banner-project.svg" alt="Support Palestine" width="100%"></a></div>

## Screenshots

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/images/screenshots-dark.png">
  <img src="docs/images/screenshots-light.png" alt="Four screens of the sample app: headings, code blocks, mentions and Markdown export" width="880">
</picture>

These screens come from the [sample app](sample), which runs on Android, iOS, desktop and the web. [Try it in your browser](https://compose-richeditor.netlify.app/).

## Installation

[![Maven Central](https://img.shields.io/maven-central/v/com.mohamedrejeb.richeditor/richeditor-compose)](https://search.maven.org/search?q=g:%22com.mohamedrejeb.richeditor%22%20AND%20a:%22richeditor-compose%22)

Add the dependency to your module `build.gradle.kts` file (`commonMain` in a multiplatform project):

```kotlin
implementation("com.mohamedrejeb.richeditor:richeditor-compose:1.4.0")

// Optional: network images loaded with Coil 3
implementation("com.mohamedrejeb.richeditor:richeditor-compose-coil3:1.4.0")

// Optional: save and load documents as JSON
implementation("com.mohamedrejeb.richeditor:richeditor-compose-json:1.4.0")
```

| Platform | Targets |
|----------|---------|
| Android  | API 23 and up |
| iOS      | `iosArm64`, `iosSimulatorArm64` |
| Desktop  | JVM 17 and up |
| Web      | `js`, `wasmJs` |

| Kotlin version | Compose version | Compose Rich Editor version |
|----------------|-----------------|-----------------------------|
| 2.4.20         | 1.12.1          | 1.4.0                       |
| 2.4.20         | 1.12.1          | 1.3.0                       |
| 2.4.10         | 1.12.0          | 1.2.1                       |
| 2.4.10         | 1.11.1          | 1.1.0                       |
| 2.4.0          | 1.11.1          | 1.0.0                       |

Coming from 1.3? Read [Upgrading to 1.4](https://mohamedrejeb.github.io/compose-rich-editor/upgrading_1_4/).

## Usage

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

Learn more about [the state](https://mohamedrejeb.github.io/compose-rich-editor/rich_text_state/), [code blocks](https://mohamedrejeb.github.io/compose-rich-editor/code_blocks/), [links](https://mohamedrejeb.github.io/compose-rich-editor/links/), [mentions](https://mohamedrejeb.github.io/compose-rich-editor/mentions_and_triggers/) and [import and export](https://mohamedrejeb.github.io/compose-rich-editor/html_import_export/) in the [documentation](https://mohamedrejeb.github.io/compose-rich-editor/).

Using a coding agent? The [agent skill](https://mohamedrejeb.github.io/compose-rich-editor/coding_agents/) teaches it how to use this library.

## Contribution

If you have found an error in this library, please file an [issue](https://github.com/MohamedRejeb/compose-rich-editor/issues).

Feel free to help out by sending a pull request :heart:.

[Code of Conduct](CODE_OF_CONDUCT.md)

## Find this library useful? :heart:

Support it by joining __[stargazers](https://github.com/MohamedRejeb/compose-rich-editor/stargazers)__ for this repository. :star:

Also, __[follow me](https://github.com/MohamedRejeb)__ on GitHub for more libraries! 🤩

You can always <a href="https://www.buymeacoffee.com/MohamedRejeb"><img src="https://img.buymeacoffee.com/button-api/?text=Buy me a coffee&emoji=&slug=MohamedRejeb&button_colour=FFDD00&font_colour=000000&font_family=Cookie&outline_colour=000000&coffee_colour=ffffff"></a>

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
