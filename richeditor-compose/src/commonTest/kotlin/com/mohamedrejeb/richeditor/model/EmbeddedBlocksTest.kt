package com.mohamedrejeb.richeditor.model

import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.ui.text.TextRange
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextBlock
import com.mohamedrejeb.richeditor.document.RichTextBlockType
import com.mohamedrejeb.richeditor.document.RichTextDocument
import com.mohamedrejeb.richeditor.document.RichTextTable
import com.mohamedrejeb.richeditor.document.RichTextTableCell
import com.mohamedrejeb.richeditor.model.history.CommitTrigger
import com.mohamedrejeb.richeditor.paragraph.EmbeddedBlockText
import com.mohamedrejeb.richeditor.paragraph.embeddedBlock
import com.mohamedrejeb.richeditor.paragraph.plainText
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalRichTextApi::class)
class EmbeddedBlocksTest {

    private val all = EmbeddedBlocks(tables = true, images = true, math = true, codeLanguages = setOf("Poll"))

    private val table = RichTextTable(
        header = listOf(RichTextTableCell("a"), RichTextTableCell("b")),
        rows = listOf(listOf(RichTextTableCell("1"), RichTextTableCell("2"))),
    )

    private val blocks = mapOf(
        "table" to "| a | b |\n|---|---|\n| 1 | **2** |",
        "image" to "![cat](https://example.com/cat.png)",
        "math" to "$$\nx^2\ny\n$$",
        "code" to "```poll title\nTea\n\nCoffee\n```",
        "plain code" to "```kotlin\nval a = 1\n```",
        "divider" to "---",
        "text" to "some text",
        "quoted" to "> above\n>\n> | a |\n> |---|\n> | 1 |\n>\n> below",
        "in item" to "- item\n\n  | a |\n  |---|\n  | 1 |\n- next",
        "heading" to "# Title",
    )

    private fun stateOf(markdown: String, blocks: EmbeddedBlocks = all) =
        RichTextState().apply {
            config.embeddedBlocks = blocks
            setMarkdown(markdown)
        }

    private fun RichTextState.embedded() = richParagraphList.count { it.embeddedBlock != null }

    private fun RichTextState.checkInvariants(message: String) {
        val text = richParagraphList.joinToString(" ") { it.type.startRichSpan.text + it.plainText() }
        assertEquals(text, annotatedString.text, message)
        assertEquals(text, textFieldValue.text, message)
        richParagraphList.forEach { paragraph ->
            if (EmbeddedBlockText in paragraph.plainText()) {
                assertEquals(EmbeddedBlockText, paragraph.plainText(), message)
                assertTrue(paragraph.embeddedBlock != null, message)
                assertEquals("", paragraph.type.startRichSpan.text, message)
            }
        }
        assertEquals(renderedLineBlocks.size, renderedLineBlocks.map { it.id }.toSet().size, message)
        renderedLineBlocks.filter { it.isEmbedded }.forEach {
            assertEquals(EmbeddedBlockText, annotatedString.text.substring(it.range.min, it.range.max), message)
        }
        toHtml()
        toMarkdown()
        toText()
    }

    @Test
    fun eachKindIsOneCharacter() {
        listOf("table", "image", "math", "code").forEach { name ->
            val state = stateOf("Above\n\n${blocks[name]}\n\nBelow")
            assertEquals("Above$EmbeddedBlockText" + "Below", state.annotatedString.text.replace(" ", ""), name)
        }
    }

    @Test
    fun onlyTheKindsThatAreOnAreEmbedded() {
        val markdown = blocks.values.joinToString("\n\n")
        assertEquals(0, stateOf(markdown, EmbeddedBlocks.None).embedded())
        assertEquals(3, stateOf(markdown, EmbeddedBlocks(tables = true)).embedded())
        assertEquals(1, stateOf(markdown, EmbeddedBlocks(math = true)).embedded())
        assertEquals(1, stateOf(markdown, EmbeddedBlocks(codeLanguages = setOf("poll", "video"))).embedded())
        assertEquals(6, stateOf(markdown).embedded())
    }

    @Test
    fun anImageBesideTextOrInAnItemIsNotABlock() {
        assertEquals(0, stateOf("text ![cat](https://example.com/cat.png)").embedded())
        assertEquals(0, stateOf("- ![cat](https://example.com/cat.png)").embedded())
        assertEquals(0, stateOf("# ![cat](https://example.com/cat.png)").embedded())
    }

    @Test
    fun savedContentDoesNotDependOnTheConfig() {
        blocks.forEach { (firstName, first) ->
            blocks.forEach { (secondName, second) ->
                val name = "$firstName, $secondName"
                val markdown = "$first\n\n$second"
                val embedded = stateOf(markdown)
                val asText = stateOf(markdown, EmbeddedBlocks.None)
                embedded.checkInvariants(name)
                assertEquals(asText.toRichTextDocument(), embedded.toRichTextDocument(), name)
                assertEquals(asText.toMarkdown(), embedded.toMarkdown(), name)
                assertEquals(asText.toHtml(), embedded.toHtml(), name)
                assertEquals(asText.toText(), embedded.toText(), name)

                embedded.config.embeddedBlocks = EmbeddedBlocks.None
                assertEquals(asText.annotatedString.text, embedded.annotatedString.text, name)
                embedded.config.embeddedBlocks = all
                assertEquals(stateOf(markdown).annotatedString.text, embedded.annotatedString.text, name)
            }
        }
    }

    @Test
    fun theCaretStaysWhenTheConfigChanges() {
        val state = stateOf("Above\n\n${blocks["table"]}\n\nBelow", EmbeddedBlocks.None)
        val inBelow = state.annotatedString.text.length - 2
        state.selection = TextRange(2, inBelow)
        state.config.embeddedBlocks = all
        assertEquals(TextRange(2, state.annotatedString.text.length - 2), state.selection)
        state.config.embeddedBlocks = EmbeddedBlocks.None
        assertEquals(TextRange(2, inBelow), state.selection)
    }

    @Test
    fun aRangeCopiesTheWholeBlock() {
        val state = stateOf("Above\n\n${blocks["table"]}\n\nBelow")
        assertEquals("| a | b |\n| --- | --- |\n| 1 | **2** |", state.toMarkdown(TextRange(6, 7)))
        assertTrue("<table>" in state.toHtml(TextRange(6, 7)))
        assertTrue(EmbeddedBlockText !in state.toText(TextRange(0, 9)))
    }

    @Test
    fun textTypedBesideABlockGetsItsOwnLine() {
        val state = stateOf("Above\n\n${blocks["table"]}\n\nBelow")
        state.type(at = 7, "x")
        assertEquals("Above $EmbeddedBlockText x Below", state.annotatedString.text)
        state.type(at = 6, "y")
        assertEquals("Above y $EmbeddedBlockText x Below", state.annotatedString.text)
    }

    @Test
    fun oneBackspaceRemovesABlock() {
        listOf("table", "image", "math", "code").forEach { name ->
            val state = stateOf("Above\n\n${blocks[name]}\n\nBelow")
            val before = state.toRichTextDocument()
            val block = state.annotatedString.text.indexOf(EmbeddedBlockText)
            state.edit(TextRange(block, block + 1), "")
            assertEquals("AboveBelow", state.annotatedString.text.replace(" ", ""), name)
            assertTrue(state.history.undo(), name)
            assertEquals(before, state.toRichTextDocument(), name)
        }
    }

    @Test
    fun anImageBecomesABlockWhenTheTextBesideItIsDeleted() {
        val state = stateOf("ab![cat](https://example.com/cat.png)")
        assertEquals(0, state.embedded())
        state.edit(TextRange(0, 2), "")
        assertEquals(1, state.embedded())
        state.checkInvariants("deleted")
    }

    @Test
    fun insertedBlocksAreOneUndoStep() {
        val inserts = mapOf<String, RichTextState.() -> Unit>(
            "table" to { insertTable(table) },
            "math" to { insertMathBlock("x\ny") },
            "image" to { insertImage("https://example.com/cat.png", "cat") },
            "code" to { insertCodeBlock("Tea\nCoffee", "poll") },
        )
        for ((name, insert) in inserts) for (kinds in listOf(all, EmbeddedBlocks.None)) for (position in 0..5) {
            val state = stateOf("Above", kinds)
            state.selection = TextRange(position)
            state.insert()
            val document = state.toRichTextDocument()
            val message = "$name at $position with $kinds"
            state.checkInvariants(message)
            assertEquals(if (position == 0) 2 else 3, state.richParagraphList.size.takeIf { kinds == all } ?: if (position == 0) 2 else 3, message)
            assertEquals(if (position in 1..4) "Above".substring(position) else if (position == 0) "Above" else "", state.richParagraphList.last().plainText(), message)
            assertEquals(state.annotatedString.text.length - state.richParagraphList.last().plainText().length, state.selection.min, message)
            assertTrue(state.history.undo(), message)
            assertEquals("Above", state.toText(), message)
            state.history.redo()
            assertEquals(document, state.toRichTextDocument(), message)
        }
    }

    @Test
    fun insertFunctionsFollowTheFeatures() {
        val state = stateOf("Above")
        state.config.features = RichTextFeature.All - setOf(RichTextFeature.Table, RichTextFeature.Math, RichTextFeature.Image, RichTextFeature.CodeBlock)
        state.insertTable(table)
        state.insertMathBlock("x")
        state.insertImage("https://example.com/cat.png")
        state.insertCodeBlock("x", "poll")
        assertEquals("Above", state.toText())
    }

    @Test
    fun changingABlockKeepsItsIdAndIsOneUndoStep() {
        val state = stateOf("Above\n\n${blocks["table"]}\n\nBelow")
        val id = state.renderedLineBlocks.single().id
        val before = state.toRichTextDocument()
        state.selection = TextRange(9)
        state.changeEmbeddedBlock(id, listOf(RichTextBlock(type = RichTextBlockType.Table(table))))
        assertEquals(id, state.renderedLineBlocks.single().id)
        assertEquals(TextRange(9), state.selection)
        assertEquals(table, (state.toRichTextDocument().blocks[1].type as RichTextBlockType.Table).table)
        state.history.undo()
        assertEquals(before, state.toRichTextDocument())
        assertEquals(id, state.renderedLineBlocks.single().id)
    }

    @Test
    fun removingABlockRemovesItsLine() {
        for (markdown in listOf("X", "X\n\nBelow", "Above\n\nX", "Above\n\nX\n\nBelow")) {
            val state = stateOf(markdown.replace("X", blocks.getValue("table")))
            val withoutBlock = markdown.split("\n\n").filter { it != "X" }.joinToString(" ")
            state.removeLineBlock(state.renderedLineBlocks.single().id)
            assertEquals(withoutBlock, state.annotatedString.text, markdown)
            state.checkInvariants(markdown)
            state.history.undo()
            assertEquals(1, state.embedded(), markdown)
        }
    }

    @Test
    fun aCopyHasTheBlocks() {
        val state = stateOf(blocks.values.joinToString("\n\n"))
        val copy = state.copy()
        assertEquals(state.config.embeddedBlocks, copy.config.embeddedBlocks)
        assertEquals(state.annotatedString.text, copy.annotatedString.text)
        assertEquals(state.toRichTextDocument(), copy.toRichTextDocument())
    }

    @Test
    fun aRestoredStateHasTheSameContentAndCaret() {
        val state = stateOf("Above\n\n${blocks["table"]}\n\nBelow")
        state.selection = TextRange(state.annotatedString.text.length - 2)
        @Suppress("UNCHECKED_CAST")
        val saver = RichTextState.Saver as Saver<RichTextState, Any>
        val saved = with(saver) { SaverScope { true }.save(state) }!!
        val restored = saver.restore(saved)!!
        assertEquals(state.toRichTextDocument(), restored.toRichTextDocument())
        restored.config.embeddedBlocks = all
        assertEquals(state.annotatedString.text, restored.annotatedString.text)
        assertEquals(state.selection, restored.selection)
    }

    @Test
    fun anEditorWithOneParagraphHasNoBlocks() {
        val state = stateOf(blocks.getValue("table"))
        state.singleParagraphMode = true
        state.invalidateStyles()
        assertEquals(0, state.embedded())
    }

    @Test
    fun everyEditAtEveryPositionKeepsTheBlocksWhole() {
        val combinations = blocks.values.flatMap { a -> blocks.values.map { b -> "$a\n\n$b" } }
        for (markdown in combinations) {
            val length = stateOf(markdown).annotatedString.text.length
            for (start in 0..length) for (end in start..minOf(start + 3, length)) for (typed in listOf("", "x", "\n", " ")) {
                if (start == end && typed.isEmpty()) continue
                val state = stateOf(markdown)
                val before = state.toRichTextDocument()
                val message = "'$typed' at $start..$end of $markdown"
                state.edit(TextRange(start, end), typed)
                state.checkInvariants(message)
                val after = state.toRichTextDocument()
                if (after != before) {
                    assertTrue(state.history.undo(), message)
                    assertEquals(before, state.toRichTextDocument(), message)
                }
            }
        }
    }

    @Test
    fun randomEditsKeepTheBlocksWhole() {
        repeat(RandomRuns) { seed ->
            val random = Random(seed)
            val names = blocks.values.toList()
            val state = stateOf(List(random.nextInt(1, 4)) { names.random(random) }.joinToString("\n\n"))
            repeat(12) { step ->
                val length = state.annotatedString.text.length
                val a = random.nextInt(length + 1)
                val b = if (random.nextBoolean()) a else (a + random.nextInt(5)).coerceAtMost(length)
                val message = "seed $seed, step $step"
                when (random.nextInt(14)) {
                    0 -> state.history.undo()
                    1 -> state.history.redo()
                    2 -> { state.selection = TextRange(a); state.insertTable(table) }
                    3 -> { state.selection = TextRange(a); state.insertCodeBlock("x\ny", "poll") }
                    4 -> { state.selection = TextRange(a, b); state.toggleQuote() }
                    5 -> { state.selection = TextRange(a, b); state.toggleUnorderedList() }
                    6 -> state.renderedLineBlocks.filter { !it.isTaskBox }.randomOrNull(random)?.let { state.removeLineBlock(it.id) }
                    7 -> state.insertMarkdown(names.random(random), a)
                    8 -> state.config.embeddedBlocks = if (random.nextBoolean()) all else EmbeddedBlocks(tables = true)
                    9 -> { state.selection = TextRange(a); state.insertDivider() }
                    10, 11 -> state.edit(TextRange(a, b), "")
                    else -> state.edit(TextRange(a, b), listOf("x", "\n", "word ").random(random))
                }
                state.checkInvariants(message)
                val document = state.toRichTextDocument()
                val reloaded = RichTextState().apply { config.embeddedBlocks = state.config.embeddedBlocks }.setRichTextDocument(document)
                assertEquals(document, reloaded.toRichTextDocument(), message)
            }
        }
    }

    @Test
    fun blocksInsertedInFrontOfAnInlineImageLeaveNoSecondImage() {
        listOf("![cat](https://a.b)", "- ![cat](https://a.b)", "x ![cat](https://a.b) y").forEach { markdown ->
            val length = stateOf(markdown, EmbeddedBlocks.None).annotatedString.text.length
            for (at in 0..length) {
                val state = stateOf(markdown, EmbeddedBlocks(tables = true))
                state.insertMarkdown(blocks.getValue("table"), at)
                state.checkInvariants("$markdown at $at")
                assertEquals(1, state.toMarkdown().split("cat").size - 1, "$markdown at $at")
            }
        }
    }

    @Test
    fun codeBelowATableOrAFormulaIsNotAPartOfIt() {
        val above = listOf(RichTextBlockType.Table(table), RichTextBlockType.Math("x"))
        above.forEach { type ->
            val document = RichTextDocument(
                listOf(RichTextBlock(type = type), RichTextBlock(text = "val a", type = RichTextBlockType.CodeBlock("kotlin"))),
            )
            listOf(EmbeddedBlocks.None, all).forEach { kinds ->
                val state = RichTextState().apply { config.embeddedBlocks = kinds }.setRichTextDocument(document)
                val code = state.toRichTextDocument().blocks.last()
                assertEquals("val a", code.text)
                assertEquals(RichTextBlockType.CodeBlock("kotlin", isBlockStart = true), code.type)
            }
        }
    }

    @Test
    fun enterBehindAnInlineImageAddsNoSecondImage() {
        listOf("![cat](https://a.b)", "> ![cat](https://a.b)", "- ![cat](https://a.b)", "# ![cat](https://a.b)").forEach { markdown ->
            val state = stateOf(markdown, EmbeddedBlocks.None)
            val end = state.annotatedString.text.length
            state.selection = TextRange(0)
            state.edit(TextRange(end), "\n")
            state.checkInvariants(markdown)
            state.selection = TextRange(state.annotatedString.text.length)
            state.type(state.annotatedString.text.length, "x")
            state.checkInvariants(markdown)
            assertEquals("x", state.annotatedString.text.last().toString(), markdown)
        }
    }

    @Test
    fun lettersTypedInACellAreOneUndoStep() {
        fun tableWith(cell: String) = RichTextTable(table.header, listOf(listOf(RichTextTableCell(cell), RichTextTableCell("2"))))
        fun RichTextState.cell() = (toRichTextDocument().blocks.first().type as RichTextBlockType.Table).table.rows[0][0].text
        val state = RichTextState().apply { config.embeddedBlocks = all }
        state.setRichTextDocument(RichTextDocument(listOf(RichTextBlock(type = RichTextBlockType.Table(table)))))
        fun change(table: RichTextTable) =
            state.changeEmbeddedBlock(state.renderedLineBlocks.single().id, listOf(RichTextBlock(type = RichTextBlockType.Table(table))))

        listOf("1a", "1ab", "1abc").forEach { change(tableWith(it)) }
        // A replacement and a new row are steps of their own.
        change(tableWith("x"))
        change(RichTextTable(table.header, tableWith("x").rows + table.rows))
        assertEquals("x", state.cell())
        state.history.undo()
        state.history.undo()
        assertEquals("1abc", state.cell())
        state.history.undo()
        assertEquals("1", state.cell())
        assertTrue(!state.history.canUndo)
    }

    private fun RichTextState.type(at: Int, text: String) {
        edit(TextRange(at), text)
    }

    private fun RichTextState.edit(range: TextRange, text: String) =
        recordHistoryForInput(CommitTrigger.Structural) { applyChange(range, text) }

    private companion object {
        const val RandomRuns = 300
    }
}
