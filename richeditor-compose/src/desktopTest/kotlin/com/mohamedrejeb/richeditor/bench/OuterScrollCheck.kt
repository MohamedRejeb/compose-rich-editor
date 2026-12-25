package com.mohamedrejeb.richeditor.bench

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.Density
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.LayoutWindow
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.ui.BasicRichTextEditor

/** An editor as tall as its text in a page that scrolls: does the window follow the page? */
@OptIn(ExperimentalRichTextApi::class)
internal object OuterScrollCheck {
    @JvmStatic fun main(args: Array<String>) {
        LayoutWindow.isEnabled = System.getProperty("window", "true").toBoolean()
        val state = RichTextState().setMarkdown(benchMarkdown(50_000))
        state.selection = TextRange.Zero
        lateinit var page: androidx.compose.foundation.ScrollState
        val scene = ImageComposeScene(1080, 2000, Density(2.75f)) {
            page = rememberScrollState()
            Column(Modifier.fillMaxSize().background(Color.White).verticalScroll(page)) {
                BasicRichTextEditor(state, Modifier.fillMaxWidth())
            }
        }
        var t = 0L
        fun settle() = run { repeat(8) { t += 16_000_000; scene.render(t).close() }; t += 16_000_000; scene.render(t) }
        for (at in listOf(0f, 0.1f, 0.5f)) {
            page.dispatchRawDelta(page.maxValue * at - page.value)
            val image = settle()
            val near = state.textLayoutOwner?.window?.near
            println("page at ${page.value} of ${page.maxValue}, editor viewport ${state.scrollState.viewportSize}, laid out paragraphs $near of ${state.richParagraphList.size}")
            val here = page.value
            page.dispatchRawDelta(300f); settle().close(); page.dispatchRawDelta(-300f); val back = settle()
            println("   300 down and back: page at ${page.value} (was $here), page height ${page.maxValue}, same picture ${back.encodeToData()!!.bytes.contentEquals(image.encodeToData()!!.bytes)}")
            java.io.File("/tmp/bench/outer-$at.png").writeBytes(image.encodeToData()!!.bytes)
        }
        val middle = state.annotatedString.text.indexOf("paragraph", state.annotatedString.length / 2)
        val times = (1..9).map { i ->
            state.selection = TextRange(middle + i); settle().close()
            val s = System.nanoTime(); state.addTextAfterSelection("x"); t += 16_000_000; scene.render(t).close()
            (System.nanoTime() - s).also { settle().close() }
        }
        println("a letter and its frame: ${ms(times.median())} ms")
    }
}
