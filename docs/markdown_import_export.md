# Markdown Import and Export

The Rich Text Editor supports converting between Markdown and rich text content. This allows you to:
- Save editor content as Markdown
- Load content from Markdown files
- Integrate with Markdown-based systems
- Support platforms like GitHub that use Markdown

## Importing Markdown

To convert Markdown to `RichTextState`, use the `setMarkdown` method:

```kotlin
// Basic formatting
val simpleMarkdown = """
    **Bold** and *italic* text with ~~strikethrough~~
""".trimIndent()
richTextState.setMarkdown(simpleMarkdown)

// Complex structure
val complexMarkdown = """
    # Heading 1
    ## Heading 2

    Paragraph with **bold** and *italic* text.

    * Unordered list item 1
    * Unordered list item 2

    1. Ordered list item 1
    2. Ordered list item 2

    [Link to Example](https://example.com)

    `Code span example`
""".trimIndent()
richTextState.setMarkdown(complexMarkdown)
```

## Exporting to Markdown

To convert `RichTextState` to Markdown, use the `toMarkdown` method:

```kotlin
val markdown = richTextState.toMarkdown()
println(markdown) // Outputs formatted Markdown string
```

## Documents

`RichTextDocument.fromMarkdown` and `toMarkdown` are new in 1.4 and marked `@ExperimentalRichTextApi`. They read and write a [document](rich_text_document.md)
without an editor, also with tables, which the editor has no form for yet:

```kotlin
val document = RichTextDocument.fromMarkdown(answer)
val markdown = document.toMarkdown()
```

| Markdown | In the document |
|---|---|
| Rows of cells between bars, with a line of dashes below the first row | A table, with the alignment of its columns |
| `> text`, `> [!NOTE]` | A quote, an alert |
| `- [ ] text`, `- [x] text` | A task |
| `---` | A divider |
| `$x$`, `\(x\)` | A formula in the text |
| `$$` or `\[` on lines of their own, a `math` code block | A formula on its own line |
| Four spaces in front of a line | Code |

Prices such as `$5 and $10` stay text. A formula in the text is written with dollar signs, or as
`\(x\)` where those would not be read again, and one on its own line with `$$` or as a `math` code block. A line
end in a paragraph stays a line end, and an empty line starts a new paragraph.

To show a document, use [`RichTextViewer`](viewer.md). It also takes Markdown, and an [AI answer](viewer.md#ai-answers) that is still being written. To edit Markdown, use `setMarkdown`.

## Supported Markdown Syntax

The following Markdown syntax elements are supported:

### Text Formatting
- `**text**` or `__text__` - Bold text
- `*text*` or `_text_` - Italic text
- `~~text~~` - Strikethrough text
- `<u>text</u>` - Underlined text. Markdown has no underline syntax, so the HTML tag is used
- `` `code` `` - Code spans
- Fenced code with a language after the opening fence - Code blocks (see [Code Blocks](code_blocks.md))

### Escapes and entities
- `\*`, `\_`, `\#` and so on - The character itself, not formatting. `\(x\)`, and `\[x\]` on lines of its own, are [formulas](formulas.md#markdown)
- `&amp;`, `&lt;`, `&#42;` and other HTML entities - The character they stand for

Export escapes text that Markdown could read as formatting: the text `*a*` is written as `\*a\*`, and `2*3` as `2\*3`, while
`2 * 3` and `snake_case` stay as they are. At the end of bold, italic or struck text, `*` and `~` are written as entities, such as `**5&#42;**`. So Markdown that a user types into the editor as text comes back as text.
Not covered is text between two `$$`, which is a [formula](formulas.md#markdown) when it is loaded again. In an editor without `RichTextFeature.Math`, a pair of `$` in two different paragraphs is not covered either.

To turn typed Markdown into formatting, pass `toText()` to `setMarkdown`. That replaces the whole content, so it is for an editor
that only holds plain text. Turn off `config.listTypingShortcutsEnabled` in such an editor: with it, a typed `- ` starts a list, and
`toText()` writes its items with `•`, which `setMarkdown` does not read as a list. In an editor that also has formatting,
`config.inlineTypingShortcutsEnabled` (experimental, needs `@OptIn(ExperimentalRichTextApi::class)`) formats `**a**` while the user types.

Before 1.4, `setMarkdown` showed escapes and entities as they are written, and `toMarkdown()` did not write them. Markdown that
an earlier version saved can load differently for that reason: the text `C:\_tmp` was saved as it is, and is now read as `C:_tmp`.

### Headings
- `# Title` through `###### Title` - ATX headings H1..H6 (see [Headings](headings.md))
- `Title` with a line of `===` or `---` below it - Underlined headings H1 and H2, from 1.4. Export writes them with `#`

### Lists
- `* item` or `- item` - Unordered list items
- `1. item` - Ordered list items
- `- [ ] item` and `- [x] item` - [Tasks](task_lists.md#markdown), also numbered as `1. [ ] item`
- Nested lists with proper indentation

### Quotes
- `> text` - [Quotes](quotes.md), from 1.4. The empty lines around a quote only separate it from the text, and an empty paragraph there is written as `<br>`
- `> [!NOTE]` - Alerts, from 1.4. Markdown has the kinds note, tip, important, warning and caution. An alert of another kind is written as a plain quote

### Links
- `[text](url)` - Hyperlinks
- `[text][name]`, with `[name]: url` on a line of its own - Links by reference, from 1.4, also for images: `![alt][name]`. Export writes them as `[text](url)`. Together they repeat addresses up to 100,000 characters, or the length of the text when that is more. Links past that stay text
- `<https://example.com>` - The address as a link, from 1.4

### Rich Content
- `---`, `***` or `___` on a line of its own - A [divider](dividers.md), from 1.4. Export writes `***` right below a line of text, where `---` would make that line a heading
- `![alt](url)` - Inline images (see [Images](images.md))
- `[label](trigger:<triggerId>:<tokenId>)` - Mention/hashtag/command tokens (see [Mentions & Triggers](mentions_and_triggers.md))

## Notes

- Unsupported Markdown syntax will be preserved as plain text, and escaped on export where Markdown would read it as formatting
- Spaces and tabs at the start of a paragraph are not exported when import would read them as code, or in a list item. Import drops the others
- Spaces, `<`, `>`, `` ` ``, `$` and parentheses other than a single pair in an address are exported as entities, such as `&#32;` for a space
- Nested lists are supported with proper indentation
- Quotes, lists, formatting and tags can be nested 100 deep. Each inline tag counts by itself. Past that, the text, images, code and bare web addresses are kept, and further formatting, `[text](url)` links and lists are dropped, so content from other people cannot overflow the stack
- A space in front of a closing `*`, `**`, `***` or `~~` is accepted on import: `**bold **text` is read as `**bold** text`. A space after an opening `**`, `***` or `~~` is accepted when the marker touches the text before it, as in `text** bold**`. A single `*` closes after a space only when no text follows directly, so `*args and *more` stays text, and so does `*italic *text`. `_` and `__` follow CommonMark
- Some formatting that touches does not load back as it was: bold text that ends in italics which go on behind it in the same word, `**a*b****c*`, bold text with italics at both ends such as `***a*b*c***`, struck text that ends with bold or italics, or the other way round, in front of a letter, such as `~~a**b**~~c`, and formatted text with punctuation at an edge that touches a letter, such as `**a:**b`
- Several spaces in front of formatting load back as one: `a  **b**` with two spaces. The ones just inside `<u>` and `</u>` all stay
- Code with backticks in it is written between more of them, with a space next to a backtick at its edges, such as ``` ``a`b`` ```
- The Markdown output is clean and properly formatted
- Markdown has no native width/height syntax for images, so explicit dimensions are lost in a Markdown round-trip. Use [JSON](json_import_export.md), or HTML from 1.4, if you need to preserve them
- HTML inside Markdown is partly supported: inline formatting tags such as `<b>`, `<i>`, `<u>`, `<br>` and `<span>` are applied, and block-level HTML is passed to the HTML parser. Inline `<a>` and `<img>` tags are not converted to links or images
- The editor shows the rows of a table as text
