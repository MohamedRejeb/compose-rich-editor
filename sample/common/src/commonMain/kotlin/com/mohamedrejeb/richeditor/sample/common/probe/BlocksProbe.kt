package com.mohamedrejeb.richeditor.sample.common.probe

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.EmbeddedBlocks
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.ui.BasicRichTextEditor

/**
 * Test page, never merged. [args] looks like "rtl=1&font=2&lang=ar&scroll=page&count=20&auto=1".
 * It prints lines that start with PROBE: where each reserved line is and where its composable is.
 * [font] is the family of the text, for a target whose default font has no Arabic letters.
 */
@OptIn(ExperimentalRichTextApi::class)
@Composable
fun BlocksProbe(args: String, font: FontFamily = FontFamily.Default, log: (String) -> Unit = ::println) {
    val options = remember(args) {
        args.removePrefix("#").split("&").filter { "=" in it }.associate { it.substringBefore("=") to it.substringAfter("=") }
    }
    val rtl = options["rtl"] == "1"
    val density = LocalDensity.current
    val fontScale = options["font"]?.toFloat()
    CompositionLocalProvider(
        LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
        LocalDensity provides if (fontScale == null) density else Density(density.density, fontScale),
    ) {
        MaterialTheme {
            Column(Modifier.fillMaxSize().background(Color.White).safeDrawingPadding().imePadding().padding(16.dp)) {
                ProbeEditor(
                    arabic = options["lang"] == "ar",
                    page = options["scroll"] == "page",
                    count = options["count"]?.toInt() ?: 1,
                    auto = options["auto"] == "1",
                    full = options["full"] == "1",
                    font = font,
                    log = log,
                )
            }
        }
    }
}

private fun document(arabic: Boolean, count: Int): String = buildString {
    val above = if (arabic) "هذا هو السطر الأول" else "The first line above"
    val between = if (arabic) "نص بين الكتل" else "Text between the blocks"
    val below = if (arabic) "نص بعد الكتلة" else "Text below the box"
    val end = if (arabic) "السطر الأخير" else "The last line"
    repeat(count) { n ->
        append("$above $n\n\n```box\n${100 + n}\n```\n\n$between\n\n")
        append("| a | b |\n|---|---|\n| one | two |\n| three | four |\n\n")
        append("$below\n\n---\n\n- [ ] task one\n- [x] task two\n\n```field\n60\n```\n\n")
    }
    append("> quoted\n>\n> ```box\n> 51\n> ```\n\n- item\n\n  ```box\n  52\n  ```\n\n")
    append(end)
}

@OptIn(ExperimentalRichTextApi::class)
@Composable
private fun ProbeEditor(arabic: Boolean, page: Boolean, count: Int, auto: Boolean, full: Boolean, font: FontFamily, log: (String) -> Unit) {
    val density = LocalDensity.current
    val state = remember {
        RichTextState().apply {
            config.embeddedBlocks = EmbeddedBlocks(tables = true, codeLanguages = setOf("box", "field"))
            setMarkdown(document(arabic, count))
        }
    }
    val blocks = remember { mutableStateMapOf<String, Rect>() }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    val pageScroll = rememberScrollState()

    LaunchedEffect(state) {
        snapshotFlow { listOf(state.selection, state.annotatedString.text, blocks.toMap(), layout, origin, state.scrollState.value) }
            .collect {
                val result = layout ?: return@collect
                val text = state.annotatedString.text
                if (result.layoutInput.text.length != text.length) return@collect
                val d = density.density
                val caret = result.getCursorRect(state.selection.end)
                val lines = text.indices.filter { text[it] == '\uFFFC' }.joinToString { at ->
                    val line = result.getLineForOffset(at)
                    val top = (result.getLineTop(line) - state.scrollState.value + origin.y) / d
                    val height = (result.getLineBottom(line) - result.getLineTop(line)) / d
                    val before = result.getCursorRect(at).left / d
                    val after = result.getCursorRect(at + 1).left / d
                    "[line=$line y=${r(top)} h=${r(height)} caretBefore=${r(before)} caretAfter=${r(after)}]"
                }
                val shown = blocks.entries.sortedBy { it.value.top }.joinToString {
                    val b = it.value
                    "${it.key}(x=${r((b.left - origin.x) / d)} y=${r(b.top / d)} w=${r(b.width / d)} h=${r(b.height / d)})"
                }
                log(
                    "PROBE sel=${state.selection.start}..${state.selection.end} len=${text.length} blocks=${text.count { it == '\uFFFC' }}" +
                        " width=${r(result.size.width / d)} caret=(${r((caret.left + origin.x) / d)},${r((caret.top + origin.y - state.scrollState.value) / d)},h=${r(caret.height / d)})" +
                        " scroll=${state.scrollState.value} lines=$lines shown=$shown"
                )
            }
    }
    if (auto) LaunchedEffect(state) { measureScroll(state, log) }

    Box(if (page) Modifier.fillMaxSize().verticalScroll(pageScroll) else Modifier.fillMaxSize()) {
        BasicRichTextEditor(
            state = state,
            blocks = {
                codeBlock("box") { block, _ ->
                    var taps by remember { mutableIntStateOf(0) }
                    Box(
                        (if (full) Modifier.fillMaxWidth() else Modifier.width(240.dp)).height(block.code.trim().toInt().dp)
                            .onGloballyPositioned { blocks["box${block.code.trim()}"] = Rect(it.positionInRoot(), androidx.compose.ui.geometry.Size(it.size.width.toFloat(), it.size.height.toFloat())) }
                            .background(Color(0xCCFFCC80)).border(1.dp, Color.Red)
                            .clickable { taps++; log("PROBE tap $taps") }
                            .semantics { contentDescription = "Box block" },
                    ) { BasicText("Box, taps $taps", style = TextStyle(fontSize = 16.sp)) }
                }
                codeBlock("field") { _, _ ->
                    val inner = rememberTextFieldState("inner")
                    BasicTextField(
                        inner,
                        Modifier.width(200.dp).border(1.dp, Color.Blue).padding(8.dp)
                            .semantics { contentDescription = "Field in a block" },
                        textStyle = TextStyle(fontSize = 16.sp),
                    )
                    LaunchedEffect(inner) { snapshotFlow { inner.text.toString() }.collect { log("PROBE inner=$it") } }
                }
            },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Document" },
            textStyle = TextStyle(fontSize = 16.sp, fontFamily = font),
            onTextLayout = { layout = it },
            decorationBox = { field ->
                Box(Modifier.onGloballyPositioned { origin = it.positionInRoot() }, propagateMinConstraints = true) { field() }
            },
        )
    }
}

/** Scrolls down at a steady speed and prints how long the frames were. */
private suspend fun measureScroll(state: RichTextState, log: (String) -> Unit) {
    repeat(60) { withFrameNanos { } }
    val frames = mutableListOf<Long>()
    var last = withFrameNanos { it }
    repeat(300) {
        state.scrollState.scrollTo(it * 24 % (state.scrollState.maxValue + 1))
        val now = withFrameNanos { it }
        frames += (now - last) / 1000
        last = now
    }
    val sorted = frames.sorted()
    log("PROBE frames median=${sorted[150]}us p95=${sorted[285]}us max=${sorted.last()}us over20ms=${sorted.count { it > 20_000 }}")
}

private fun r(value: Float): String = ((value * 10).toInt() / 10f).toString()
