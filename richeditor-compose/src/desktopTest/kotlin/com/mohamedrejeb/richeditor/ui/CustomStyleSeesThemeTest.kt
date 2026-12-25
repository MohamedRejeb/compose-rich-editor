@file:OptIn(ExperimentalRichTextApi::class, ExperimentalTestApi::class)

package com.mohamedrejeb.richeditor.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichSpanDrawScope
import com.mohamedrejeb.richeditor.model.RichSpanStyle
import com.mohamedrejeb.richeditor.model.RichTextState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** A style of an app takes its colours from each text it is shown in, the viewer included. */
class CustomStyleSeesThemeTest {

    private object Spoiler : RichSpanStyle {
        val boxes = mutableListOf<Int>()

        override fun getSpanStyle(style: RichTextStyle) = SpanStyle(color = style.links.style!!.color)

        override fun RichSpanDrawScope.drawBehind() {
            boxes += lineBounds.size
            lineBounds.forEach { drawRoundRect(style.dividerColor, it.topLeft, it.size, CornerRadius(4.dp.toPx())) }
        }
    }

    @Test
    fun `a custom style follows the look of each text`() = runDesktopComposeUiTest {
        val state = RichTextState().setText("some words that are long enough for two lines")
        state.addRichSpan(Spoiler, TextRange(0, 30))
        fun look(text: Color, box: Color) = RichTextStyle(links = TextLinkStyles(SpanStyle(color = text)), dividerColor = box)
        val colors = mutableMapOf<String, Set<Color>>()
        fun colorsOf(it: TextLayoutResult) = it.layoutInput.text.spanStyles.map { span -> span.item.color }.toSet()
        setContent {
            Column(Modifier.width(200.dp)) {
                BasicRichText(state, onTextLayout = { colors["a"] = colorsOf(it) }, richTextStyle = look(Color.Red, Color.Yellow))
                BasicRichText(state, onTextLayout = { colors["b"] = colorsOf(it) }, richTextStyle = look(Color.Blue, Color.Cyan))
                BasicRichTextViewer(state.toRichTextDocument(), style = look(Color.Black, Color.Magenta))
            }
        }
        waitForIdle()
        assertTrue(Color.Red in colors.getValue("a") && Color.Blue !in colors.getValue("a"))
        assertTrue(Color.Blue in colors.getValue("b") && Color.Red !in colors.getValue("b"))
        val image = onRoot().captureToImage()
        val pixels = IntArray(image.width * image.height).also { image.readPixels(it) }.toSet()
        listOf(Color.Yellow, Color.Cyan, Color.Magenta).forEach { assertTrue(it.value.shr(32).toInt() in pixels, "$it") }
        assertEquals(setOf(2), Spoiler.boxes.toSet())
    }
}
