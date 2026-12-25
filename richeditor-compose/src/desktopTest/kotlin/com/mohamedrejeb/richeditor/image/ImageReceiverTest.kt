package com.mohamedrejeb.richeditor.image

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SkikoComposeUiTest
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.text.TextRange
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichSpanStyle
import com.mohamedrejeb.richeditor.model.RichTextFeature
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.ui.BasicRichTextEditor
import com.mohamedrejeb.richeditor.ui.material3.OutlinedRichTextEditor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.CompletableDeferred

/** What the platform input does with an image, without the platform part. */
@OptIn(ExperimentalTestApi::class, ExperimentalMaterial3Api::class, ExperimentalRichTextApi::class)
class ImageReceiverTest {

    private val content = object : ReceivedImageContent {
        override suspend fun readBytes(): ByteArray = byteArrayOf(1)
    }

    private fun received(type: String = "image/png") = ReceivedImage(type, content)

    private var upload = CompletableDeferred<String?>()
    private val receiver = ImageReceiver { upload.await()?.let { url -> RichSpanStyle.Image(model = url) } }

    private fun SkikoComposeUiTest.receive(vararg images: ReceivedImage) {
        runOnIdle { receiver.receive(assertNotNull(receiver.findTarget()), images.toList()) }
        waitForIdle()
    }

    private fun SkikoComposeUiTest.finishUpload(url: String? = "a.png") {
        runOnIdle { upload.complete(url) }
        waitForIdle()
    }

    private fun SkikoComposeUiTest.setEditor(state: RichTextState, maxLength: Int = Int.MAX_VALUE) {
        setContent {
            BasicRichTextEditor(state, Modifier.testTag("editor").imageReceiver(receiver), maxLength = maxLength)
        }
        onNodeWithTag("editor").requestFocus()
        waitForIdle()
    }

    @Test
    fun theImageReplacesTheSelection() = runSkikoComposeUiTest {
        val state = RichTextState().setText("one two three")
        setEditor(state)
        runOnIdle { state.selection = TextRange(4, 7) }
        receive(received())
        assertEquals("one two three", state.toMarkdown())
        finishUpload()
        assertEquals("one ![](a.png) three", state.toMarkdown())
        assertEquals(TextRange(5), state.selection)
        runOnIdle { state.history.undo() }
        assertEquals("one two three", state.toMarkdown())
    }

    @Test
    fun typingGoesOnDuringTheUpload() = runSkikoComposeUiTest {
        val state = RichTextState().setText("one two")
        setEditor(state)
        runOnIdle { state.selection = TextRange(3) }
        receive(received())
        runOnIdle { state.selection = TextRange(0) }
        waitForIdle()
        onNodeWithTag("editor").performTextInput("zero ")
        finishUpload()
        assertEquals("zero one![](a.png) two", state.toMarkdown())
        onNodeWithTag("editor").performTextInput("and ")
        assertEquals("zero and one![](a.png) two", state.toMarkdown())
    }

    @Test
    fun aSelectionThatWasTypedOverIsNotRemoved() = runSkikoComposeUiTest {
        val state = RichTextState().setText("one two three")
        setEditor(state)
        runOnIdle { state.selection = TextRange(4, 7) }
        receive(received())
        onNodeWithTag("editor").performTextInput("2")
        finishUpload()
        assertEquals("one 2![](a.png) three", state.toMarkdown())
    }

    @Test
    fun aRejectedImageChangesNothing() = runSkikoComposeUiTest {
        val state = RichTextState().setText("one two")
        setEditor(state)
        runOnIdle { state.selection = TextRange(0, 3) }
        receive(received())
        finishUpload(url = null)
        assertEquals("one two", state.toMarkdown())
        assertFalse(state.history.canUndo)
    }

    @Test
    fun theImageIsNotPutIntoOtherContent() = runSkikoComposeUiTest {
        val state = RichTextState().setText("one")
        setEditor(state)
        receive(received())
        runOnIdle { state.setMarkdown("another note") }
        finishUpload()
        assertEquals("another note", state.toMarkdown())
    }

    @Test
    fun theLongestLengthIsKept() = runSkikoComposeUiTest {
        val state = RichTextState().setText("one")
        setEditor(state, maxLength = 4)
        receive(received(), received())
        finishUpload()
        assertEquals("one", state.toMarkdown())

        runOnIdle { state.setText("four") }
        assertNull(receiver.findTarget())
    }

    @Test
    fun anEditorThatCannotTakeImagesIsNoTarget() = runSkikoComposeUiTest {
        val state = RichTextState().setText("one")
        var enabled by mutableStateOf(true)
        var readOnly by mutableStateOf(false)
        setContent {
            OutlinedRichTextEditor(state, Modifier.imageReceiver(receiver), enabled = enabled, readOnly = readOnly)
        }
        fun hasTarget() = runOnIdle { receiver.findTarget() != null }
        assertEquals(true, hasTarget())
        readOnly = true
        assertEquals(false, hasTarget())
        readOnly = false
        enabled = false
        assertEquals(false, hasTarget())
        enabled = true
        runOnIdle { state.config.features = RichTextFeature.All - RichTextFeature.Image }
        assertEquals(false, hasTarget())
        runOnIdle {
            state.config.features = RichTextFeature.All
            state.setMarkdown("```\ncode\n```")
        }
        assertEquals(false, hasTarget())
    }

    @Test
    fun theFocusedOneOfSeveralEditorsIsTheTarget() = runSkikoComposeUiTest {
        val first = RichTextState().setText("first")
        val second = RichTextState().setText("second")
        setContent {
            Column(Modifier.imageReceiver(receiver)) {
                BasicRichTextEditor(first)
                BasicRichTextEditor(second, Modifier.testTag("second"))
            }
        }
        assertNull(runOnIdle { receiver.findTarget() })
        onNodeWithTag("second").requestFocus()
        receive(received())
        finishUpload()
        assertEquals("first", first.toMarkdown())
        assertEquals("second![](a.png)", second.toMarkdown())
    }

    @Test
    fun aNewCallbackIsUsedAfterRecomposition() = runSkikoComposeUiTest {
        val state = RichTextState()
        var url by mutableStateOf("old.png")
        var current: ImageReceiver? = null
        setContent {
            val address = url
            val receiver = ImageReceiver { RichSpanStyle.Image(model = address) }
            current = receiver
            BasicRichTextEditor(state, Modifier.imageReceiver(receiver))
        }
        waitForIdle()
        url = "new.png"
        waitForIdle()
        runOnIdle { current!!.receive(assertNotNull(current!!.findTarget()), listOf(received())) }
        waitForIdle()
        assertEquals("![](new.png)", state.toMarkdown())
    }
}
