@file:OptIn(ExperimentalRichTextApi::class, ExperimentalTestApi::class, ExperimentalMaterial3Api::class)

package com.mohamedrejeb.richeditor.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.highlight.CodeBlockColors
import com.mohamedrejeb.richeditor.highlight.CodeToken
import com.mohamedrejeb.richeditor.highlight.CodeTokenKind
import com.mohamedrejeb.richeditor.highlight.CodeTokenizer
import com.mohamedrejeb.richeditor.document.RichTextDocument
import com.mohamedrejeb.richeditor.document.fromMarkdown
import com.mohamedrejeb.richeditor.model.HeadingStyle
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.paragraph.type.ListPrefixAlignment
import com.mohamedrejeb.richeditor.ui.material3.OutlinedRichTextEditor
import com.mohamedrejeb.richeditor.ui.material3.RichText
import com.mohamedrejeb.richeditor.ui.material3.RichTextDefaults
import com.mohamedrejeb.richeditor.ui.material3.RichTextEditor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** What each part of a [RichTextStyle] does in a text and in an editor. */
class StyleParameterTest {

    private fun layoutOf(
        markdown: String,
        style: RichTextStyle,
        isEditor: Boolean,
        density: Float = 1f,
        setup: RichTextState.() -> Unit = {},
    ): TextLayoutResult {
        val state = RichTextState().setMarkdown(markdown).apply(setup)
        var layout: TextLayoutResult? = null
        runDesktopComposeUiTest {
            setContent {
                androidx.compose.runtime.CompositionLocalProvider(
                    androidx.compose.ui.platform.LocalDensity provides Density(density),
                ) {
                    if (isEditor) BasicRichTextEditor(state, style, onTextLayout = { layout = it })
                    else BasicRichText(state, style, onTextLayout = { layout = it })
                }
            }
            waitForIdle()
        }
        return layout!!
    }

    private fun TextLayoutResult.styleOf(text: String): SpanStyle {
        val start = layoutInput.text.indexOf(text)
        return layoutInput.text.spanStyles
            .filter { it.start <= start && it.end >= start + text.length }
            .fold(SpanStyle()) { merged, range -> merged.merge(range.item) }
    }

    @Test
    fun `the whole style of links, code and headings counts, and none of the config`() {
        val style = RichTextStyle(
            links = TextLinkStyles(SpanStyle(color = Color.Red, fontWeight = FontWeight.Bold)),
            inlineCode = InlineCodeStyle(textStyle = SpanStyle(color = Color.Green, letterSpacing = 3.sp)),
            headings = mapOf(HeadingStyle.H1 to TextStyle(color = Color.Blue, fontSize = 50.sp)),
        )
        listOf(true, false).forEach { isEditor ->
            val layout = layoutOf("# head\n\n[link](https://a.b) `code`", style, isEditor) {
                config.linkColor = Color.Yellow
                config.codeSpanColor = Color.Yellow
                config.headingTextStyles = mapOf(HeadingStyle.H1 to TextStyle(color = Color.Yellow))
            }
            assertEquals(Color.Red, layout.styleOf("link").color)
            assertEquals(FontWeight.Bold, layout.styleOf("link").fontWeight)
            assertEquals(Color.Green, layout.styleOf("code").color)
            assertEquals(FontFamily.Monospace, layout.styleOf("code").fontFamily)
            assertEquals(3.sp, layout.styleOf("code").letterSpacing)
            assertEquals(Color.Blue, layout.styleOf("head").color)
            assertEquals(50.sp, layout.styleOf("head").fontSize)
        }
    }

    @Test
    fun `list markers have the style, the alignment and the exact indent`() {
        val list = ListStyle(indent = 30.5.dp, markerStyle = SpanStyle(color = Color.Red, fontWeight = FontWeight.Bold))
        listOf(true, false).forEach { isEditor ->
            val end = layoutOf("1. one", RichTextStyle(list = list), isEditor, density = 2f)
            assertEquals(Color.Red, end.styleOf("1. ").color)
            assertEquals(FontWeight.Bold, end.styleOf("1. ").fontWeight)
            assertEquals(61f, end.getHorizontalPosition(3, usePrimaryDirection = true), 1f)

            val start = layoutOf("1. one", RichTextStyle(list = list.copy(markerAlignment = ListPrefixAlignment.Start)), isEditor, density = 2f)
            assertEquals(61f, start.getHorizontalPosition(0, usePrimaryDirection = true), 1f)
        }
    }

    private val redKeywords = SpanStyle().let { none ->
        CodeBlockColors(keyword = SpanStyle(color = Color.Red), string = none, number = none, comment = none, annotation = none)
    }

    private val shouting = CodeTokenizer { code, _ -> listOf(CodeToken(0, code.length, CodeTokenKind.Keyword)) }

    @Test
    fun `the tokenizer of the style colours code, also in a viewer`() {
        val style = RichTextStyle(codeBlock = CodeBlockStyle(colors = redKeywords, tokenizer = shouting, overflow = CodeBlockOverflow.Wrap))
        listOf(true, false).forEach { isEditor ->
            assertEquals(Color.Red, layoutOf("```foo\nhello\n```", style, isEditor).styleOf("hello").color)
        }
        runDesktopComposeUiTest {
            setContent {
                BasicRichTextViewer(RichTextDocument.fromMarkdown("```foo\nhello\n```"), Modifier.testTag("viewer"), style = style)
            }
            assertTrue(hasPixel("viewer") { it.red > 0.8f && it.green < 0.3f && it.blue < 0.3f })
        }
    }

    @Test
    fun `inline code has a border, everywhere`() {
        val inlineCode = InlineCodeStyle(
            textStyle = SpanStyle(color = Color.Black),
            background = Color.Transparent,
            borderColor = Color.Red,
            borderWidth = 2.dp,
            contentPadding = PaddingValues(4.dp),
        )
        listOf(inlineCode to true, inlineCode.copy(borderColor = Color.Unspecified) to false).forEach { (code, isBordered) ->
            val style = RichTextStyle(inlineCode = code)
            runDesktopComposeUiTest {
                val state = RichTextState().setMarkdown("some `code` here")
                setContent {
                    Column {
                        BasicRichText(state, style, Modifier.testTag("text"))
                        BasicRichTextEditor(state, style, Modifier.testTag("editor"))
                        BasicRichTextViewer(state.toRichTextDocument(), Modifier.testTag("viewer"), style = style)
                    }
                }
                listOf("text", "editor", "viewer").forEach { tag ->
                    assertEquals(isBordered, hasPixel(tag) { it.red > 0.9f && it.green < 0.1f }, tag)
                }
            }
        }
    }

    @Test
    fun `the Material composables pass the style on and keep it from what is inside them`() = runDesktopComposeUiTest {
        val state = RichTextState().setMarkdown("[link](https://a.b)")
        val inner = RichTextState().setMarkdown("[inner](https://a.b)")
        val layouts = mutableMapOf<String, TextLayoutResult>()
        val primary = Color(0xFF123456)
        setContent {
            MaterialTheme(lightColorScheme(primary = primary)) {
                val style = RichTextDefaults.style()
                val label: @Composable () -> Unit = { RichText(inner, onTextLayout = { layouts["inner"] = it }) }
                Column {
                    RichText(state, style, onTextLayout = { layouts["text"] = it })
                    RichTextEditor(state, style, label = label, onTextLayout = { layouts["filled"] = it })
                    OutlinedRichTextEditor(state, style, onTextLayout = { layouts["outlined"] = it })
                    com.mohamedrejeb.richeditor.ui.material.RichText(state, style, onTextLayout = { layouts["material text"] = it })
                }
            }
        }
        waitForIdle()
        listOf("text", "filled", "outlined", "material text").forEach { assertEquals(primary, layouts.getValue(it).styleOf("link").color, it) }
        assertEquals(inner.config.linkColor, layouts.getValue("inner").styleOf("inner").color)
    }

    private fun androidx.compose.ui.test.ComposeUiTest.hasPixel(tag: String, predicate: (Color) -> Boolean): Boolean {
        val pixels = onNodeWithTag(tag).captureToImage().toPixelMap()
        return (0 until pixels.width).any { x -> (0 until pixels.height).any { y -> predicate(pixels[x, y]) } }
    }
}
