package com.mohamedrejeb.richeditor.ui

import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichTextStreamState
import com.mohamedrejeb.richeditor.ui.material3.RichTextViewer
import kotlinx.coroutines.runBlocking
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class, ExperimentalRichTextApi::class)
class RichTextViewerStreamTest {

    @Test
    fun `a growing text is shown and only its end is composed again`() = runDesktopComposeUiTest {
        var markdown by mutableStateOf("# Title\n\nFirst")
        var isStreaming by mutableStateOf(true)
        // Not a var: Compose makes a lambda that captures one anew each time.
        val headings = AtomicInteger()
        setContent {
            BasicRichTextViewer(markdown = markdown, isStreaming = isStreaming) {
                heading {
                    SideEffect { headings.incrementAndGet() }
                    DefaultContent()
                }
            }
        }
        onNodeWithText("First").assertExists()

        for (chunk in listOf(" **par", "t**", "\n\nSecond", " part")) {
            markdown += chunk
            waitForIdle()
        }
        waitUntil { onAllNodesWithText("Second part").fetchSemanticsNodes().size == 1 }
        onNodeWithText("First part").assertExists()
        assertEquals(1, headings.get())

        markdown += " **"
        waitForIdle()
        onNodeWithText("Second part").assertExists()
        isStreaming = false
        waitUntil { onAllNodesWithText("Second part **").fetchSemanticsNodes().size == 1 }

        markdown = "Another"
        waitUntil { onAllNodesWithText("Another").fetchSemanticsNodes().size == 1 }
        onAllNodesWithText("First part").assertCountEquals(0)
    }

    @Test
    fun `an open code block says so and an open formula is shown as its source`() = runDesktopComposeUiTest {
        val state = RichTextStreamState()
        setContent {
            RichTextViewer(state = state) {
                codeBlock("mermaid") { block -> if (block.isComplete) BasicText("Diagram of ${block.code}") else DefaultContent() }
                math { formula -> BasicText("Formula ${formula.latex}") }
            }
        }

        runBlocking { state.append("```mermaid\na --> b") }
        waitForIdle()
        onNodeWithText("a --> b").assertExists()

        runBlocking { state.append("\n```\n\n$$\n\\frac{a") }
        waitForIdle()
        onNodeWithText("Diagram of a --> b").assertExists()
        onNodeWithText("\\frac{a").assertExists()

        runBlocking { state.append("}{b}\n$$") }
        waitForIdle()
        onNodeWithText("Formula \\frac{a}{b}").assertExists()
    }

    @Test
    fun `a text that is not streaming is shown as it is`() = runDesktopComposeUiTest {
        setContent { RichTextViewer(markdown = "Some **text") }

        onNodeWithText("Some **text").assertExists()
    }
}
