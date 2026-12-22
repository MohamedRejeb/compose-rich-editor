package com.mohamedrejeb.richeditor.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalClipboardManager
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
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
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
            image { BasicText("image ${it.url}") }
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

        listOf("\u2022 two words", "\u25AA three short words", "\u2611 four quite short words")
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
        onNodeWithTag(TAG).performKeyInput { withKeyDown(Key.CtrlLeft) { keyDown(Key.C); keyUp(Key.C) } }
        waitForIdle()

        assertEquals("First\n1. one\n2. two\n\u2611 done", copied)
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

    private companion object {
        const val TAG = "viewer"
    }
}
