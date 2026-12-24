# HTML Import and Export

The Rich Text Editor supports converting between HTML and rich text content. This allows you to:
- Save editor content as HTML
- Load content from HTML sources
- Integrate with HTML-based systems

## Importing HTML

To convert HTML to `RichTextState`, use the `setHtml` method:

```kotlin
// Basic formatting
val simpleHtml = """
    <p><b>Bold</b> and <i>italic</i> text with <u>underline</u></p>
"""
richTextState.setHtml(simpleHtml)

// Complex structure
val complexHtml = """
    <div>
        <h1>Title</h1>
        <p>Paragraph with <strong>bold</strong> and <em>italic</em> text.</p>
        <ul>
            <li>Unordered list item 1</li>
            <li>Unordered list item 2</li>
        </ul>
        <ol>
            <li>Ordered list item 1</li>
            <li>Ordered list item 2</li>
        </ol>
        <p>Link to <a href="https://example.com">Example</a></p>
        <p>Inline <code>code</code> example</p>
    </div>
"""
richTextState.setHtml(complexHtml)
```

## Exporting to HTML

To convert `RichTextState` to HTML, use the `toHtml` method:

```kotlin
val html = richTextState.toHtml()
println(html) // Outputs formatted HTML string
```

## Supported HTML Tags

The following HTML tags are supported:

### Text Formatting
- `<b>`, `<strong>` - Bold text
- `<i>`, `<em>` - Italic text
- `<u>`, `<ins>` - Underlined text
- `<s>`, `<strike>`, `<del>` - Strikethrough text
- `<sub>`, `<sup>` - Subscript and superscript
- `<mark>` - Highlighted text. Its color is read from the inline `background`/`background-color`. `data-color` is only read when the `style` has neither of them; a color other than yellow is written back as `data-color` and `background-color`, and a mark without a usable color stays yellow. The color is kept, but it is written as a `<span>` instead of a `<mark>` in a table cell, after it was loaded with `setJson`, `setRichTextDocument` or an HTML block in Markdown, or when `config.features` leaves out something other than `Highlight`. Without `Highlight` in `config.features`, the color is removed. A `<mark>` inside a line of Markdown is yellow
- `<small>` - Smaller text
- `<code>` - Code spans

### Structure
- `<p>` - Paragraphs
- `<div>` - Divisions
- `<br>` - Line breaks
- `<pre>` - Code blocks, with the language from `<code class="language-x">` (see [Code Blocks](code_blocks.md))
- `<h1>`..`<h6>` - Headings (see [Headings](headings.md))
- `<ul>` - Unordered lists. `style="list-style-type: ..."` sets the bullet (`disc`, `circle`, `square`)
- `<ol>` - Ordered lists. `start="N"` sets the first item's number; `style="list-style-type: ..."` sets the numbering (`decimal`, `lower-alpha`, `upper-alpha`, `lower-roman`, `upper-roman`, `arabic-indic`, `arabic-abjad`)
- `<li>` - List items. In an ordered list, `value="N"` renumbers the list from that item on (a later item cannot restart at 1). A `list-style-type` on the item applies to that item alone
- `<blockquote>`, `<div class="markdown-alert markdown-alert-note">` - [Quotes and alerts](quotes.md#html)
- `<hr>` - [Dividers](dividers.md)
- `<div data-type="block-math" data-latex="...">`, `<span data-type="inline-math" data-latex="...">` - [Formulas](formulas.md#html)
- `<table>` - [Tables](tables.md#html)
- `<li><input type="checkbox">` - [Tasks](task_lists.md#html), checked when the input has the `checked` attribute

A `list-style-type` is kept per list and written back on the tag that opens the list; an item whose type differs from its list's gets it on the `<li>`. Other keywords are ignored and the list follows the editor config. See [Per-List Style Types](ordered_unordered_lists.md#per-list-style-types).

### Links
- `<a href="...">` - Hyperlinks

### Rich Content
- `<img src="..." width="..." height="..." alt="...">` - Inline images (see [Images](images.md))
- `<span data-trigger="..." data-id="...">` - Mention/hashtag/command tokens (see [Mentions & Triggers](mentions_and_triggers.md))

## Line breaks and empty blocks

`<br>` and empty blocks follow HTML semantics on both import and export:

- `<br>` inside a block is a soft line break within one paragraph. `<p>a<br>b</p>` imports as one paragraph broken over two lines and exports as-is.
- An empty block is written with its own tag and a `<br>` child, so it keeps its type and style: an empty paragraph exports as `<p><br></p>`, an empty heading as `<h1><br></h1>`, an empty list item as `<li><br></li>`.
- A bare `<br>` between blocks counts as exactly one empty paragraph on import: `<p>a</p><br>` imports as `a` followed by one empty paragraph.
- A single trailing `<br>` inside a non-empty block adds nothing on import: `<p>a<br></p>` imports as just `a`, the way a browser renders it.

The one exception is a document that is a single empty, unstyled paragraph, which exports as `<p></p>`.

HTML saved by earlier versions of the library, which wrote empty paragraphs as bare `<br>` between blocks, imports correctly under these rules and is written in the new form on the next export.

## Notes

- Unsupported HTML tags will be ignored during import
- Nested lists are supported, up to 100 deep, and an `<li>` can hold [more than its first line](ordered_unordered_lists.md#more-than-one-block-in-an-item)
- Inline tags can be nested 100 deep. Past that, the text and images are kept, and further formatting, links, mentions and custom spans are dropped, so content from other people cannot overflow the stack
- Inline `style` attributes are read for these properties: `color`, `background` / `background-color`, `font-size`, `font-weight`, `font-style`, `letter-spacing`, `text-decoration`, `text-shadow`, `baseline-shift`, `text-align`, `direction`, `line-height`, `text-indent` and, on lists, `list-style-type`. `<style>` blocks and class selectors are not supported
- Colors are read as `rgb()` or `rgba()` with whole numbers, as hex with 3, 4, 6 or 8 digits, or as a name. Other forms, such as `hsl()`, give no color. A `text-shadow` is read when it is a single one with a color
- A value that cannot be drawn is ignored, as if it was not there: a negative `line-height`, a relative one over 10, or an absolute one over 1000 sp, a negative `font-size` or one over 1000 sp (also when nested relative sizes multiply to it), a `letter-spacing` or `text-indent` over 1000 sp, a `text-shadow` over 1000 pixels, and a `baseline-shift` over 1000%. A very large image keeps its size in the document and is [drawn smaller](images.md#very-large-images). A character reference that is no Unicode character, such as `&#xFFFFFFF;`, becomes the replacement character `U+FFFD`
- Before 1.4, some of those values throw while loading, such as a negative `line-height` or a broken character reference, and a huge `font-size`, `line-height` or `baseline-shift` fails later in layout. There, catch exceptions around `setHtml`. The state keeps its old content when a load throws
- Each size is limited, but not the height of the whole document: thousands of letters at a large font size, or many tall images, still crash in layout. For HTML from other people, leave `Image`, `FontSize`, `BaselineShift` and `ParagraphStyle` out of `config.features` (experimental), and limit the length
- Before 1.4, remove `start` and `value` from the lists of HTML from other people: with Roman numbers, a very large one makes a marker of millions of characters
- The HTML output is clean and properly formatted
- Register triggers **before** calling `setHtml` with content that contains tokens, otherwise the tokens are drawn in `config.linkColor` instead of their trigger's style
