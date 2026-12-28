package com.mohamedrejeb.richeditor.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.width
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextAlert
import com.mohamedrejeb.richeditor.document.RichTextBlock
import com.mohamedrejeb.richeditor.document.RichTextBlockType
import com.mohamedrejeb.richeditor.document.RichTextDocument
import com.mohamedrejeb.richeditor.document.RichTextQuote
import com.mohamedrejeb.richeditor.document.RichTextSpanMark
import com.mohamedrejeb.richeditor.document.RichTextTable
import com.mohamedrejeb.richeditor.document.RichTextTableCell
import com.mohamedrejeb.richeditor.model.ImageData
import com.mohamedrejeb.richeditor.model.ImageLoader
import com.mohamedrejeb.richeditor.model.withRange
import com.mohamedrejeb.richeditor.paragraph.type.SquareMarker
import com.mohamedrejeb.richeditor.ui.material3.RichTextViewer
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class, ExperimentalRichTextApi::class)
class RichTextViewerTest {

    private fun text(text: String, vararg spans: RichTextSpanMark) = RichTextBlock(text, spans = spans.toList())

    private fun item(text: String, indent: Int = 0, checked: Boolean? = null, ordered: Boolean = false) =
        RichTextBlock(text, RichTextBlockType.ListItem(ordered, indent, checked = checked))

    private fun code(text: String, language: String? = null) =
        RichTextBlock(text, RichTextBlockType.CodeBlock(language, isBlockStart = true))

    private fun table(vararg rows: List<String>, alignments: List<TextAlign> = emptyList()): RichTextBlock {
        val cells = rows.map { row -> row.map { RichTextTableCell(it) } }
        return RichTextBlock(type = RichTextBlockType.Table(RichTextTable(cells.first(), cells.drop(1), alignments)))
    }

    private fun image(description: String? = "logo", url: String = "a.png", link: String? = null) = RichTextBlock(
        text = "\uFFFC",
        spans = listOfNotNull(
            RichTextSpanMark.Image(0..0, url, description = description),
            link?.let { RichTextSpanMark.Link(0..0, it) },
        ),
    )

    private val everything = listOf(
        RichTextBlock("Title", headingLevel = 1),
        text("Some code and a link", RichTextSpanMark.CodeSpan(5..8), RichTextSpanMark.Link(16..19, "https://a.b")),
        item("bullet"),
        item("nested", indent = 1),
        item("task", checked = true),
        item("number", ordered = true),
        RichTextBlock("in the item", listDepth = 1),
        RichTextBlock("quoted", quote = RichTextQuote()),
        RichTextBlock("careful", quote = RichTextQuote(alert = RichTextAlert.Warning)),
        code("fun main() = Unit", "kotlin"),
        RichTextBlock(type = RichTextBlockType.Divider),
        table(listOf("Plan", "Price"), listOf("Pro", "20")),
        RichTextBlock(type = RichTextBlockType.Math("E = mc^2")),
        text("before \uFFFC after", RichTextSpanMark.Image(7..7, "b.png", description = "chart")),
        image(),
    )

    private class FixedPainter(override val intrinsicSize: Size) : Painter() {
        override fun DrawScope.onDraw() = drawRect(Color.Red)
    }

    private class Images(private val size: Size) : ImageLoader {
        @Composable
        override fun load(model: Any): ImageData = ImageData(FixedPainter(size))
    }

    private class Links : UriHandler {
        val opened = mutableListOf<String>()
        override fun openUri(uri: String) {
            opened += uri
        }
    }

    private fun DesktopComposeUiTest.textLayoutOf(text: String): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        onNodeWithText(text).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        return results.single()
    }

    private fun DesktopComposeUiTest.show(
        blocks: List<RichTextBlock>,
        modifier: Modifier = Modifier.width(300.dp),
        style: RichTextStyle = RichTextStyle(),
        direction: LayoutDirection = LayoutDirection.Ltr,
        links: UriHandler = Links(),
        imageLoader: ImageLoader? = null,
        content: RichTextViewerScope.() -> Unit = {},
    ) {
        setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction, LocalUriHandler provides links) {
                if (imageLoader == null) BasicRichTextViewer(RichTextDocument(blocks), modifier.testTag(TAG), style = style, content = content)
                else BasicRichTextViewer(RichTextDocument(blocks), modifier.testTag(TAG), style = style, imageLoader = imageLoader, content = content)
            }
        }
        waitForIdle()
    }

    @Test
    fun `every kind of block is shown`() = runDesktopComposeUiTest(width = 400, height = 1400) {
        show(everything)

        listOf(
            "Title", "Some code and a link", "• bullet", "◦ nested", "\u2611 task", "1. number", "in the item", "quoted", "Warning",
            "careful", "fun main() = Unit", "Plan", "Price", "Pro", "20", "E = mc^2", "before chart after", "logo",
        ).forEach { onNodeWithText(it).assertIsDisplayed() }
    }

    @Test
    fun `the Material 3 viewer shows every kind of block`() = runDesktopComposeUiTest(width = 400, height = 1600) {
        setContent { RichTextViewer(RichTextDocument(everything), Modifier.width(300.dp), imageLoader = Images(Size(50f, 50f))) }

        onNodeWithText("Title").assertIsDisplayed()
        onNodeWithText("E = mc^2").assertIsDisplayed()
        onNodeWithContentDescription("logo").assertIsDisplayed()
    }

    @Test
    fun `it fits under parents that ask for its size and in a lazy list`() = runDesktopComposeUiTest(width = 400, height = 1000) {
        setContent {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Box(Modifier.width(IntrinsicSize.Max)) { BasicRichTextViewer(RichTextDocument(everything)) }
                Box(Modifier.width(IntrinsicSize.Min)) { BasicRichTextViewer(RichTextDocument(everything), imageLoader = Images(Size(900f, 90f))) }
                Box(Modifier.width(200.dp).height(IntrinsicSize.Min)) { BasicRichTextViewer(RichTextDocument(everything)) }
                Box(Modifier.width(200.dp).height(IntrinsicSize.Max)) { BasicRichTextViewer(RichTextDocument(everything), imageLoader = Images(Size(900f, 90f))) }
                LazyColumn(Modifier.height(200.dp)) { items(3) { BasicRichTextViewer(RichTextDocument(everything)) } }
            }
        }
        waitForIdle()
    }

    @Test
    fun `headings, tables and cells are announced`() = runDesktopComposeUiTest(width = 400, height = 600) {
        show(listOf(RichTextBlock("Title", headingLevel = 2), table(listOf("a", "b"), listOf("c", "d"))))

        onNodeWithText("Title").assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        val info = onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.CollectionInfo)).fetchSemanticsNode()
            .config[SemanticsProperties.CollectionInfo]
        assertEquals(2 to 2, info.rowCount to info.columnCount)
        onAllNodesWithItemInfo().assertCountEquals(4)
    }

    private fun DesktopComposeUiTest.onAllNodesWithItemInfo() =
        onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.CollectionItemInfo))

    @Test
    fun `entries replace their kind of block and can draw the default`() = runDesktopComposeUiTest(width = 400, height = 1400) {
        show(everything + code("graph TD", "Mermaid theme=dark") + code("plain")) {
            codeBlock("mermaid") { BasicText("diagram of ${it.code}") }
            codeBlock { block ->
                Column {
                    BasicText("header ${block.language}")
                    DefaultContent()
                }
            }
            heading { level ->
                Column {
                    BasicText("level $level")
                    DefaultContent()
                }
            }
            quote { quote -> if (quote.alert != null) BasicText("alert ${quote.alert}") else DefaultContent() }
            table { BasicText("table of ${it.columnCount}") }
            math { BasicText("formula ${it.latex}") }
            divider { BasicText("divider") }
            image { BasicText("image ${it.image.url}") }
        }

        listOf(
            "diagram of graph TD", "header kotlin", "fun main() = Unit", "header null", "plain", "level 1", "Title", "quoted",
            "alert warning", "table of 2", "formula E = mc^2", "divider", "image a.png",
        ).forEach { onNodeWithText(it).assertIsDisplayed() }
        listOf("careful", "Plan", "E = mc^2", "graph TD").forEach { onAllNodesWithText(it).assertCountEquals(0) }
    }

    @Test
    fun `the last entry of a kind counts, and entries also apply inside quotes`() = runDesktopComposeUiTest {
        var isOther by mutableStateOf(false)
        val document = RichTextDocument(listOf(RichTextBlock(type = RichTextBlockType.Divider, quote = RichTextQuote())))
        setContent {
            BasicRichTextViewer(document) {
                divider { BasicText("first") }
                divider { BasicText(if (isOther) "other" else "second") }
                if (isOther) quote { BasicText("quote") }
            }
        }
        onNodeWithText("second").assertIsDisplayed()

        isOther = true
        waitForIdle()

        onNodeWithText("quote").assertIsDisplayed()
        onAllNodesWithText("second").assertCountEquals(0)
    }

    @Test
    fun `growing the last block leaves the others alone`() = runDesktopComposeUiTest(width = 400, height = 600) {
        val draws = mutableMapOf<String, Int>()
        fun documentOf(tail: String) = RichTextDocument(
            List(20) { code("code $it") } + RichTextBlock("q", quote = RichTextQuote()) + code(tail)
        )
        var document by mutableStateOf(documentOf("t"))
        setContent {
            BasicRichTextViewer(document, Modifier.verticalScroll(rememberScrollState())) {
                codeBlock { block ->
                    SideEffect { draws[block.code] = (draws[block.code] ?: 0) + 1 }
                    BasicText(block.code)
                }
            }
        }
        waitForIdle()
        repeat(5) {
            document = documentOf("t".repeat(it + 2))
            waitForIdle()
        }

        assertEquals(List(20) { 1 }, List(20) { draws["code $it"] })
        onNodeWithText("tttttt").assertExists()
    }

    @Test
    fun `a link opens and one that would run as code does not`() = runDesktopComposeUiTest {
        val links = Links()
        show(
            listOf(text("open", RichTextSpanMark.Link(0..3, "https://a.b")), text("bad", RichTextSpanMark.Link(0..2, "javascript:x"))),
            links = links,
        )

        onNodeWithText("open").performMouseInput { moveTo(Offset(5f, 5f)); press(); release() }
        onNodeWithText("bad").performMouseInput { moveTo(Offset(5f, 5f)); press(); release() }
        waitForIdle()

        assertEquals(listOf("https://a.b"), links.opened)
    }

    @Test
    fun `an image keeps its shape, stays inside the viewer and opens its link`() = runDesktopComposeUiTest(width = 400, height = 600) {
        val links = Links()
        show(listOf(image(link = "https://a.b")), links = links, imageLoader = Images(Size(600f, 300f)))

        val bounds = onNodeWithContentDescription("logo").getUnclippedBoundsInRoot()
        assertEquals(300.dp, bounds.width)
        assertEquals(150.dp, bounds.bottom - bounds.top)
        onNodeWithContentDescription("logo").performClick()
        assertEquals(listOf("https://a.b"), links.opened)
    }

    @Test
    fun `an image between words stays inside the viewer`() = runDesktopComposeUiTest(width = 400, height = 600) {
        show(
            listOf(text("a \uFFFC b", RichTextSpanMark.Image(2..2, "a.png", description = "wide"))),
            imageLoader = Images(Size(900f, 90f)),
        )

        val bounds = onNodeWithContentDescription("wide").getUnclippedBoundsInRoot()
        assertTrue(abs((bounds.width - 300.dp).value) <= 1f, "$bounds")
    }

    @Test
    fun `list text lines up and wraps under itself`() = runDesktopComposeUiTest(width = 400, height = 900) {
        val long = "word ".repeat(30).trim()
        show(List(12) { item(long, ordered = true) })

        val ten = textLayoutOf("10. $long")
        val one = textLayoutOf("1. $long")
        assertTrue(ten.lineCount > 1)
        assertEquals(ten.getLineLeft(1), ten.getHorizontalPosition(4, true), absoluteTolerance = 1.5f)
        assertEquals(one.getLineLeft(1), one.getHorizontalPosition(3, true), absoluteTolerance = 1.5f)
        assertEquals(one.getLineLeft(1), 28f, absoluteTolerance = 1.5f)
    }

    @Test
    fun `a short item stays on one line in a parent that wraps it`() = runDesktopComposeUiTest(width = 400, height = 600) {
        setContent {
            Column {
                BasicRichTextViewer(RichTextDocument(listOf(item("two words"), item("three short words", indent = 2))))
                Box(Modifier.width(IntrinsicSize.Max)) { BasicRichTextViewer(RichTextDocument(listOf(item("four quite short words", checked = true)))) }
            }
        }

        listOf("\u2022 two words", "$SquareMarker three short words", "\u2611 four quite short words")
            .forEach { assertEquals(1, textLayoutOf(it).lineCount, it) }
    }

    @Test
    fun `right to left mirrors tables and lists`() = runDesktopComposeUiTest(width = 400, height = 600) {
        show(listOf(table(listOf("a", "b"), listOf("c", "d")), RichTextBlock("in item", listDepth = 1)), direction = LayoutDirection.Rtl)

        assertTrue(onNodeWithText("a").getUnclippedBoundsInRoot().left > onNodeWithText("b").getUnclippedBoundsInRoot().left)
        val view = onNodeWithTag(TAG).getUnclippedBoundsInRoot()
        assertEquals(view.right - 28.dp, onNodeWithText("in item").getUnclippedBoundsInRoot().right)
        assertTrue(onNodeWithText("a").getUnclippedBoundsInRoot().right <= view.right)
    }

    @Test
    fun `cells follow the alignment of their column`() = runDesktopComposeUiTest(width = 400, height = 300) {
        show(listOf(table(listOf("wide header"), listOf("1"), alignments = listOf(TextAlign.End))))

        val result = textLayoutOf("1")
        assertEquals(result.size.width.toFloat(), result.getLineRight(0), absoluteTolerance = 1f)
        assertEquals(textLayoutOf("wide header").size.width, result.size.width)
    }

    @Test
    fun `a wide table wraps its text first and scrolls when that is not enough`() = runDesktopComposeUiTest(width = 400, height = 900) {
        val long = "word ".repeat(20).trim()
        show(listOf(table(listOf("x", long)), table(List(8) { "column number $it" })))

        val view = onNodeWithTag(TAG).getUnclippedBoundsInRoot()
        assertTrue(onNodeWithText(long).getUnclippedBoundsInRoot().right <= view.right)
        assertTrue(onNodeWithText("column number 7").getUnclippedBoundsInRoot().left > view.right)
    }

    @Test
    fun `the copy buttons copy code and Markdown`() = runDesktopComposeUiTest(width = 400, height = 600) {
        var copied = ""
        @Suppress("DEPRECATION")
        val clipboard = object : androidx.compose.ui.platform.ClipboardManager {
            override fun setText(annotatedString: AnnotatedString) {
                copied = annotatedString.text
            }
            override fun getText(): AnnotatedString? = null
        }
        setContent {
            @Suppress("DEPRECATION")
            CompositionLocalProvider(LocalClipboardManager provides clipboard) {
                BasicRichTextViewer(RichTextDocument(listOf(code("a\n\tb"), table(listOf("h"), listOf("v")))))
            }
        }

        onNodeWithContentDescription("Copy code").performClick()
        assertEquals("a\n\tb", copied)
        onNodeWithContentDescription("Copy table").performClick()
        assertEquals("| h |\n| --- |\n| v |", copied)
    }

    @Test
    fun `values from a damaged document do not crash the layout`() = runDesktopComposeUiTest(width = 400, height = 600) {
        val huge = 1e9f.sp
        val blocks = listOf(
            RichTextBlock("a", spans = listOf(RichTextSpanMark.FontSize(0..0, huge)), lineHeight = (-3).sp),
            RichTextBlock("b", lineHeight = huge, textIndent = androidx.compose.ui.text.style.TextIndent(huge, huge)),
            RichTextBlock("c", headingLevel = 1, spans = listOf(RichTextSpanMark.BaselineShift(0..0, 1e9f))),
            RichTextBlock("d", RichTextBlockType.ListItem(true, Int.MAX_VALUE, Int.MIN_VALUE)),
            RichTextBlock("e", quote = RichTextQuote(depth = Int.MAX_VALUE), listDepth = Int.MAX_VALUE),
            RichTextBlock("\uFFFC", spans = listOf(RichTextSpanMark.Image(0..0, "", width = huge, height = huge))),
            RichTextBlock("\uFFFC", spans = listOf(RichTextSpanMark.Image(0..0, "", width = 1.sp, height = huge))),
            RichTextBlock("f\uFFFC", spans = listOf(RichTextSpanMark.Image(1..1, "", width = huge, height = (-1).sp))),
            table(listOf(""), listOf("")),
            RichTextBlock("g", spans = listOf(RichTextSpanMark.FontWeight(0..0, 5000))),
        )
        setContent {
            Column(Modifier.width(300.dp).verticalScroll(rememberScrollState())) {
                BasicRichTextViewer(RichTextDocument(blocks), imageLoader = Images(Size(Float.NaN, 0f)))
            }
        }
        waitForIdle()

        listOf("a", "b", "c").forEach { onNodeWithText(it).assertExists() }
    }

    @Test
    fun `selecting everything copies markers with their items`() = runDesktopComposeUiTest(width = 400, height = 300) {
        var copied = ""
        val document = RichTextDocument(listOf(text("First"), item("one", ordered = true), item("two", ordered = true), item("done", checked = true)))
        val clipboard = object : androidx.compose.ui.platform.Clipboard {
            override val nativeClipboard get() = error("not used")
            override suspend fun getClipEntry() = null
            @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
            override suspend fun setClipEntry(clipEntry: androidx.compose.ui.platform.ClipEntry?) {
                val transferable = clipEntry?.nativeClipEntry as java.awt.datatransfer.Transferable
                copied = transferable.getTransferData(java.awt.datatransfer.DataFlavor.stringFlavor).toString()
            }
        }
        setContent {
            CompositionLocalProvider(androidx.compose.ui.platform.LocalClipboard provides clipboard) {
                SelectionContainer(Modifier.testTag(TAG)) { BasicRichTextViewer(document, Modifier.size(300.dp, 200.dp)) }
            }
        }
        onNodeWithTag(TAG).performMouseInput {
            moveTo(Offset(1f, 3f)); press(); moveTo(Offset(100f, 40f)); moveTo(Offset(290f, 190f)); release()
        }
        waitForIdle()
        onNodeWithTag(TAG).performKeyInput { withKeyDown(SHORTCUT_MODIFIER) { keyDown(Key.C); keyUp(Key.C) } }
        waitForIdle()

        assertEquals("First\n1. one\n2. two\n\u2611 done", copied)
    }

    @Test
    fun `a long code block is as high as its lines and is copied whole`() {
        // A block of 80 lines is one text, one of 81 lines is not.
        listOf(TextStyle(fontSize = 10.sp), TextStyle(fontSize = 10.sp, lineHeight = 20.sp)).forEach { style ->
            fun height(lines: Int): Float {
                var height = 0f
                runDesktopComposeUiTest(width = 400, height = 3000) {
                    setContent {
                        BasicRichTextViewer(
                            RichTextDocument(listOf(code(List(lines) { "line $it" }.joinToString("\n")))),
                            Modifier.testTag(TAG),
                            textStyle = style,
                        )
                    }
                    height = onNodeWithTag(TAG).getUnclippedBoundsInRoot().let { it.bottom - it.top }.value
                }
                return height
            }
            val line = height(80) - height(79)
            assertEquals(line, height(81) - height(80), 1f, "$style")
            assertEquals(41 * line, height(121) - height(80), 1f, "$style")
        }

        var copied: String? = null
        val lines = List(100) { if (it == 40 || it == 79) "" else "line $it" }.joinToString("\n")
        runDesktopComposeUiTest(width = 400, height = 3000) {
            val clipboard = object : androidx.compose.ui.platform.Clipboard {
                override val nativeClipboard get() = error("not used")
                override suspend fun getClipEntry() = null
                @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
                override suspend fun setClipEntry(clipEntry: androidx.compose.ui.platform.ClipEntry?) {
                    val transferable = clipEntry?.nativeClipEntry as java.awt.datatransfer.Transferable
                    copied = transferable.getTransferData(java.awt.datatransfer.DataFlavor.stringFlavor).toString()
                }
            }
            setContent {
                CompositionLocalProvider(androidx.compose.ui.platform.LocalClipboard provides clipboard) {
                    SelectionContainer(Modifier.testTag(TAG)) {
                        BasicRichTextViewer(RichTextDocument(listOf(text("Before"), code(lines), text("After"))), Modifier.size(400.dp, 2900.dp))
                    }
                }
            }
            onNodeWithTag(TAG).performMouseInput {
                moveTo(Offset(1f, 3f)); press(); moveTo(Offset(100f, 400f)); moveTo(Offset(390f, 2890f)); release()
            }
            waitForIdle()
            onNodeWithTag(TAG).performKeyInput { withKeyDown(SHORTCUT_MODIFIER) { keyDown(Key.C); keyUp(Key.C) } }
            waitForIdle()
        }
        assertEquals("Before\n$lines\nAfter", copied)
    }

    @Test
    fun `a code block that grows long keeps its sideways scroll`() = runDesktopComposeUiTest(width = 200, height = 2000) {
        var lines by mutableStateOf(80)
        setContent {
            BasicRichTextViewer(RichTextDocument(listOf(code(List(lines) { "a line that is much wider than the screen $it" }.joinToString("\n")))))
        }
        val scrolls = SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange)
        fun scrolled() = onNode(scrolls).fetchSemanticsNode().config[SemanticsProperties.HorizontalScrollAxisRange].value()
        // Up to 80 lines, the text itself scrolls.
        onNodeWithText("screen 1\n", substring = true).performSemanticsAction(SemanticsActions.ScrollBy) { it(120f, 0f) }
        waitForIdle()
        assertEquals(120f, scrolled())
        lines = 81
        waitForIdle()
        assertEquals(120f, scrolled())
    }

    @Test
    fun `heading sizes follow the text around them`() = runDesktopComposeUiTest(width = 400, height = 300) {
        setContent {
            Column {
                BasicRichTextViewer(RichTextDocument(listOf(RichTextBlock("small", headingLevel = 1))), textStyle = TextStyle(fontSize = 10.sp))
                BasicRichTextViewer(RichTextDocument(listOf(RichTextBlock("large", headingLevel = 1))), textStyle = TextStyle(fontSize = 20.sp))
            }
        }
        fun height(text: String) = onNodeWithText(text).getUnclippedBoundsInRoot().let { it.bottom - it.top }.value
        assertEquals(2f, height("large") / height("small"), absoluteTolerance = 0.1f)
    }

    @Test
    fun `relative sizes of code and table headers follow the text around them`() = runDesktopComposeUiTest(width = 400, height = 300) {
        setContent {
            BasicRichTextViewer(
                RichTextDocument(listOf(code("val a"), table(listOf("Plan"), listOf("Pro")))),
                textStyle = TextStyle(fontSize = 40.sp),
                style = RichTextStyle(
                    codeBlock = CodeBlockStyle(textStyle = SpanStyle(fontSize = 0.5.em)),
                    table = TableStyle(headerTextStyle = TextStyle(fontSize = 0.5.em)),
                ),
            )
        }

        listOf("val a", "Plan").forEach { assertEquals(20.sp, textLayoutOf(it).layoutInput.style.fontSize, it) }
        assertEquals(40.sp, textLayoutOf("Pro").layoutInput.style.fontSize)
    }

    @Test
    fun `lines beside an image between words keep their height and the image does not cover them`() =
        runDesktopComposeUiTest(width = 400, height = 900) {
            val words = "word ".repeat(30)
            fun tall(at: Int, name: String) = RichTextSpanMark.Image(at..at, "a.png", description = name)
            var trim by mutableStateOf<LineHeightStyle?>(null)
            setContent {
                BasicRichTextViewer(
                    RichTextDocument(
                        listOf(
                            text("above"),
                            text("\uFFFC $words\uFFFC", tall(0, "first"), tall(words.length + 2, "last")),
                            text("below"),
                        )
                    ),
                    Modifier.width(300.dp),
                    textStyle = TextStyle(fontSize = 14.sp, lineHeight = 30.sp, lineHeightStyle = trim),
                    imageLoader = Images(Size(20f, 90f)),
                )
            }

            listOf(null, LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)).forEach { style ->
                trim = style
                waitForIdle()

                val layout = textLayoutOf("\uFFFC $words\uFFFC")
                assertTrue(layout.lineCount > 3)
                assertEquals(30f, layout.getLineTop(2) - layout.getLineTop(1), 1f)
                fun bounds(name: String) = onNodeWithContentDescription(name).getUnclippedBoundsInRoot()
                val top = onNodeWithText("\uFFFC $words\uFFFC").getUnclippedBoundsInRoot().top.value
                assertTrue(bounds("first").top >= onNodeWithText("above").getUnclippedBoundsInRoot().bottom, "$style")
                assertTrue(bounds("first").bottom.value <= top + layout.getLineBottom(0) + 1f, "$style")
                assertTrue(bounds("last").top.value >= top + layout.getLineBottom(layout.lineCount - 2) - 1f, "$style")
                assertTrue(bounds("last").bottom <= onNodeWithText("below").getUnclippedBoundsInRoot().top, "$style")
            }
        }

    @Test
    fun `code that ends at a line break has no background on the next line`() {
        listOf(TextDirection.Ltr to "aaaa bbbb", TextDirection.Rtl to "\u05D0\u05D0\u05D0\u05D0 \u05D1\u05D1\u05D1\u05D1").forEach { (direction, words) ->
            listOf(RichTextBlockType.Paragraph, RichTextBlockType.ListItem(ordered = false)).forEach { type ->
                codeAtLineBreak(RichTextBlock(words, type, listOf(RichTextSpanMark.CodeSpan(0..4)), textDirection = direction))
            }
        }
    }

    @Test
    fun `code that ends with a line break keeps the background of its last line`() = runDesktopComposeUiTest(width = 400, height = 300) {
        show(
            listOf(text("aaaa\nbbbb\n", RichTextSpanMark.CodeSpan(0..9))),
            style = RichTextStyle(inlineCode = InlineCodeStyle(background = Color.Red)),
        )

        val pixels = onRoot().captureToImage().toPixelMap()
        val layout = textLayoutOf("aaaa\nbbbb\n")
        listOf(0, 1).forEach { line ->
            val y = ((layout.getLineTop(line) + layout.getLineBottom(line)) / 2).toInt()
            assertTrue((0 until pixels.width).count { x -> pixels[x, y] == Color.Red } > 5, "line $line")
        }
    }

    private fun codeAtLineBreak(block: RichTextBlock) = runDesktopComposeUiTest(width = 400, height = 300) {
        setContent {
            BasicRichTextViewer(
                RichTextDocument(listOf(block)),
                Modifier.padding(20.dp).width(if (block.type is RichTextBlockType.ListItem) 95.dp else 65.dp),
                textStyle = TextStyle(fontSize = 20.sp),
                style = RichTextStyle(inlineCode = InlineCodeStyle(background = Color.Red)),
            )
        }
        waitForIdle()

        val layout = textLayoutOf(if (block.type is RichTextBlockType.ListItem) "• ${block.text}" else block.text)
        assertEquals(2, layout.lineCount, "$block")
        val pixels = onRoot().captureToImage().toPixelMap()
        fun redIn(line: Int) = (layout.getLineTop(line).toInt() + 21 until layout.getLineBottom(line).toInt() + 19)
            .sumOf { y -> (0 until pixels.width).count { x -> pixels[x, y] == Color.Red } }
        assertTrue(redIn(0) > 0, "$block")
        assertEquals(0, redIn(1), "$block")
    }

    @Test
    fun `short text and images follow the alignment of their block`() = runDesktopComposeUiTest(width = 400, height = 600) {
        show(
            listOf(
                RichTextBlock("mid", headingLevel = 1, textAlign = TextAlign.Center),
                RichTextBlock("end", textAlign = TextAlign.End),
                RichTextBlock("rtl", textDirection = TextDirection.Rtl),
                RichTextBlock("one", RichTextBlockType.ListItem(ordered = false), textAlign = TextAlign.Right),
                image().copy(textAlign = TextAlign.Center),
                image(description = "right").copy(textDirection = TextDirection.Rtl),
            ),
            imageLoader = Images(Size(100f, 50f)),
        )

        assertEquals(150f, textLayoutOf("mid").let { it.getLineLeft(0) + it.getLineRight(0) } / 2, 2f)
        listOf("end", "rtl").forEach { assertEquals(300f, textLayoutOf(it).getLineRight(0), 2f, it) }
        // The text engine of desktop keeps the indent of the first line free at the end too.
        assertTrue(textLayoutOf("\u2022 one").getLineRight(0) > 300f - 28f)
        assertEquals(100f, onNodeWithContentDescription("logo").getUnclippedBoundsInRoot().left.value, 1f)
        assertEquals(200f, onNodeWithContentDescription("right").getUnclippedBoundsInRoot().left.value, 1f)
    }

    @Test
    fun `a wide image in a list item stays inside the viewer`() = runDesktopComposeUiTest(width = 400, height = 600) {
        show(
            listOf("\uFFFC", "a \uFFFC").mapIndexed { index, text ->
                val at = text.lastIndex
                RichTextBlock(text, RichTextBlockType.ListItem(ordered = false), listOf(RichTextSpanMark.Image(at..at, "a", description = "$index")))
            },
            imageLoader = Images(Size(900f, 90f)),
        )

        listOf("0", "1").forEach {
            val bounds = onNodeWithContentDescription(it).getUnclippedBoundsInRoot()
            assertTrue(bounds.right <= 301.dp && bounds.width >= 268.dp, "$it: $bounds")
        }
    }

    @Test
    fun `an image in a table keeps its size and follows the width of the viewer`() = runDesktopComposeUiTest(width = 1200, height = 600) {
        var width by mutableStateOf(400.dp)
        val cells = listOf(
            RichTextTableCell("\uFFFC", listOf(RichTextSpanMark.Image(0..0, "a", description = "wide"))),
            RichTextTableCell("some text that is long enough to take the width of a phone"),
        )
        val document = RichTextDocument(listOf(RichTextBlock(type = RichTextBlockType.Table(RichTextTable(cells, emptyList())))))
        val widths = mutableListOf<Float>()
        setContent { BasicRichTextViewer(document, Modifier.width(width), imageLoader = Images(Size(900f, 90f))) }
        fun imageWidth() = onNodeWithContentDescription("wide").getUnclippedBoundsInRoot().width.value
        for (next in listOf(400.dp, 1100.dp, 400.dp)) {
            width = next
            waitForIdle()
            widths += imageWidth()
        }

        assertEquals(240f, widths[1], 1f)
        assertTrue(widths[0] in 96f..239f, "$widths")
        assertEquals(widths[0], widths[2], 1f)
    }

    @Test
    fun `a table that is too wide does not break a word`() = runDesktopComposeUiTest(width = 400, height = 900) {
        val word = "collectionsOfThings"
        val long = List(20) { "word" }.joinToString(" ")
        // The first table can wrap to fit, and the second one has to scroll.
        val tables = listOf(listOf("a $word", long), listOf("b $word", "c $word", "d $word", long))
        show(tables.map { table(it, it.map { "x" }) })

        val view = onNodeWithTag(TAG).getUnclippedBoundsInRoot()
        for (cell in tables.flatten().filter { word in it }) {
            val layout = textLayoutOf(cell)
            assertEquals(layout.getLineForOffset(2), layout.getLineForOffset(cell.lastIndex), cell)
        }
        assertTrue(onAllNodesWithText(long)[0].getUnclippedBoundsInRoot().right <= view.right)
        assertTrue(onAllNodesWithText(long)[1].getUnclippedBoundsInRoot().right > view.right)
    }

    @Test
    fun `a parent that asks for the height gets the one of a table that wraps`() = runDesktopComposeUiTest(width = 400, height = 1000) {
        val words = List(20) { "word" }.joinToString(" ")
        val blocks = listOf(table(listOf("x", "y"), listOf(words, words)), text("below"))
        var size by mutableStateOf<IntrinsicSize?>(null)
        setContent {
            Row(size?.let { Modifier.height(it) } ?: Modifier) {
                BasicRichTextViewer(RichTextDocument(blocks), Modifier.width(300.dp).testTag(TAG))
            }
        }
        fun bounds() = onNodeWithTag(TAG).getUnclippedBoundsInRoot() to onNodeWithText("below").getUnclippedBoundsInRoot()
        val free = bounds()
        for (next in IntrinsicSize.entries) {
            size = next
            waitForIdle()
            assertEquals(free, bounds(), "$next")
        }
    }

    @Test
    fun `an image between words takes the room at once when there is more`() {
        imageTakesRoom(IntrinsicSize.Max)
        imageTakesRoom(IntrinsicSize.Min)
    }

    private fun imageTakesRoom(size: IntrinsicSize) = runDesktopComposeUiTest(width = 1200, height = 600) {
        var room by mutableStateOf(300.dp)
        val document = RichTextDocument(listOf(text("a \uFFFC b", RichTextSpanMark.Image(2..2, "a.png", description = "wide"))))
        setContent {
            Box(Modifier.width(room)) {
                Box(Modifier.width(size)) { BasicRichTextViewer(document, imageLoader = Images(Size(900f, 90f))) }
            }
        }
        waitForIdle()
        room = 1100.dp
        mainClock.autoAdvance = false
        repeat(3) { mainClock.advanceTimeByFrame() }

        assertEquals(900f, onNodeWithContentDescription("wide").getUnclippedBoundsInRoot().width.value, 1f)
    }

    @Test
    fun `it can sit in a row that scrolls`() = runDesktopComposeUiTest(width = 400, height = 1400) {
        var overflow by mutableStateOf(CodeBlockOverflow.Scroll)
        setContent {
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                BasicRichTextViewer(
                    document = RichTextDocument(everything),
                    style = RichTextStyle(codeBlock = CodeBlockStyle(overflow = overflow)),
                    imageLoader = Images(Size(900f, 90f)),
                ) {
                    divider { Box(Modifier.testTag("divider")) { DefaultContent() } }
                }
            }
        }
        for (next in listOf(CodeBlockOverflow.Scroll, CodeBlockOverflow.Wrap)) {
            overflow = next
            waitForIdle()
            assertTrue(onNodeWithText("fun main() = Unit").getUnclippedBoundsInRoot().width > 50.dp, "$next")
            assertTrue(onNodeWithText("Plan").getUnclippedBoundsInRoot().width > 10.dp, "$next")
            assertTrue(onNodeWithTag("divider").getUnclippedBoundsInRoot().width > 50.dp, "$next")
        }
    }

    @Test
    fun `empty cells take their place and are not composed`() = runDesktopComposeUiTest(width = 400, height = 600) {
        val wide = List(50) { "h$it" }
        show(listOf(table(wide, *Array(50) { listOf("$it") }), table(listOf("a", "", "c"), listOf("", "", ""), listOf("", "", "z"))))

        onAllNodesWithItemInfo().assertCountEquals(50 + 50 + 2 + 1 + 2)
        val (c, z) = listOf("c", "z").map { onNodeWithText(it).getUnclippedBoundsInRoot() }
        assertEquals(c.left, z.left)
        assertTrue(z.top - c.bottom > 25.dp, "the empty row has a height")
    }

    @Test
    fun `an image with one huge side does not crash`() = runDesktopComposeUiTest(width = 400, height = 600) {
        val sides = listOf(1e37f.sp to TextUnit.Unspecified, TextUnit.Unspecified to 1e37f.sp, 90_000.sp to 1.sp)
        val images = sides.map { (width, height) -> RichTextSpanMark.Image(0..0, "a", width, height) }
        setContent {
            Column(Modifier.width(300.dp).verticalScroll(rememberScrollState())) {
                listOf(Size(1000f, 10f), Size(10f, 1000f), Size(1e-30f, 1e30f)).forEach { size ->
                    BasicRichTextViewer(
                        RichTextDocument(images.flatMap { listOf(RichTextBlock("\uFFFC", spans = listOf(it)), RichTextBlock("\uFFFC ", spans = listOf(it))) }),
                        imageLoader = Images(size),
                    )
                }
            }
        }
        waitForIdle()
    }

    @Test
    fun `long text at the largest size does not crash`() = runDesktopComposeUiTest(width = 400, height = 600) {
        val text = "W".repeat(6_000)
        fun marks(size: TextUnit) = listOf(RichTextSpanMark.FontSize(text.indices, size), RichTextSpanMark.LetterSpacing(text.indices, size))
        val blocks = listOf(200.sp, 1000.sp, 9.em, 62.em).flatMap { size ->
            listOf(
                RichTextBlock(text, headingLevel = 1, spans = marks(size)),
                RichTextBlock(text, spans = marks(size), lineHeight = 10.em),
                RichTextBlock("\n".repeat(6_000), spans = marks(size).map { it.withRange(0..5_999) }, lineHeight = size),
                RichTextBlock(text, spans = marks(size)),
                RichTextBlock(text, RichTextBlockType.ListItem(ordered = false), marks(size)),
                RichTextBlock(type = RichTextBlockType.Table(RichTextTable(listOf(RichTextTableCell(text, marks(size)), RichTextTableCell("b")), emptyList()))),
            )
        }
        var shown by mutableStateOf(0)
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(3f)) {
                // One by one, because all of them together are longer than a layout can be.
                BasicRichTextViewer(RichTextDocument(listOf(blocks[shown])), Modifier.verticalScroll(rememberScrollState()))
            }
        }
        for (index in blocks.indices) {
            shown = index
            waitForIdle()
        }
    }

    private companion object {
        const val TAG = "viewer"
        val SHORTCUT_MODIFIER: Key =
            if (System.getProperty("os.name") == "Mac OS X") Key.MetaLeft else Key.CtrlLeft
    }
}
