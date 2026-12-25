# Blocks in the editor

An editor can show tables, images, formulas and blocks of your own app as composables between the lines of text. Dividers and checkboxes can be replaced with composables too.

!!! note

    Editor blocks need version 1.5. The API is marked `@ExperimentalRichTextApi` and may change in a future release.

## Basic Usage

Say on the state which kinds are blocks, before you load the content. Then pass `blocks` to the editor for the kinds that should look different from the default.

```kotlin
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.EmbeddedBlocks
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.ui.material3.RichTextEditor

@OptIn(ExperimentalRichTextApi::class)
@Composable
fun NoteEditor(markdown: String) {
    val state = remember(markdown) {
        RichTextState().apply {
            config.embeddedBlocks = EmbeddedBlocks(tables = true, images = true, math = true)
            setMarkdown(markdown)
        }
    }

    RichTextEditor(
        state = state,
        blocks = {
            divider { HorizontalDivider() }
            math { formula, _ -> Text(formula.latex) }
        },
    )
}
```

`BasicRichTextEditor`, the Material 3 `RichTextEditor` and `OutlinedRichTextEditor`, and the Material 2 `OutlinedRichTextEditor` have an overload with `blocks`. Without it, the kinds that are on are drawn as in the [document viewer](viewer.md).

| Kind | Turned on with | Without it | Default look |
|---|---|---|---|
| [Tables](tables.md) | `tables = true` | Markdown source | A table with cells and lines |
| [Images](images.md) in a paragraph of their own | `images = true` | Empty space | The image from the `ImageLoader` |
| [Formulas](formulas.md) on a line of their own | `math = true` | LaTeX source | LaTeX source |
| [Code blocks](code_blocks.md) of a language | `codeLanguages = setOf("poll")` | Lines of code | The code |
| [Dividers](dividers.md) | always there | | A line |
| Checkboxes of [tasks](task_lists.md) | always there | | A box in the text |

## Your Own Blocks

A block of your app is a code block with a language that you choose. The code holds its data, in any form you can read. It is saved in HTML, Markdown, the document model and JSON like all code, and other readers show it as code.

```kotlin
state.config.embeddedBlocks = EmbeddedBlocks(codeLanguages = setOf("counter"))
state.insertCodeBlock(code = "0", language = "counter")

RichTextEditor(
    state = state,
    blocks = {
        codeBlock("counter") { block, onCodeChange ->
            val count = block.code.toIntOrNull() ?: 0
            Button(onClick = { onCodeChange("${count + 1}") }, enabled = isEditable) {
                Text("Pressed $count times")
            }
        }
    },
)
```

Read the code defensively: it can come from a paste or from another app. The content is plain text, so a block cannot hold text with formatting.

## Inside an Entry

The content of an entry has these at hand:

| API | Description |
|---|---|
| `isSelected` | Whether the user selected the block, alone or with the text around it |
| `isEditable` | False when the editor is read-only or not enabled |
| `select()` | Selects the block, as a tap on it does |
| `remove()` | Removes the block with its line |
| `DefaultContent()` | Draws what the library draws without the entry |

- `onTableChange`, `onImageChange`, `onLatexChange` and `onCodeChange` replace the content of the block. Each call is one undo step, and letters typed quickly after each other in one place of the block are one step together, as in the text. They do nothing when `isEditable` is false.
- A tap that the content does not use selects the block. A text field in a block gets its own keys.
- The content is at most as wide as the text, and the line is as tall as the content. A block can change its size at any time.
- A screen reader reads what is in the block, so give an image or a drawing a `contentDescription`. To let its users select or remove the block, add `customActions` that call `select()` and `remove()`.
- The state you `remember` in an entry stays while the text around the block changes.

## Editing Tables

A tap on a table opens a simple dialog in the Material 3 editors: a field for each cell, and buttons to add and remove rows and columns. Formatting in the cells is kept and cannot be changed there. To translate its labels, or to use an editor of your own, add a `table` entry:

```kotlin
table { table, onTableChange ->
    var isOpen by remember { mutableStateOf(false) }

    Box(Modifier.clickable(enabled = isEditable) { isOpen = true }) { DefaultContent() }
    if (isOpen) {
        RichTextTableEditorDialog(
            table = table,
            onTableChange = onTableChange,
            onDismissRequest = { isOpen = false },
            labels = RichTextTableEditorLabels(title = "Modifier le tableau", save = "Enregistrer"),
        )
    }
}
```

The basic and the Material 2 editor open nothing by themselves.

## Inserting Blocks

```kotlin
state.insertTable(table)
state.insertImage(url = "https://example.com/cat.png", description = "A cat")
state.insertMathBlock("x^2 + y^2")
state.insertCodeBlock(code = "0", language = "counter")
state.insertDivider()
```

Each one adds the block after the selection and is one undo step. The functions also work for a kind that is not a block, which the editor then shows as text. They do nothing in a code block, for a feature that is not in `config.features`, and in an editor with `singleParagraph = true`.

## Keyboard and Text Offsets

- A block is always on a line of its own. Text typed beside it goes to a new line above or below it.
- `Backspace` behind a block and `Delete` in front of one remove it.
- In the text of the editor a block is one character, `U+FFFC`. It counts in `selection` and in text offsets. Saved content does not have it.
- Changing `config.embeddedBlocks` also changes the content that is there.

## Limitations

- Images between words, in the first line of a list item and in headings are not shown in the editor.
- A mouse drag that selects text cannot start on a block.
- A screen reader reads the text of the whole editor first and then the blocks. For reading only, the [document viewer](viewer.md) has them in order.
- In a browser the caret can jump to the end after a word is composed, for example in Japanese, directly in front of a block.
- Every block is composed, also those that are scrolled out of view. Opening a document with hundreds of tables takes longer than without blocks.
- A checkbox entry is drawn in the room of the box in the text. A larger one overlaps the text.

## Related

- [Tables](tables.md)
- [Images](images.md)
- [Code blocks](code_blocks.md)
- [Document viewer](viewer.md)
