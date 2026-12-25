package com.mohamedrejeb.richeditor.bench

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextDocument
import com.mohamedrejeb.richeditor.model.RichTextStreamState
import com.mohamedrejeb.richeditor.ui.BasicRichTextViewer
import com.mohamedrejeb.richeditor.ui.viewer.viewerEntries
import kotlinx.coroutines.runBlocking

/** What one more piece of a streamed answer costs, and opening a finished one. */
@OptIn(ExperimentalRichTextApi::class)
internal object ViewerBench {
    var viewer: @Composable (RichTextStreamState) -> Unit = { state ->
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) { BasicRichTextViewer(state) }
    }

    fun run(name: String, markdown: String, more: (Int) -> String, rounds: Int = 21, log: (String) -> Unit = ::println) {
        val state = RichTextStreamState()
        runBlocking { state.append(markdown) }
        val t0 = System.nanoTime()
        val b = Bench { viewer(state) }
        b.frame(); val open = System.nanoTime() - t0; b.settle()
        val read = mutableListOf<Long>(); val group = mutableListOf<Long>(); val show = mutableListOf<Long>()
        repeat(rounds) { i ->
            var s = System.nanoTime(); runBlocking { state.append(more(i)) }; read += System.nanoTime() - s
            s = System.nanoTime(); viewerEntries(state.document, true); group += System.nanoTime() - s
            s = System.nanoTime(); b.frame(); show += System.nanoTime() - s; b.settle()
        }
        log("VIEWER $name chars=${state.markdown.length} open=${ms(open)} piece: read=${ms(read.median())} (background) show=${ms(show.median())} p90=${ms(show.p90())} of that grouping=${ms(group.median())}")
        b.scene.close()
    }

    /** Each block as an item of a lazy list, instead of all of them in a column. */
    val lazy: @Composable (RichTextStreamState) -> Unit = { state ->
        val entries = viewerEntries(state.document, state.isStreaming)
        val context = androidx.compose.runtime.remember { com.mohamedrejeb.richeditor.ui.viewer.ViewerContext(androidx.compose.ui.text.TextStyle.Default, com.mohamedrejeb.richeditor.ui.RichTextStyle(), com.mohamedrejeb.richeditor.ui.RichTextViewerSlots()) }
        androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxSize()) {
            items(entries.size) { index -> com.mohamedrejeb.richeditor.ui.viewer.ViewerEntries(entries.subList(index, index + 1), context) }
        }
    }

    fun all(sizes: List<Int>, log: (String) -> Unit = ::println) = sizes.forEach { size ->
        run("mixed", benchMarkdown(size), { " word$it more" }, log = log)
        run("code", codeMarkdown(size), { "    val more$it = 1\n" }, log = log)
        run("table", tableMarkdown(size), { "| More $it | 1 | note |\n" }, log = log)
    }

    @JvmStatic fun main(args: Array<String>) {
        if (System.getProperty("lazy") != null) viewer = lazy
        repeat(2) { all(listOf(3000)) {} }
        System.getProperty("tableOnly")?.let { run("table", tableMarkdown(30000), { "| More $it | 1 | note |\n" }, rounds = it.toInt()); return }
        all(System.getProperty("sizes", "2000,10000,30000").split(",").map { it.toInt() })
    }
}
