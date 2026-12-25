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

### Editing Cells in Place

A `table` entry can also hold editors, so that a tap on a cell puts the caret in it. The library has no such table yet. The sample app has one to copy: [InPlaceTable.kt](https://github.com/MohamedRejeb/compose-rich-editor/blob/main/sample/common/src/commonMain/kotlin/com/mohamedrejeb/richeditor/sample/common/editorblocks/InPlaceTable.kt), with formatting in cells, buttons for rows and columns, and `Tab` and `Enter` to go to the next cell.

If you write your own, these parts matter:

- Give each cell a `RichTextState`, and make only the cell in use a `BasicRichTextEditor`. The others are `BasicRichText`. A long table stays quick that way.
- Set `singleParagraph = true` on the editor of a cell, so that `Enter` adds no line.
- Call `onTableChange` with a new `RichTextTable` when the text of the cell changes. Compare it with the cell first: an undo in the text around the table also changes the cell.
- A toolbar works on one state. Keep the state of the focused cell, and give the toolbar that one, or the state of the editor when no cell is in use.
- Something that disappears when a cell loses the focus moves the text below while the finger is still down, and the tap is lost. Let it go a moment later.

## Formulas and Diagrams

The library draws no formulas or diagrams. Any renderer that is a composable fits into an entry. The sample app uses [latex](https://github.com/huarangmeng/latex) and [diagram](https://github.com/huarangmeng/diagram), two separate projects for Android, iOS, desktop and web:

```kotlin
// implementation("io.github.huarangmeng:latex-renderer:1.9.1")
// implementation("io.github.huarangmeng:latex-fonts-katex:1.9.1")
// implementation("io.github.huarangmeng:diagram-render:1.1.0")

state.config.embeddedBlocks = EmbeddedBlocks(math = true, codeLanguages = setOf("mermaid"))

RichTextEditor(
    state = state,
    blocks = {
        math { formula, _ ->
            Latex(formula.latex, Modifier.semantics { contentDescription = formula.latex })
        }
        codeBlock("mermaid") { block, _ ->
            DiagramView(block.code, modifier = Modifier.fillMaxWidth())
        }
    },
)
```

The same renderers work in the [document viewer](viewer.md#replacing-formulas-and-links-in-text), also for formulas between words. In the editor a formula between words is shown as its source.

To let the user edit a formula or a diagram, show a text field with the source after a tap, and pass the result to `onLatexChange` or `onCodeChange`, as the [Editor blocks screen](https://github.com/MohamedRejeb/compose-rich-editor/blob/main/sample/common/src/commonMain/kotlin/com/mohamedrejeb/richeditor/sample/common/editorblocks/EditorBlocksSampleScreen.kt) of the sample does.

## Inserting Blocks

```kotlin
state.insertTable(table)
state.insertImage(url = "https://example.com/cat.png", description = "A cat")
state.insertMathBlock("x^2 + y^2")
state.insertCodeBlock(code = "0", language = "counter")
state.insertDivider()
```

Each one adds the block after the selection and is one undo step. The functions also work for a kind that is not a block, which the editor then shows as text. They do nothing in a code block, for a feature that is not in `config.features`, and in an editor with `singleParagraph = true`.

To offer them in a menu that opens with `/`, see [Slash Menu](mentions_and_triggers.md#slash-menu).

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
