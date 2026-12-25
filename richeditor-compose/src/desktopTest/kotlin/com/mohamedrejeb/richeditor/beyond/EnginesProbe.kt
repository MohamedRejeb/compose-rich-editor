@file:OptIn(ExperimentalRichTextApi::class, ExperimentalTestApi::class)

package com.mohamedrejeb.richeditor.beyond

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.*
import com.hrm.diagram.render.compose.DiagramView
import com.hrm.latex.renderer.Latex
import com.hrm.latex.renderer.model.LatexConfig
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.*
import com.mohamedrejeb.richeditor.ui.*
import kotlin.test.Test
import kotlin.time.measureTime

class EnginesProbe {
    private val markdown = """
        # Roots of a quadratic

        The solution of ${'$'}ax^2 + bx + c = 0${'$'} needs ${'$'}a \neq 0${'$'}:

        ${'$'}${'$'}
        x = \frac{-b \pm \sqrt{b^2 - 4ac}}{2a}
        ${'$'}${'$'}

        | Case | Roots |
        | --- | --- |
        | ${'$'}b^2 > 4ac${'$'} | two |

        ```mermaid
        flowchart LR
          A[Read a, b, c] --> B{Discriminant}
          B -->|positive| C[Two roots]
          B -->|zero| D[One root]
          B -->|negative| E[None]
        ```

        Text below.
    """.trimIndent()

    private fun DesktopComposeUiTest.save(name: String) =
        captureToImage().let { javax.imageio.ImageIO.write(it.toAwtImage(), "png", java.io.File("/tmp/shots/$name.png").apply { parentFile.mkdirs() }) }

    @Test fun viewer() = runDesktopComposeUiTest(width = 1100, height = 1500) {
        mainClock.autoAdvance = true
        setContent {
            CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides Density(2f)) {
                Box(Modifier.fillMaxSize().background(Color.White).padding(16.dp)) {
                    BasicRichTextViewer(markdown = markdown) {
                        math { Latex(it.latex, config = LatexConfig(fontSize = 20.sp)) }
                        inlineMath { Latex(it.latex, config = LatexConfig(fontSize = 16.sp)) }
                        codeBlock("mermaid") { DiagramView(source = it.code, modifier = Modifier.fillMaxWidth().height(180.dp)) }
                    }
                }
            }
        }
        repeat(20) { waitForIdle(); Thread.sleep(50) }
        save("engines-viewer")
    }

    @Test fun editor() = runDesktopComposeUiTest(width = 1100, height = 1500) {
        val state = RichTextState().apply { config.embeddedBlocks = EmbeddedBlocks(tables = true, math = true, codeLanguages = setOf("mermaid")); setMarkdown(markdown) }
        setContent {
            CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides Density(2f)) {
                Box(Modifier.fillMaxSize().background(Color.White).padding(16.dp)) {
                    BasicRichTextEditor(state, blocks = {
                        math { formula, _ -> Latex(formula.latex, config = LatexConfig(fontSize = 20.sp)) }
                        codeBlock("mermaid") { block, _ -> DiagramView(source = block.code, modifier = Modifier.fillMaxWidth().height(180.dp)) }
                    }, modifier = Modifier.testTag("e"))
                }
            }
        }
        repeat(20) { waitForIdle(); Thread.sleep(50) }
        save("engines-editor")
    }

    @Test fun streamed() = runDesktopComposeUiTest(width = 800, height = 1500) {
        var length by mutableStateOf(0)
        setContent {
            BasicRichTextViewer(markdown = markdown.take(length), isStreaming = length < markdown.length) {
                math { Latex(it.latex) }
                inlineMath { Latex(it.latex) }
                codeBlock("mermaid") { DiagramView(source = it.code, modifier = Modifier.fillMaxWidth().height(180.dp)) }
            }
        }
        var failed = 0
        val times = (0..markdown.length).map { at -> measureTime { try { length = at; waitForIdle() } catch (e: Exception) { failed++; if (failed < 3) println("ENGINE prefix $at: $e") } } }.sorted()
        println("ENGINE every prefix of the answer: ${times.size} prefixes, $failed failed, median ${times[times.size / 2]}, worst ${times.last()}")
    }
}
