package com.mohamedrejeb.richeditor.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runDesktopComposeUiTest
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichTextFeature
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.model.rememberRichTextState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotSame

/** The saver keeps the content only, so settings need a block that also runs on a restored state. */
@OptIn(ExperimentalTestApi::class, ExperimentalRichTextApi::class)
class RememberStateConfigTest {

    @Test
    fun `config runs before the content and again after a restore`() = runDesktopComposeUiTest {
        val (first, restored) = restore(
            remember = {
                rememberRichTextState(
                    historyLimit = 7,
                    coalesceWindowMs = 900L,
                    config = {
                        autoLinkEnabled = false
                        features = setOf(RichTextFeature.Bold)
                    },
                ) { setHtml("<p><b>a</b><i>b</i></p>") }
            },
            edit = { it.setHtml("<p>changed <i>text</i></p>") },
        )

        assertEquals("<p>changed text</p>", first.toHtml())
        assertEquals("<p>changed text</p>", restored.toHtml())
        assertFalse(restored.config.autoLinkEnabled)
        assertEquals(setOf<RichTextFeature>(RichTextFeature.Bold), restored.config.features)
        assertEquals(7, restored.history.limit)
        assertEquals(900L, restored.history.coalesceWindowMs)
        assertFalse(restored.history.canUndo)
    }

    @Test
    fun `a restore does not filter content that is in the state already`() = runDesktopComposeUiTest {
        val html = "<p>an <i>old</i> text</p>"
        val (_, restored) = restore(
            remember = { rememberRichTextState(config = {}) { setHtml(html) } },
            edit = { it.config.features = emptySet() },
        )
        assertEquals(html, restored.toHtml())

        val (_, limited) = restore(
            remember = {
                rememberRichTextState(config = { features = emptySet() }) {
                    config.features = RichTextFeature.All
                    setHtml(html)
                    config.features = emptySet()
                }
            },
            edit = {},
        )
        assertEquals(html, limited.toHtml())
        assertEquals(emptySet(), limited.config.features)
    }

    @Test
    fun `the coalesce window survives a restore without a config block`() = runDesktopComposeUiTest {
        val (_, restored) = restore(remember = { rememberRichTextState(coalesceWindowMs = 900L) }, edit = {})
        assertEquals(900L, restored.history.coalesceWindowMs)
    }

    /** The state before and after a restore, such as the one of a rotation on Android. */
    private fun ComposeUiTest.restore(
        remember: @Composable () -> RichTextState,
        edit: (RichTextState) -> Unit,
    ): Pair<RichTextState, RichTextState> {
        lateinit var state: RichTextState
        var registry = SaveableStateRegistry(null) { true }
        var isShown by mutableStateOf(true)
        setContentOnce {
            if (isShown) CompositionLocalProvider(LocalSaveableStateRegistry provides registry) { state = remember() }
        }
        waitForIdle()
        val first = state
        edit(first)
        waitForIdle()
        registry = SaveableStateRegistry(registry.performSave()) { true }
        isShown = false
        waitForIdle()
        isShown = true
        waitForIdle()
        assertNotSame(first, state)
        return first to state
    }

    private var content: @Composable () -> Unit by mutableStateOf({})
    private var hasContent = false

    private fun ComposeUiTest.setContentOnce(block: @Composable () -> Unit) {
        content = block
        if (!hasContent) setContent { content() }
        hasContent = true
    }
}
