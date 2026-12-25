@file:OptIn(ExperimentalTestApi::class)

package com.mohamedrejeb.richeditor.beyond

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.ui.BasicRichTextEditor
import kotlin.test.Test

/** A rich text editor alone, in a row as high as its content: does the screen come to rest? */
class IntrinsicHeightProbe {
    private fun settles(name: String, focus: Boolean, box: Modifier, field: (@Composable (Modifier, () -> Unit) -> Unit)? = null) {
        val worker = Thread.currentThread()
        val watch = java.util.Timer(true).apply { schedule(object : java.util.TimerTask() { override fun run() = worker.interrupt() }, 6_000) }
        var layouts = 0
        val result = runCatching {
            runDesktopComposeUiTest(width = 500, height = 500) {
                setContent {
                    val state = remember { RichTextState().setText("abc") }
                    Row(box) { if (field != null) field(Modifier.width(200.dp).testTag("in")) { layouts++ } else BasicRichTextEditor(state, Modifier.width(200.dp).testTag("in"), onTextLayout = { layouts++ }) }
                }
                waitForIdle()
                if (focus) { onNodeWithTag("in").performMouseInput { click() }; waitForIdle() }
            }
        }
        watch.cancel(); Thread.interrupted()
        println("ALONE $name, focus $focus: ${if (result.isSuccess) "comes to rest" else "NEVER RESTS ${result.exceptionOrNull()!!::class.simpleName}"}, $layouts layouts")
    }

    @Test fun alone() {
        val box = Modifier.height(IntrinsicSize.Min)
        settles("Compose's own field, layout read", false, box) { m, laidOut -> val s = remember { TextFieldState("abc") }; BasicTextField(s, m, onTextLayout = { it(); laidOut() }) }
        settles("Compose's own field, layout read unobserved", false, box) { m, laidOut -> val s = remember { TextFieldState("abc") }; BasicTextField(s, m, onTextLayout = { r -> Snapshot.withoutReadObservation { r() }; laidOut() }) }
        for (focus in listOf(false, true)) { settles("plain row", focus, Modifier); settles("intrinsic height", focus, Modifier.height(IntrinsicSize.Min)) }
    }
}
