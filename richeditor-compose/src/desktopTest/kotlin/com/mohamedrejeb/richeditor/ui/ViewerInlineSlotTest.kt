package com.mohamedrejeb.richeditor.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.LocalClipboard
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
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.width
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextBlock
import com.mohamedrejeb.richeditor.document.RichTextBlockType
import com.mohamedrejeb.richeditor.document.RichTextDocument
import com.mohamedrejeb.richeditor.document.RichTextSpanMark
import com.mohamedrejeb.richeditor.document.RichTextTable
import com.mohamedrejeb.richeditor.document.RichTextTableCell
import com.mohamedrejeb.richeditor.model.ImageData
import com.mohamedrejeb.richeditor.model.ImageLoader
import com.mohamedrejeb.richeditor.ui.viewer.inlineSlotsOf
import com.mohamedrejeb.richeditor.ui.viewer.isNumberInRightToLeft
import com.mohamedrejeb.richeditor.ui.viewer.viewerTextContent
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.text.Bidi
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class, ExperimentalRichTextApi::class)
class ViewerInlineSlotTest {

    private class Links : UriHandler {
        val opened = mutableListOf<String>()
        override fun openUri(uri: String) {
            opened += uri
        }
    }

    private object Images : ImageLoader {
        @Composable
        override fun load(model: Any): ImageData = ImageData(
            object : Painter() {
                override val intrinsicSize = Size(20f, 20f)
                override fun DrawScope.onDraw() = drawRect(Color.Red)
            }
        )
    }

    /** `[part](url)` is a link and `$part$` a formula. */
    private fun block(source: String, type: RichTextBlockType = RichTextBlockType.Paragraph, headingLevel: Int = 0): RichTextBlock {
        val text = StringBuilder()
        val spans = mutableListOf<RichTextSpanMark>()
        var rest = source
        val pattern = Regex("""\[(.*?)]\((.*?)\)|\$([^$]*)\$""")
        while (true) {
            val match = pattern.find(rest) ?: break
            text.append(rest, 0, match.range.first)
            val start = text.length
            val isFormula = match.value.startsWith("$")
            text.append(match.groupValues[if (isFormula) 3 else 1])
            val range = start until text.length
            spans += if (isFormula) RichTextSpanMark.Math(range) else RichTextSpanMark.Link(range, match.groupValues[2])
            rest = rest.substring(match.range.last + 1)
        }
        return RichTextBlock(text.append(rest).toString(), type, spans, headingLevel)
    }

    private fun DesktopComposeUiTest.show(
        vararg blocks: RichTextBlock,
        modifier: Modifier = Modifier.width(300.dp),
        links: UriHandler = Links(),
        direction: LayoutDirection = LayoutDirection.Ltr,
        content: RichTextViewerScope.() -> Unit,
    ) {
        setContent {
            CompositionLocalProvider(LocalUriHandler provides links, LocalLayoutDirection provides direction) {
                BasicRichTextViewer(
                    RichTextDocument(blocks.toList()),
                    modifier.testTag("viewer"),
                    textStyle = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
                    imageLoader = Images,
                    content = content,
                )
            }
        }
        waitForIdle()
    }

    private fun DesktopComposeUiTest.layoutOf(text: String): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        onNodeWithText(text, substring = true).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        return results.single()
    }

    private fun DesktopComposeUiTest.bounds(tag: String): DpRect = onNodeWithTag(tag).getUnclippedBoundsInRoot()

    private fun RichTextViewerScope.boxes(width: Int = 40, height: Int = 16) {
        inlineMath { Box(Modifier.testTag("formula").size(width.dp, height.dp)) }
        link({ it.url.startsWith("cite:") }) { Box(Modifier.testTag("citation").size(width.dp, height.dp)) }
    }

    @Test
    fun `formulas and matching links are replaced and the others stay`() = runDesktopComposeUiTest(width = 400, height = 300) {
        val links = Links()
        show(block("see \$x^2\$ and [1](cite:7) or [site](https://a.b) end"), links = links) {
            inlineMath { BasicText("formula ${it.latex}") }
            link({ it.url.startsWith("cite:") }) { BasicText("${it.text} to ${it.url}") }
        }

        onNodeWithText("formula x^2").assertIsDisplayed()
        onNodeWithText("1 to cite:7").assertIsDisplayed()
        val text = "see \uFFFC and \uFFFC or site end"
        val layout = layoutOf(text)
        onNodeWithText(text).performMouseInput { click(layout.getBoundingBox(text.indexOf("site") + 1).center) }
        assertEquals(listOf("https://a.b"), links.opened)
    }

    private fun androidx.compose.ui.test.MouseInjectionScope.click(position: Offset) {
        moveTo(position)
        press()
        release()
    }

    @Test
    fun `content has its own size and sits where the text leaves room`() {
        listOf(LayoutDirection.Ltr, LayoutDirection.Rtl).forEach { direction ->
            runDesktopComposeUiTest(width = 400, height = 400) {
                show(block("above"), block("some words \$x\$ more"), block("below"), direction = direction) { boxes(width = 60, height = 50) }

                val formula = bounds("formula")
                assertEquals(60.dp, formula.width)
                assertEquals(50.dp, formula.bottom - formula.top)
                val text = onNodeWithText("some words", substring = true).getUnclippedBoundsInRoot()
                val layout = layoutOf("some words")
                assertEquals(layout.placeholderRects.single()!!.left, (formula.left - text.left).value, 1f)
                assertTrue(text.bottom - text.top >= 50.dp, "$text")
                assertTrue(formula.top >= onNodeWithText("above").getUnclippedBoundsInRoot().bottom)
                assertTrue(formula.bottom <= onNodeWithText("below").getUnclippedBoundsInRoot().top)
            }
        }
    }

    /** Compose reports the box of inline content where it is drawn, so the words around it say where it belongs. */
    @Test
    fun `each content sits between its own words in right to left text`() {
        val aleph = "\u05D0\u05D1\u05D2"
        val dalet = "\u05D3\u05D4\u05D5"
        val zayin = "\u05D6\u05D7\u05D8"
        val texts = listOf(
            "$aleph [1](cite:1) $dalet [22](cite:2) $zayin [333](cite:3) $aleph",
            "$aleph one [1](cite:1) $dalet two [22](cite:2) three $zayin",
            "one [1](cite:1) $aleph [22](cite:2) $dalet [333](cite:3) $zayin two",
            "one [1](cite:1) two [22](cite:2) three",
            "$aleph 5[1](cite:1)3 $dalet [22](cite:2) $zayin",
        )
        for (text in texts) for (direction in LayoutDirection.entries) for (width in listOf(390, 110)) {
            runDesktopComposeUiTest(width = 400, height = 400) {
                val block = block(text)
                show(block, modifier = Modifier.width(width.dp), direction = direction) {
                    link { Box(Modifier.testTag(it.text).size((it.text.length * 15).dp, 16.dp)) }
                }
                val first = block.text.take(3)
                val origin = onNodeWithText(first, substring = true).getUnclippedBoundsInRoot()
                val layout = layoutOf(first)
                val case = "$text $direction $width"
                layout.layoutInput.placeholders.map { it.start }.zip(block.spans.map { block.text.substring(it.range) }).forEach { (start, tag) ->
                    val content = bounds(tag)
                    val center = ((content.left + content.right) / 2 - origin.left).value
                    val line = layout.getLineForOffset(start)
                    assertEquals(line, layout.getLineForVerticalPosition(((content.top + content.bottom) / 2 - origin.top).value), case)
                    val around = listOf(start - 1, start + 1).filter { layout.getLineForOffset(it) == line }.map { layout.getBoundingBox(it).center.x }
                    around.forEach { assertTrue(kotlin.math.abs(it - center) <= content.width.value / 2 + 14, "$tag at $center, $around in $case") }
                }
            }
        }
    }

    @Test
    fun `content of any width stays on the line of its words in right to left text`() {
        val words = listOf("\u05D0\u05D1", "\u05D2\u05D3\u05D4", "\u05D5\u05D6", "\u05D7\u05D8\u05D9", "\u05DB\u05DC", "\u05DE\u05E0\u05E1")
        fun link(index: Int) = "[${"414213"[index]}$index](cite:$index)"
        val texts = mapOf(
            "a space before" to words.indices.joinToString(" ") { "${words[it]} ${link(it)}" },
            "nothing before" to words.indices.joinToString(" ") { "${words[it]}${link(it)}" },
            "an emoji before" to words.indices.joinToString(" ") { "${words[it]}\uD83D\uDE00${link(it)}" },
            "a family before" to words.indices.joinToString(" ") { "${words[it]}\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67${link(it)}" },
            "a heart before" to words.indices.joinToString(" ") { "${words[it]}\u2764\uFE0F${link(it)}" },
            "an accent before" to words.indices.joinToString(" ") { "${words[it]}\u05B8${link(it)}" },
            "Arabic accents before" to words.indices.joinToString(" ") { "\u0643\u062A\u0627\u0628\u0651\u064C${link(it)}" }.let { "${words[0]} $it" },
            "two in a row" to words.indices.joinToString(" ") { if (it % 2 == 0) "${words[it]} ${link(it)}${link(it + 1)}" else words[it] },
            "all in a row" to words[0] + words.indices.joinToString("") { link(it) } + words[1],
            "numbers around" to words.indices.joinToString(" ") { "${words[it]} 5${link(it)}3" },
        )
        for ((kind, source) in texts) for (width in 70..250 step 9) {
            runDesktopComposeUiTest(width = 400, height = 600) {
                val block = block(source)
                show(block, modifier = Modifier.width(width.dp), direction = LayoutDirection.Rtl) {
                    link { Box(Modifier.testTag(it.text).size((it.text.first().digitToInt() * 15).dp, 16.dp)) }
                }
                val first = words[0]
                val origin = onNodeWithText(first, substring = true).getUnclippedBoundsInRoot()
                val layout = layoutOf(first)
                val case = "$kind $width"
                val lines = layout.layoutInput.placeholders.map { it.start }.zip(block.spans.map { block.text.substring(it.range) }).map { (start, tag) ->
                    val content = bounds(tag)
                    val line = layout.getLineForOffset(start)
                    assertEquals(line, layout.getLineForVerticalPosition(((content.top + content.bottom) / 2 - origin.top).value), "$tag in $case")
                    assertTrue((content.left - origin.left).value >= -1f && (content.right - origin.left).value <= width + 1f, "$tag in $case")
                    line to content
                }
                // On each line the first one is the one on the right, and they do not touch each other.
                lines.zipWithNext { (line, content), (nextLine, next) ->
                    if (line == nextLine) assertTrue(next.right <= content.left + 1.dp, "$content $next in $case")
                }
            }
        }
    }

    @Test
    fun `content after an accent, an emoji or a number keeps its place in either direction`() {
        val aleph = "\u05D0\u05D1"
        // Each with whether 1 is on the left of 22.
        val sources = listOf(
            Triple("one $aleph [1](cite:1) \u05D2\u05D3\u05B8[22](cite:2) two", LayoutDirection.Ltr, true),
            Triple("one $aleph [1](cite:1) \u05D2\u05D3\u05B8[22](cite:2)", LayoutDirection.Ltr, true),
            Triple("one $aleph [1](cite:1) \u0643\u062A\u0627\u0628\u064C[22](cite:2) two", LayoutDirection.Ltr, true),
            Triple("one $aleph [1](cite:1) $aleph\uD83D\uDE00[22](cite:2) two", LayoutDirection.Ltr, true),
            Triple("one $aleph\u05B8[1](cite:1) \u05D2\u05D3[22](cite:2) $aleph two", LayoutDirection.Ltr, false),
            Triple("one $aleph [1](cite:1) \u05D2\u05D35[22](cite:2) two", LayoutDirection.Ltr, true),
            Triple("$aleph cafe\u0301[1](cite:1) $aleph [22](cite:2) \u05D2\u05D3", LayoutDirection.Rtl, false),
            Triple("one [1](cite:1)\u0663[22](cite:2) two $aleph", LayoutDirection.Ltr, true),
            Triple("$aleph one [1](cite:1) two[22](cite:2)\u0663", LayoutDirection.Rtl, false),
            Triple("$aleph [1](cite:1)\u200F[22](cite:2)\u200F[3](cite:3) $aleph", LayoutDirection.Rtl, false),
            Triple("$aleph one [1](cite:1) cafe\u0301[22](cite:2) $aleph", LayoutDirection.Rtl, false),
            Triple("$aleph one [1](cite:1) cafe\u0301[22](cite:2) two $aleph", LayoutDirection.Rtl, true),
        )
        val wrong = sources.filter { (source, direction, isFirstOnLeft) ->
            var isWrong = false
            runDesktopComposeUiTest(width = 400, height = 200) {
                show(block(source), direction = direction) { link { Box(Modifier.testTag(it.text).size((it.text.length * 15).dp, 16.dp)) } }
                isWrong = (bounds("1").left < bounds("22").left) != isFirstOnLeft
            }
            isWrong
        }
        assertEquals(emptyList(), wrong)

        // The word after 3 is on the next line.
        runDesktopComposeUiTest(width = 400, height = 200) {
            show(block("one [1](cite:1)$aleph [2](cite:2).5[3](cite:3)$aleph$aleph$aleph$aleph"), modifier = Modifier.width(150.dp)) {
                link { Box(Modifier.testTag(it.text).size(24.dp, 16.dp)) }
            }
            assertTrue(bounds("1").right <= bounds("3").left + 1.dp && bounds("3").right <= bounds("2").left, "${bounds("1")} ${bounds("3")} ${bounds("2")}")
        }
    }

    @Test
    fun `a long run of accents or digits before content is not searched one by one`() {
        for ((repeated, limit) in listOf("\u0301" to 1, "\u200D" to 1, "7" to 100, "." to 100)) {
            val text = "\u05D0 5" + repeated.repeat(20_000)
            var asked = 0
            isNumberInRightToLeft(text, offset = text.lastIndex, lineStart = 0) { asked++; false }
            assertTrue(asked <= limit, "$asked for ${repeated.first().code}")
        }
    }

    /** The order in mixed text by the Unicode rules, from [java.text.Bidi], against where the content is. */
    @Test
    fun `content is in the order of the Unicode rules in mixed text`() {
        val pieces = listOf(
            "\u05D0\u05D1", "\u05D2\u05D3\u05B8", "\u0643\u062A\u0628\u064C", "one", "cafe\u0301", "5", "\u0663", "\uD83D\uDE00", "x\uD83D\uDE00", ".", "(", " ", " ", " ",
        )
        val random = Random(7)
        val wrong = (0 until 200).mapNotNull { index ->
            val count = random.nextInt(2, 5)
            val source = buildString {
                append(listOf("\u05D0\u05D1 ", "one ").random(random))
                for (link in 1..count) {
                    append("[$link](cite:$link)")
                    repeat(random.nextInt(4)) { append(pieces.random(random)) }
                }
            }.trimEnd()
            var result: String? = null
            runDesktopComposeUiTest(width = 900, height = 100) {
                val block = block(source)
                show(block, direction = LayoutDirection.entries[index % 2]) {
                    link { Box(Modifier.testTag(it.text).size((it.text.toInt() * 12).dp, 16.dp)) }
                }
                val layout = layoutOf(block.text.take(2))
                val text = layout.layoutInput.text.text
                val starts = layout.layoutInput.placeholders.map { it.start }
                val isRtl = layout.getParagraphDirection(0) == ResolvedTextDirection.Rtl
                val bidi = Bidi(text, if (isRtl) Bidi.DIRECTION_RIGHT_TO_LEFT else Bidi.DIRECTION_LEFT_TO_RIGHT)
                val order = Array<Any>(text.length) { it }
                Bidi.reorderVisually(ByteArray(text.length) { bidi.getLevelAt(it).toByte() }, 0, order, 0, text.length)
                val expected = order.map { starts.indexOf(it) + 1 }.filter { it > 0 }
                val actual = (1..count).sortedBy { bounds("$it").left }
                if (expected != actual) result = "$source: $actual and not $expected"
            }
            result
        }
        assertEquals(emptyList(), wrong)
    }

    @Test
    fun `a row of content that wraps has no hole in either direction`() {
        fun link(index: Int) = "[${"414213"[index]}$index](cite:$index)"
        val row = (0..5).joinToString("") { link(it) }
        val sources = mapOf(LayoutDirection.Rtl to "\u05D0\u05D1$row\u05D2\u05D3", LayoutDirection.Ltr to "one \u05D0\u05D1$row\u05D2\u05D3 two")
        for ((direction, source) in sources) for (width in 70..250 step 9) {
            runDesktopComposeUiTest(width = 400, height = 600) {
                val block = block(source)
                show(block, modifier = Modifier.width(width.dp), direction = direction) {
                    link { Box(Modifier.testTag(it.text).size((it.text.first().digitToInt() * 15).dp, 16.dp)) }
                }
                val origin = onNodeWithText(block.text.take(2), substring = true).getUnclippedBoundsInRoot()
                val layout = layoutOf(block.text.take(2))
                val starts = layout.layoutInput.placeholders.map { it.start }
                val lines = starts.zip(block.spans.map { bounds(block.text.substring(it.range)) }).groupBy({ layout.getLineForOffset(it.first) }, { it.second })
                for ((line, contents) in lines) {
                    val case = "$direction $width line $line"
                    contents.zipWithNext { content, next -> assertEquals(content.left.value, next.right.value, 1.5f, case) }
                    val isOnlyContent = (layout.getLineStart(line) until layout.getLineEnd(line)).all { it in starts }
                    if (!isOnlyContent) continue
                    if (direction == LayoutDirection.Ltr) assertEquals(0f, (contents.last().left - origin.left).value, 1.5f, case)
                    else assertEquals(width.toFloat(), (contents.first().right - origin.left).value, 1.5f, case)
                }
            }
        }
    }

    @Test
    fun `content between a word of the other direction and an end of the line stays at that end`() {
        val word = "\u05D0\u05D1\u05D2"
        // The paragraphs go from left to right, and the content is in the order it is read in.
        listOf("one [1](cite:1) two $word[22](cite:2)[333](cite:3)", "[1](cite:1)$word one [22](cite:2) two [333](cite:3) end").forEach { source ->
            runDesktopComposeUiTest(width = 400, height = 200) {
                show(block(source)) { link { Box(Modifier.testTag(it.text).size((it.text.length * 15).dp, 16.dp)) } }

                assertTrue(bounds("1").right <= bounds("22").left, source)
                assertTrue(bounds("22").right <= bounds("333").left + 1.dp, source)
            }
        }
    }

    @Test
    fun `content keeps its place beside a checkbox and an image in right to left text`() {
        val words = listOf("\u05D0\u05D1\u05D2", "\u05D3\u05D4\u05D5", "\u05D6\u05D7\u05D8", "\u05D9\u05DB\u05DC")
        val text = "${words[0]} 1 ${words[1]} \uFFFC ${words[2]} 22 ${words[3]}"
        val one = RichTextSpanMark.Link(4..4, "cite:1")
        val image = RichTextSpanMark.Image(10..10, "a.png", width = 30.sp, height = 30.sp)
        val two = RichTextSpanMark.Link(16..17, "cite:2")
        listOf(listOf(one), listOf(one, two), listOf(one, image), listOf(one, image, two)).forEach { spans ->
            runDesktopComposeUiTest(width = 400, height = 200) {
                show(
                    RichTextBlock(text, RichTextBlockType.ListItem(ordered = false, checked = false), spans),
                    direction = LayoutDirection.Rtl,
                    modifier = Modifier.width(380.dp),
                ) {
                    link { Box(Modifier.testTag(it.text).size((it.text.length * 25).dp, 16.dp)) }
                }
                val layout = layoutOf(words[0])
                val shown = layout.layoutInput.text.text
                val left = onNodeWithText(words[0], substring = true).getUnclippedBoundsInRoot().left
                fun rightOf(word: Int) = layout.getBoundingBox(shown.indexOf(words[word])).right
                fun leftOf(word: Int) = layout.getBoundingBox(shown.indexOf(words[word]) + 2).left

                val first = bounds("1")
                assertTrue((first.right - left).value <= leftOf(0) && (first.left - left).value >= rightOf(1), "$spans $first")
                if (two in spans) {
                    val second = bounds("22")
                    assertTrue((second.right - left).value <= leftOf(2) && (second.left - left).value >= rightOf(3), "$spans $second")
                }
                if (image in spans) assertTrue(leftOf(1) - rightOf(2) in 30f..45f, "$spans")
                assertTrue(layout.size.width - layout.getBoundingBox(shown.indexOf(words[0])).right in 14f..45f, "room for the checkbox")
            }
        }
    }

    @Test
    fun `content next to each other keeps its order in right to left text`() = runDesktopComposeUiTest(width = 400, height = 200) {
        show(block("\u05D0\u05D1 [1](cite:1)[22](cite:2)[333](cite:3) \u05D3\u05D4"), direction = LayoutDirection.Rtl) {
            link { Box(Modifier.testTag(it.text).size((it.text.length * 15).dp, 16.dp)) }
        }

        assertEquals(bounds("1").left.value, bounds("22").right.value, 1.5f)
        assertEquals(bounds("22").left.value, bounds("333").right.value, 1.5f)
    }

    @Test
    fun `text makes room again when the content grows`() = runDesktopComposeUiTest(width = 400, height = 400) {
        var side by mutableStateOf(10)
        show(block("some \$x\$ words \$y\$ end"), block("below")) {
            inlineMath { Box(Modifier.testTag(it.latex).size(side.dp)) }
        }
        val before = bounds("y")

        side = 80
        waitForIdle()

        assertEquals(80.dp, bounds("x").width)
        assertTrue(bounds("y").left >= bounds("x").right, "$before ${bounds("y")}")
        assertTrue(onNodeWithText("below").getUnclippedBoundsInRoot().top >= bounds("y").bottom)

        side = 10
        waitForIdle()
        assertEquals(before, bounds("y"))
    }

    @Test
    fun `parents that ask for the size get the one it is drawn with`() {
        val block = block("some words around \$x\$ and [1](cite:1), enough of them for a second line")
        val item = block("an item with \$x\$ in it", RichTextBlockType.ListItem(ordered = true))
        val table = RichTextTable(listOf(RichTextTableCell("Name")), listOf(listOf(RichTextTableCell("a x b", listOf(RichTextSpanMark.Math(2..2))))))
        val task = block("a task with \$x\$ in it", RichTextBlockType.ListItem(ordered = false, checked = false))
        listOf(block, item, task, RichTextBlock(type = RichTextBlockType.Table(table))).forEach { content ->
            val heights = listOf(
                Modifier.width(200.dp),
                Modifier.width(200.dp).height(IntrinsicSize.Min),
                Modifier.width(200.dp).height(IntrinsicSize.Max),
            ).map { modifier ->
                var height = 0.dp
                runDesktopComposeUiTest(width = 400, height = 600) {
                    setContent { Box(modifier.testTag("parent")) { BasicRichTextViewer(RichTextDocument(listOf(content))) { boxes(height = 45) } } }
                    waitForIdle()
                    onNodeWithTag("formula").assertIsDisplayed()
                    height = bounds("parent").let { it.bottom - it.top }
                }
                height
            }
            assertEquals(1, heights.distinct().size, "$heights ${content.type}")
        }
    }

    @Test
    fun `a parent as wide as the content keeps it on one line`() = runDesktopComposeUiTest(width = 600, height = 600) {
        setContent {
            Column {
                Box(Modifier.width(IntrinsicSize.Max)) {
                    BasicRichTextViewer(RichTextDocument(listOf(block("first with \$x\$ in it"), block("item with \$x\$ in it", RichTextBlockType.ListItem(ordered = false))))) { boxes() }
                }
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    BasicRichTextViewer(RichTextDocument(listOf(block("task with \$x\$ in it", RichTextBlockType.ListItem(ordered = false, checked = true))))) { boxes() }
                }
                Box(Modifier.width(IntrinsicSize.Min)) { BasicRichTextViewer(RichTextDocument(listOf(block("narrow \$x\$ one")))) { boxes(width = 90) } }
                LazyColumn(Modifier.height(100.dp)) { item { BasicRichTextViewer(RichTextDocument(listOf(block("lazy \$x\$ one")))) { boxes() } } }
            }
        }
        waitForIdle()

        assertEquals(1, layoutOf("first with").lineCount)
        assertEquals(1, layoutOf("item with").lineCount)
        assertEquals(1, layoutOf("task with").lineCount)
        assertTrue(onNodeWithText("narrow", substring = true).getUnclippedBoundsInRoot().width >= 90.dp)
        onNodeWithText("lazy", substring = true).assertIsDisplayed()
    }

    @Test
    fun `content is never wider than the text`() = runDesktopComposeUiTest(width = 400, height = 400) {
        show(block("a \$x\$ b", RichTextBlockType.ListItem(ordered = false))) {
            inlineMath { Box(Modifier.testTag("formula").fillMaxWidth().height(10.dp)) }
        }

        val viewer = bounds("viewer")
        assertTrue(bounds("formula").right <= viewer.right && bounds("formula").width > 200.dp, "${bounds("formula")}")
    }

    @Test
    fun `a heading with a formula is still one`() = runDesktopComposeUiTest(width = 400, height = 200) {
        show(block("Title \$x\$", headingLevel = 2)) { boxes() }

        onNodeWithText("Title", substring = true).assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        onNodeWithTag("formula").assertIsDisplayed()
    }

    @Test
    fun `content is handed the style of its text without the indent`() = runDesktopComposeUiTest(width = 400, height = 200) {
        val styles = mutableMapOf<String, TextStyle>()
        show(block("Title \$a\$", headingLevel = 1), block("item \$b\$", RichTextBlockType.ListItem(ordered = false)), block("[c](https://a.b)")) {
            inlineMath { styles[it.latex] = it.textStyle }
            link { styles[it.text] = it.textStyle }
        }

        assertTrue(styles.getValue("a").fontSize.value > 14f)
        assertEquals(14.sp, styles.getValue("c").fontSize)
        assertEquals(null, styles.getValue("b").textIndent)
    }

    @Test
    fun `a selection has one character for the content`() = runDesktopComposeUiTest(width = 400, height = 200) {
        var copied = ""
        val clipboard = object : Clipboard {
            override val nativeClipboard get() = error("not used")
            override suspend fun getClipEntry() = null

            @OptIn(ExperimentalComposeUiApi::class)
            override suspend fun setClipEntry(clipEntry: ClipEntry?) {
                val transferable = clipEntry?.nativeClipEntry as Transferable
                copied = transferable.getTransferData(DataFlavor.stringFlavor).toString()
            }
        }
        setContent {
            CompositionLocalProvider(LocalClipboard provides clipboard) {
                SelectionContainer(Modifier.testTag("selection")) {
                    BasicRichTextViewer(RichTextDocument(listOf(block("one \$x\$ two"), block("three"))), Modifier.size(300.dp, 150.dp)) {
                        inlineMath { BasicText("formula") }
                    }
                }
            }
        }
        onNodeWithTag("selection").performMouseInput {
            moveTo(Offset(1f, 3f)); press(); moveTo(Offset(100f, 20f)); moveTo(Offset(290f, 140f)); release()
        }
        waitForIdle()
        val shortcut = if (System.getProperty("os.name") == "Mac OS X") Key.MetaLeft else Key.CtrlLeft
        onNodeWithTag("selection").performKeyInput { withKeyDown(shortcut) { keyDown(Key.C); keyUp(Key.C) } }
        waitForIdle()

        assertEquals("one \uFFFC two\nthree", copied)
    }

    @Test
    fun `a link around a formula still opens and its own entry comes first`() {
        val spans = listOf(RichTextSpanMark.Math(4..6), RichTextSpanMark.Link(4..6, "https://a.b"))
        val linkEntries = listOf<Pair<String, RichTextViewerScope.() -> Unit>>(
            "formula" to {},
            "formula" to { link({ it.url.startsWith("cite:") }) { BasicText("link") } },
            "link" to { link { BasicText("link") } },
        )
        linkEntries.forEach { (shown, entries) ->
            runDesktopComposeUiTest(width = 400, height = 200) {
                val links = Links()
                show(RichTextBlock("see x^2 here", spans = spans), links = links) {
                    inlineMath { BasicText("formula") }
                    entries()
                }
                val center = onNodeWithText(shown, useUnmergedTree = true).getUnclippedBoundsInRoot().let { Offset((it.left + it.right).value / 2, (it.top + it.bottom).value / 2) }
                onNodeWithTag("viewer").performMouseInput { click(center) }
                assertEquals(if (shown == "formula") listOf("https://a.b") else emptyList(), links.opened)
            }
        }
    }

    @Test
    fun `very high content does not crash`() {
        val spans = listOf(RichTextSpanMark.FontSize(0..1999, 200.sp), RichTextSpanMark.Math(0..1999))
        listOf(Modifier.width(300.dp), Modifier.width(300.dp).height(IntrinsicSize.Min)).forEach { modifier ->
            runDesktopComposeUiTest(width = 400, height = 200) {
                show(RichTextBlock("W".repeat(2000), spans = spans, lineHeight = 200.sp), modifier = modifier) {
                    inlineMath { BasicText(it.latex, style = it.textStyle) }
                }
                onNodeWithText("WWW", substring = true).assertExists()
            }
        }
    }

    @Test
    fun `a new formula has its room in the frame it appears in`() = runDesktopComposeUiTest(width = 400, height = 200) {
        var source by mutableStateOf("one \$x\$ two")
        setContent { BasicRichTextViewer(RichTextDocument(listOf(block(source)))) { inlineMath { Box(Modifier.testTag(it.latex).size(40.dp, 16.dp)) } } }
        waitForIdle()
        mainClock.autoAdvance = false

        source = "one \$x\$ two \$y\$ three"
        mainClock.advanceTimeByFrame()

        val room = layoutOf("three").placeholderRects.last()!!
        assertEquals(40f, room.width, 1f)
        assertEquals(room.left, bounds("y").left.value, 1f)
    }

    @Test
    fun `content is handed the marks that cover all of it`() = runDesktopComposeUiTest(width = 400, height = 200) {
        var style = TextStyle()
        val spans = listOf(
            RichTextSpanMark.FontSize(0..6, 2.em),
            RichTextSpanMark.Bold(2..4),
            RichTextSpanMark.Italic(3..6),
            RichTextSpanMark.TextColor(0..6, 0xFFFF0000),
            RichTextSpanMark.Math(2..4),
        )
        show(RichTextBlock("a xyz b", spans = spans)) { inlineMath { style = it.textStyle } }

        assertEquals(28.sp, style.fontSize)
        assertEquals(FontWeight.Bold, style.fontWeight)
        assertEquals(null, style.fontStyle)
        assertEquals(Color.Red, style.color)
    }

    @Test
    fun `marks inside a replaced link are not drawn behind the content`() {
        val spans = listOf(RichTextSpanMark.Link(2..4, "cite:1"), RichTextSpanMark.CodeSpan(2..4), RichTextSpanMark.CodeSpan(6..6))
        val content = viewerTextContent("a xyz b", spans, RichTextStyle(), Links(), replaced = listOf(spans[0]))

        assertEquals("a \uFFFC b", content.text.text)
        assertEquals(listOf(TextRange(4, 5)), content.codeRanges)
    }

    @Test
    fun `marks across the edges of a replaced link stay on the text around it`() {
        // "a words b more", where the link is "words" and its content is at 2.
        val link = RichTextSpanMark.Link(2..6, "cite:1")
        val expected = mapOf(
            2..3 to null,
            5..6 to null,
            3..5 to null,
            2..6 to TextRange(2, 3),
            4..13 to TextRange(3, 10),
            0..4 to TextRange(0, 2),
            0..13 to TextRange(0, 10),
        )
        expected.forEach { (range, styled) ->
            fun contentWith(mark: RichTextSpanMark) =
                viewerTextContent("a words b more", listOf(link, mark), RichTextStyle(), Links(), replaced = listOf(link))
            val spans = contentWith(RichTextSpanMark.Bold(range)).text.spanStyles
            assertEquals(listOfNotNull(styled), spans.map { TextRange(it.start, it.end) }, "$range")
            val code = contentWith(RichTextSpanMark.CodeSpan(range)).codeRanges
            assertEquals(listOfNotNull(styled.takeIf { range != 2..6 }), code, "$range")
        }
    }

    @Test
    fun `where marks disagree beside a replaced link the last one still counts`() {
        val link = RichTextSpanMark.Link(0..1, "cite:1")
        val spans = listOf(link, RichTextSpanMark.FontSize(2..3, 30.sp), RichTextSpanMark.FontSize(1..3, 20.sp))
        val content = viewerTextContent("abcd", spans, RichTextStyle(), Links(), replaced = listOf(link))

        assertEquals(listOf(20.sp), content.text.spanStyles.map { it.item.fontSize })
    }

    @Test
    fun `very long content under a parent that asks for the width does not crash`() {
        val formula = "\$" + "wide ".repeat(20_000) + "\$"
        listOf<@Composable (@Composable () -> Unit) -> Unit>(
            { Box(Modifier.width(IntrinsicSize.Max)) { it() } },
            { Box(Modifier.width(IntrinsicSize.Min)) { it() } },
            { Row(Modifier.horizontalScroll(rememberScrollState())) { it() } },
        ).forEach { parent ->
            runDesktopComposeUiTest(width = 400, height = 200) {
                setContent { parent { BasicRichTextViewer(RichTextDocument(listOf(block("a $formula b")))) { inlineMath { BasicText(it.latex) } } } }
                waitForIdle()
                onNodeWithText("wide", substring = true).assertExists()
            }
        }
    }

    @Test
    fun `the height with a wide image is the one it is drawn with`() {
        val spans = listOf(RichTextSpanMark.Image(0..0, "a.png", width = 600.sp, height = 600.sp), RichTextSpanMark.Math(2..2))
        val heights = listOf(Modifier.width(200.dp), Modifier.width(200.dp).height(IntrinsicSize.Min)).map { modifier ->
            var height = 0.dp
            runDesktopComposeUiTest(width = 400, height = 900) {
                show(RichTextBlock("\uFFFC x", spans = spans), modifier = modifier) { boxes() }
                height = bounds("viewer").let { it.bottom - it.top }
            }
            height
        }

        assertEquals(1, heights.distinct().size, "$heights")
        assertTrue(heights[0] in 200.dp..260.dp, "$heights")
    }

    @Test
    fun `an image right after content does not make the text wider`() {
        fun widthOf(modifier: Modifier): Float {
            var width = 0f
            runDesktopComposeUiTest(width = 400, height = 200) {
                val spans = listOf(RichTextSpanMark.Math(2..2), RichTextSpanMark.Image(3..3, "a.png", width = 20.sp, height = 20.sp))
                show(RichTextBlock("a x\uFFFC b", spans = spans), modifier = modifier) { boxes() }
                width = layoutOf("a ").multiParagraph.let { if (modifier == Modifier) it.maxIntrinsicWidth else it.width }
            }
            return width
        }

        assertEquals(widthOf(Modifier), widthOf(Modifier.width(IntrinsicSize.Max)), 2f)
    }

    @Test
    fun `content next to each other and at the start of an item sits side by side`() = runDesktopComposeUiTest(width = 400, height = 200) {
        show(block("[1](cite:1)[2](cite:2) end", RichTextBlockType.ListItem(ordered = false))) {
            link { Box(Modifier.testTag(it.text).size(30.dp, 16.dp)) }
        }

        assertEquals(bounds("1").right.value, bounds("2").left.value, 1f)
        assertEquals(bounds("1").top, bounds("2").top)
        assertTrue(bounds("1").left > bounds("viewer").left)
    }

    @Test
    fun `a formula with a line break in a list item is handed over once`() = runDesktopComposeUiTest(width = 400, height = 200) {
        val formulas = mutableSetOf<String>()
        show(block("a \$x +\n y\$ b\nnext", RichTextBlockType.ListItem(ordered = false))) { inlineMath { formulas += it.latex } }

        assertEquals(setOf("x +  y"), formulas)
        onNodeWithText("next").assertExists()
    }

    @Test
    fun `slots are equal when the entries and what they are given are`() {
        val block = block("a [1](cite:1) \$x\$ b")
        val slots = RichTextViewerSlots().apply {
            inlineMath {}
            link({ it.url == "cite:1" }) {}
        }
        fun slotsOf(style: TextStyle) = inlineSlotsOf(block.text, block.spans, style, slots)

        assertEquals(2, slotsOf(TextStyle()).size)
        assertEquals(slotsOf(TextStyle()), slotsOf(TextStyle()))
        assertNotEquals(slotsOf(TextStyle()), slotsOf(TextStyle(fontSize = 20.sp)))
    }

    @Test
    fun `the last entry that matches counts and can read a state`() = runDesktopComposeUiTest(width = 400, height = 200) {
        var isSpecial by mutableStateOf(false)
        show(block("a [b](cite:1) c [d](https://a.b)")) {
            link { BasicText("any ${it.text}") }
            link({ isSpecial && it.url.startsWith("cite:") }) { BasicText("special ${it.text}") }
        }
        onNodeWithText("any b").assertExists()
        onNodeWithText("any d").assertExists()

        isSpecial = true
        waitForIdle()

        onNodeWithText("special b").assertExists()
        onNodeWithText("any d").assertExists()
        onAllNodesWithText("any b").assertCountEquals(0)
    }

    @Test
    fun `a link that runs as code is not handed over`() = runDesktopComposeUiTest(width = 400, height = 200) {
        show(block("a [b](java script:x) c [d](javascript:x)")) { link { BasicText("entry ${it.text}") } }

        onAllNodesWithText("entry", substring = true).assertCountEquals(0)
        onNodeWithText("a b c d").assertExists()
    }

    @Test
    fun `marks and images around and inside a replaced link are kept apart`() = runDesktopComposeUiTest(width = 400, height = 200) {
        val clicks = mutableListOf<String>()
        val spans = listOf(
            RichTextSpanMark.Image(0..0, "a.png", description = "first"),
            RichTextSpanMark.Link(2..6, "cite:1"),
            RichTextSpanMark.Image(4..4, "b.png", description = "logo"),
            RichTextSpanMark.Math(6..6),
            RichTextSpanMark.Bold(3..9),
            RichTextSpanMark.CodeSpan(5..10),
            RichTextSpanMark.Image(12..12, "c.png", description = "last"),
        )
        show(RichTextBlock("\uFFFC a \uFFFC b cde \uFFFC", spans = spans)) {
            inlineMath { BasicText("formula") }
            link { link -> BasicText("link:${link.text}", Modifier.clickable { clicks += link.url }) }
        }

        onAllNodesWithText("formula").assertCountEquals(0)
        onNodeWithText("link:", substring = true).performClick()
        assertEquals(listOf("cite:1"), clicks)
    }
}
