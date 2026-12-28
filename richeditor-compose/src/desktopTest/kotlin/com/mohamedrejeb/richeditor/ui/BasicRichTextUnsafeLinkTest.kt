package com.mohamedrejeb.richeditor.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import com.mohamedrejeb.richeditor.model.RichTextState
import kotlin.test.Test
import kotlin.test.assertEquals

/** A document can come from anyone, so a tap must not hand an address that runs as code to the system. */
class BasicRichTextUnsafeLinkTest {

    private class Taps(val opened: List<String>, val onParent: Int)

    /** Taps a link to [url] in a rich text inside something clickable. */
    @OptIn(ExperimentalTestApi::class)
    private fun tapLinkTo(url: String, onOpen: () -> Unit = {}): Taps {
        val opened = mutableListOf<String>()
        var onParent = 0
        runDesktopComposeUiTest {
            val state = RichTextState()
            state.addLink(text = "link", url = url)
            var layout: TextLayoutResult? = null
            setContent {
                CompositionLocalProvider(
                    LocalUriHandler provides object : UriHandler {
                        override fun openUri(uri: String) {
                            opened += uri
                            onOpen()
                        }
                    },
                ) {
                    Box(Modifier.clickable { onParent++ }) {
                        BasicRichText(
                            state = state,
                            modifier = Modifier.width(400.dp).testTag("text"),
                            onTextLayout = { layout = it },
                        )
                    }
                }
            }
            onNodeWithTag("text", useUnmergedTree = true)
                .performTouchInput { click(checkNotNull(layout).getBoundingBox(1).center) }
            waitForIdle()
        }
        return Taps(opened, onParent)
    }

    @Test
    fun `a link that runs as code does not open and counts as text`() {
        listOf("javascript:alert(1)", " JaVa\nScript:alert(1)", "vbscript:x", "data:text/html,<b>x</b>").forEach { url ->
            val taps = tapLinkTo(url)
            assertEquals(emptyList(), taps.opened, url)
            assertEquals(1, taps.onParent, url)
        }
    }

    @Test
    fun `other links open`() {
        listOf("https://example.com", "mailto:a@example.com", "myapp:42", "page.html").forEach { url ->
            val taps = tapLinkTo(url)
            assertEquals(listOf(url), taps.opened)
            assertEquals(0, taps.onParent, url)
        }
    }

    @Test
    fun `a handler that throws does not crash`() {
        assertEquals(1, tapLinkTo("https://example.com") { throw IllegalStateException("no app") }.opened.size)
    }
}
