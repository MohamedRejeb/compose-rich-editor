package com.mohamedrejeb.richeditor.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichTextState
import kotlin.test.Test
import kotlin.test.assertEquals

/** Values from a document that are at, or far over, what a layout can take. */
@OptIn(ExperimentalTestApi::class, ExperimentalRichTextApi::class)
class UnusableValuesLayoutTest {

    private fun draws(html: String) = draws(RichTextState().apply { setHtml(html) })

    private fun draws(state: RichTextState) {
        for (editor in listOf(false, true)) {
            runDesktopComposeUiTest(400, 400) {
                setContent {
                    // A phone with a sharp screen and a large font setting.
                    CompositionLocalProvider(LocalDensity provides Density(4f, 2f)) {
                        Column(Modifier.width(100.dp).verticalScroll(rememberScrollState())) {
                            if (editor) BasicRichTextEditor(state = state)
                            else BasicRichText(state = state)
                        }
                    }
                }
                waitForIdle()
                onRoot().captureToImage()
            }
        }
    }

    @Test
    fun `huge text values are drawn`() {
        for (value in listOf("1000", "1001", "99999999", "9".repeat(50))) {
            draws("<p style=\"line-height:$value\">line</p><p style=\"line-height:${value}px;text-indent:${value}px\">line</p>")
            draws("<p><span style=\"font-size:${value}px\">font</span><span style=\"font-size:${value}em\">font</span></p>")
            draws("<p><span style=\"letter-spacing:${value}px;text-shadow:red ${value}px 1px ${value}px\">letter</span></p>")
            draws("<p><span style=\"font-size:1000px;baseline-shift:$value%\">shift</span></p>")
        }
        draws("<p style=\"text-indent:-1000px\"><span style=\"letter-spacing:-1000px;text-shadow:red -1000px 1px -1000px\">negative</span></p>")
        draws("<p><span style=\"font-size:1000px;baseline-shift:-1000%\">negative</span></p>")
        draws("<p style=\"line-height:20px\"><span style=\"font-size:0px\">no size</span></p>")
        draws("<p style=\"line-height:1.5\"><span style=\"font-size:0px\">no size</span></p>")
        draws("<p>" + "<span style=\"font-size:10em\">x".repeat(50) + "nested</p>")
        draws("<p><span style=\"font-size:0px\"><span style=\"font-size:99999999em\">nested</span></span></p>")
    }

    @Test
    fun `nested HTML tags in Markdown are drawn`() {
        draws(RichTextState().apply { setMarkdown("a " + "<h1>x".repeat(23)) })
    }

    @Test
    fun `pasted HTML with unusable values does not throw`() {
        val html = "<p style=\"line-height:-3\"><span style=\"font-size:99999999px\">pasted&#xFFFFFFF;</span></p>"
        val state = RichTextState().apply {
            setText("hello ")
            selection = TextRange(6)
            pendingClipboardHtml = html
            onTextFieldValueChange(TextFieldValue("hello pasted?", TextRange(13)))
        }

        assertEquals("hello pasted\uFFFD", state.annotatedString.text)
    }

    @Test
    fun `huge images are drawn`() {
        for (value in listOf("1000", "4000", "8000", "30000", "40000", "99999999", "2147483647", "9".repeat(50))) {
            draws("<p>a<img src=\"a.png\" width=\"$value\" height=\"$value\"></p>")
            draws("<p>a<img src=\"a.png\" width=\"10\" height=\"$value\"></p>")
            draws("<p>a<img src=\"a.png\" width=\"$value\" height=\"10\"></p>")
            draws("<p>a<img src=\"a.png\" width=\"$value\" height=\"1001\"></p>")
        }
    }
}
