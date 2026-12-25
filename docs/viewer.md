# Document viewer

`RichTextViewer` shows a [`RichTextDocument`](rich_text_document.md) with every kind of block it can hold: headings, lists, tasks, quotes, alerts, code, tables, images, formulas and dividers. Each block is a composable of its own, and an app can replace headings, quotes, code, tables, images, dividers, formulas, and links in text with its own composables.

!!! note
    The viewer is new in 1.4 and marked `@ExperimentalRichTextApi`.

## Basic usage

```kotlin
RichTextViewer(document = document)
```

| Need | Use |
|---|---|
| Show a whole document, with tables, quotes and tasks | `RichTextViewer`, or `BasicRichTextViewer` without Material |
| Show short text that needs `maxLines`, or the content of a `RichTextState` | [`RichText`](rich_text_state.md) |
| Edit | `RichTextEditor` |

`RichTextViewer` is in `com.mohamedrejeb.richeditor.ui.material3` and takes its colors and typography from the theme. `BasicRichTextViewer` is in `com.mohamedrejeb.richeditor.ui`. There is no Material 2 version: pass a `RichTextStyle` to `BasicRichTextViewer`.

The viewer does not scroll, so it fits in a chat list. Give it a scrolling parent when the document can be taller than the screen. All blocks are composed, also those off the screen.

To let the user select text across blocks, put it in a `SelectionContainer`. List markers are copied with their items.

### Where the document comes from

For Markdown, give the viewer the text itself. See [AI answers](#ai-answers) for one that is still being written:

```kotlin
RichTextViewer(markdown = message.text)
```

Or read it into a document with `RichTextDocument.fromMarkdown(text)`. `RichTextDocument.fromJson(json)` reads
the JSON of the [`richeditor-compose-json`](json_import_export.md) module. Or build the document in code:

```kotlin
val document = RichTextDocument(
    blocks = listOf(
        RichTextBlock(text = "Plans", headingLevel = 2),
        RichTextBlock(
            type = RichTextBlockType.Table(
                RichTextTable(
                    header = listOf(RichTextTableCell("Plan"), RichTextTableCell("Price")),
                    rows = listOf(listOf(RichTextTableCell("Pro"), RichTextTableCell("$20"))),
                    columnAlignments = listOf(TextAlign.Start, TextAlign.End),
                ),
            ),
        ),
    ),
)
```

`state.toRichTextDocument()` gives the content of an editor. It has the tables, quotes, tasks and formulas that `setMarkdown`, `setHtml` and `setJson` load. Unknown blocks are in it until they are edited, see [Limitations](rich_text_document.md#limitations).

## AI answers

For a whole chat screen, see [Build an AI chat](ai_chat.md).

When the app keeps the whole answer as a string, pass it with each new piece, and say when it is done:

```kotlin
RichTextViewer(
    markdown = message.text,
    isStreaming = message.isGenerating,
)
```

The first text is read during composition, so a finished message has its size at once in a chat list. Later ones are read in the background, except on web, which has one thread. In a list, give each message its own `key`, or a place that gets another message shows the old one until the new one is read. For very long answers, keep a `RichTextStreamState` outside of the list and fill it with `setMarkdown`, which reads in the background.

`RichTextStreamState` keeps the stream outside of the composable, in a view model for example:

```kotlin
class ChatViewModel(private val api: ChatApi) : ViewModel() {
    val answer = RichTextStreamState()
    private var job: Job? = null

    fun send(prompt: String) {
        val previous = job
        previous?.cancel()
        job = viewModelScope.launch {
            previous?.join()
            answer.setMarkdown("")
            answer.appendAll(api.stream(prompt))
        }
    }

    fun stop() { job?.cancel() }
}

@Composable
fun Answer(viewModel: ChatViewModel) {
    RichTextViewer(state = viewModel.answer)
}
```

| Member | What it does |
|---|---|
| `appendAll(chunks)` | Adds the pieces of a `Flow<String>`. The answer is finished when the flow ends, when it fails and when the job is cancelled |
| `append(chunk)`, `finish()` | The same by hand. Call them from one coroutine at a time |
| `setMarkdown(markdown)` | Replaces the text with one that is whole. Cancel a running `appendAll` first |
| `markdown` | The text exactly as it was received |
| `document` | What it makes so far, for `editorState.setRichTextDocument(answer.document)` |
| `isStreaming` | Whether more is expected. It turns false before `document` has the final text, so save the document after `appendAll` or `finish` returned |

Both read only the end of the text again when more arrives, and only the blocks that change are drawn again. The end is usually the last block. A long list or a long code block is one block, so all of it is read again.

### Unfinished text

While more is expected, the end of the text is shown the way it will most likely look:

| So far | Shown |
|---|---|
| `**bol`, `*bol`, `~~bol`, `` `bol `` | The text with its formatting |
| `[docs](https://exa` | "docs" as text, and a link once it is closed |
| `![chart](https://exa` | Nothing until it is closed |
| The first line of a table that starts with `|` | Nothing until the line below it is there |
| `##`, `- `, `1.`, `**` and others that only start something | Nothing until text follows |
| A fenced code block without its end | A code block. Its `CodeBlockInfo` has `isComplete = false` |
| A `$$` or `\[` formula without its end | Its source. The `math` entry is given it once it is closed |

These are guesses, so text can change its look when more of it arrives. When the answer is finished, it is shown as `RichTextDocument.fromMarkdown` reads the whole text.

An entry for a language that needs all of the code waits for it. When the user stops the answer in the middle of the block, `isComplete` is true as well, so the diagram has to accept code that is cut off:

```kotlin
RichTextViewer(state = viewModel.answer) {
    codeBlock("mermaid") { block ->
        if (block.isComplete) Diagram(block.code) else DefaultContent()
    }
}
```

Keep a value that changes with every piece, such as a `var` of the composable, out of the trailing lambda. It makes every block compose again.

## Replacing a block

The trailing lambda has a function for each kind of block that can be replaced:

```kotlin
RichTextViewer(document = document) {
    codeBlock("mermaid", "chart") { block -> Diagram(block.code) }
    codeBlock { block ->
        Column {
            Text(block.language ?: "code")
            DefaultContent()
        }
    }
    math { formula -> Latex(formula.latex) }
}
```

`DefaultContent()` draws the library's version of the block, so you can put something around it.

| Function | Is given |
|---|---|
| `heading` | The level, 1 to 6. The default content holds the text |
| `quote` | The `RichTextQuote`, with its depth and its alert. The default content holds the blocks in the quote |
| `codeBlock(languages)` | A `CodeBlockInfo` with the `code`, the `language`, and `isComplete`, which is false [while the block is still being written](#unfinished-text) |
| `table` | The `RichTextTable` |
| `image` | An `ImageBlockInfo` with the `image` and its `linkUrl`, for an image that is a paragraph of its own |
| `divider` | Nothing |
| `math` | A `MathBlockInfo` with the `latex` source, for a formula on a line of its own |

- `codeBlock` with languages goes before `codeBlock` without any. Upper and lower case are the same.
- When a kind has several entries, the last one counts. An app can keep its entries in one function and still replace one of them on a screen:

```kotlin
fun RichTextViewerScope.appBlocks() {
    codeBlock("mermaid") { block -> Diagram(block.code) }
    math { formula -> Latex(formula.latex) }
}

RichTextViewer(document = document) { appBlocks() }
```

- The library has no formula renderer. Without a `math` entry the source is shown in a fixed-width font. [Formulas and diagrams](editor_blocks.md#formulas-and-diagrams) names two libraries that fit.
- Text, list items and images between words cannot be replaced.

## Replacing formulas and links in text

`inlineMath` replaces the formulas between words, and `link` the links that you pick, such as the citations of an AI answer:

```kotlin
RichTextViewer(document = document) {
    inlineMath { formula -> Latex(formula.latex, fontSize = formula.textStyle.fontSize) }
    link(matches = { it.url.startsWith("cite:") }) { link ->
        CitationChip(number = link.text, onClick = { openSource(link.url) })
    }
}
```

| Function | Is given |
|---|---|
| `inlineMath` | An `InlineMathInfo` with the `latex` source and the `textStyle` around it |
| `link(matches)` | A `LinkInfo` with the `url`, the `text` and the `textStyle` around it. Without `matches` it replaces every link |

- They work in paragraphs, headings, list items, quotes and table cells. `textStyle` is the style of that text, with a size, a color or bold that covers the whole formula or link, so use it to match a heading. In `BasicRichTextViewer`, a color that you did not set is unspecified, and outside headings so is a size.
- There is no `DefaultContent()` for them.
- The content can have any size and can change it later. It sits in the line, centered on the text, and is never wider than the text, or than 240 dp in a table cell. On Android, content that is taller than the lines brings the other lines closer together, as an image does.
- Do not use `BoxWithConstraints`, a lazy list or another `SubcomposeLayout` in the content. A table, a parent with `IntrinsicSize` and a row that scrolls sideways ask the content for its size, and Compose throws when such a layout is asked.
- The content has to react to taps itself. When several `link` entries match, the last one counts, so put one without `matches` first, unlike `codeBlock`, and links that match none stay as they are. A link with a line break in a list item is replaced once for each line.
- `javascript:`, `vbscript:` and `data:` links are never handed to an entry. Check every other scheme before you open it when documents come from other people.
- The content cannot be selected. A selection that is copied has the character `U+FFFC` in its place, so offer a copy button for the whole answer if that matters.

## Style

`RichTextStyle` holds the space between blocks and the look of each kind. Start from the defaults and change what you need:

```kotlin
val defaults = RichTextViewerDefaults.style()

RichTextViewer(
    document = document,
    style = defaults.copy(
        blockSpacing = 16.dp,
        quote = defaults.quote.copy(barColor = MaterialTheme.colorScheme.primary),
    ),
)
```

| Property | Type | What it sets |
|---|---|---|
| `blockSpacing` | `Dp` | The space between two blocks |
| `headings` | `Map<HeadingStyle, TextStyle>` | The typography of each level, applied over the default of that level |
| `list` | `ListStyle` | Indent, space between items, color of markers |
| `links` | `TextLinkStyles` | The style of links, also when hovered, focused or pressed |
| `inlineCode` | `InlineCodeStyle` | Font, background and corners of code in text |
| `codeBlock` | `CodeBlockStyle` | Background, shape, padding, font, token colors, long lines, copy button |
| `quote` | `QuoteStyle` | The bar, the text color, and the title and color of each kind of alert |
| `table` | `TableStyle` | Lines, first row, padding, copy button |
| `dividerColor` | `Color` | The color of a divider |

The settings in `state.config` belong to `RichTextState` and have no effect here.

### Other languages

The alert titles and the descriptions of the copy buttons are in English. To translate them, pass your own titles, turn the buttons off and add translated ones:

```kotlin
val defaults = RichTextViewerDefaults.style()
val note = AlertStyle(title = stringResource(Res.string.note), color = MaterialTheme.colorScheme.primary)

RichTextViewer(
    document = document,
    style = defaults.copy(
        quote = defaults.quote.copy(alerts = defaults.quote.alerts + (RichTextAlert.Note to note)),
        codeBlock = defaults.codeBlock.copy(showCopyButton = false),
        table = defaults.table.copy(showCopyButton = false),
    ),
) {
    codeBlock { block ->
        Column {
            DefaultContent()
            CodeBlockCopyButton(block.code, contentDescription = stringResource(Res.string.copy_code))
        }
    }
    table { table ->
        Column {
            DefaultContent()
            TableCopyButton(table, contentDescription = stringResource(Res.string.copy_table))
        }
    }
}
```

## How blocks are drawn

- **Tables** wrap the text of their cells to fit, and only break a word that is too long for a column of 240 dp. In a cell with an image, a shorter word can break too. A table that is still too wide scrolls sideways. The copy button copies it as a Markdown table, with formulas between dollar signs, or between `\(` and `\)`, and `<br>` for a line break in a cell. Images in a cell are at most 240 dp wide.
- **Code** scrolls sideways when a line is too long. Set `CodeBlockOverflow.Wrap` in `CodeBlockStyle` to wrap instead. On web there is no fixed-width font, so load one and set it in `CodeBlockStyle` and `InlineCodeStyle`.
- **Images** come from the `imageLoader`, as in [`RichText`](images.md). They are never wider than the viewer. An image without data, also while it loads, is shown as its description. On Android, a paragraph with an image that is taller than its lines does not use the line height of your style, so its lines are closer together.
- **Tasks** show a checkbox that cannot be tapped.
- **Links** open with `LocalUriHandler`. Links that start with `javascript:`, `vbscript:` or `data:` are shown as text. Every other scheme opens, `file:` too, so check it in a `UriHandler` of your own when documents come from other people.
- **Mentions** are shown in the link color. They do not react to taps.
- **Custom span styles** are drawn, with the default values of `RichTextConfig`. One that adds its own content with `appendCustomContent` is shown as its text.
- Quotes more than 6 deep and lists more than 9 deep are drawn at that depth. A font size, line height or letter spacing above 200 sp in a document is ignored. The length of a document and the number of its images are not limited. Compose throws when a layout gets too high, which many tall images or thousands of lines of large text can cause, so limit both yourself when a document comes from other people.
