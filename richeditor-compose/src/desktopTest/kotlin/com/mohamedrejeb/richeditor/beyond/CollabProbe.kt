@file:OptIn(ExperimentalRichTextApi::class)

package com.mohamedrejeb.richeditor.beyond

import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextDocument
import com.mohamedrejeb.richeditor.document.fromMarkdown
import com.mohamedrejeb.richeditor.model.HeadingStyle
import com.mohamedrejeb.richeditor.model.RichTextState
import kotlin.random.Random
import kotlin.test.Test
import kotlin.time.measureTime

class CollabProbe {
    private val start = RichTextDocument.fromMarkdown("# Title\n\nHello **bold** world\n\n- one\n- two\n\nlast line")

    @Test fun `what an app can do today`() {
        val state = RichTextState().setText("Hello world")
        state.addTextAtIndex(5, " there")
        // Someone else's text arrives through the only calls that change a part of the text.
        state.addTextAtIndex(0, "REMOTE ")
        state.history.undo()
        println("undo after a remote insert: '${state.annotatedString.text}'")
        state.addTextAtIndex(0, "mine ")
        state.selection = TextRange(3)
        state.setRichTextDocument(state.toRichTextDocument())
        println("after setRichTextDocument: canUndo=${state.history.canUndo} caret=${state.selection}")
    }

    @Test fun `two people type and one undoes`() {
        val server = Server(start); val a = Client(1, server, start); val b = Client(2, server, start)
        a.localEdit { addTextAtIndex(5, " by A") }
        a.send(); b.receive()
        b.localEdit { addTextAtIndex(0, "B: ") }
        b.send(); a.receive()
        a.undoOwn(); a.send(); b.receive()
        println("own undo: a='${a.state.annotatedString.text}' same=${a.state.toRichTextDocument() == b.state.toRichTextDocument()}")
    }

    private fun RichTextState.randomEdit(random: Random, structure: Boolean) {
        val length = annotatedString.length
        val at = random.nextInt(length + 1)
        val to = (at + random.nextInt(1, 8)).coerceAtMost(length)
        when (random.nextInt(if (structure) 9 else 5)) {
            0, 1, 2 -> addTextAtIndex(at, listOf("x", "word ", "é", "12").random(random))
            3 -> if (at < to) removeTextRange(TextRange(at, to))
            4 -> if (at < to) { selection = TextRange(at, to); toggleSpanStyle(if (random.nextBoolean()) SpanStyle(fontWeight = FontWeight.Bold) else SpanStyle(fontStyle = FontStyle.Italic)) }
            5 -> { selection = TextRange(at); setHeadingStyle(HeadingStyle.fromLevel(random.nextInt(0, 4))) }
            6 -> { selection = TextRange(at); toggleUnorderedList() }
            7 -> addTextAtIndex(at, "\n")
            8 -> { selection = TextRange(at); toggleQuote() }
        }
    }

    private fun fuzz(structure: Boolean, runs: Int) {
        var different = 0; var crashed = 0; var normalised = 0; var shows = 0; var edits = 0; var unexplained = 0
        val examples = mutableListOf<String>()
        repeat(runs) { seed ->
            val random = Random(seed)
            val server = Server(start)
            val clients = List(3) { Client(it, server, start) }
            try {
                repeat(30) {
                    val client = clients.random(random)
                    when (random.nextInt(5)) {
                        0 -> client.send()
                        1 -> client.receive()
                        else -> { client.localEdit { randomEdit(random, structure) }; edits++ }
                    }
                }
                repeat(2) { clients.forEach { it.send() }; clients.forEach { it.receive() } }
                val documents = clients.map { it.state.toRichTextDocument() }
                if (documents.distinct().size > 1) { different++; if (examples.size < 2) examples += documents.distinct().joinToString("\n    ") { it.blocks.joinToString("|") { b -> "${b.type} ${b.text}" } } }
                normalised += clients.sumOf { it.normalised }; unexplained += clients.sumOf { it.unexplained }; shows += server.log.size * 2
            } catch (e: Exception) { crashed++; if (examples.size < 3) examples += "seed $seed $e ${e.stackTrace.take(6)}" }
        }
        println("fuzz structure=$structure: runs=$runs edits=$edits different=$different crashed=$crashed, editor changed the merged document $normalised of about $shows times, $unexplained of them not because of bold in a heading or the order of marks")
        examples.forEach { println("  $it") }
    }

    @Test fun `three people edit text and marks`() = fuzz(structure = false, runs = 300)
    @Test fun `three people edit text and structure`() = fuzz(structure = true, runs = 300)

    @Test fun `cost of finding and showing a change`() {
        for (paragraphs in listOf(20, 200, 1000)) {
            val document = RichTextDocument.fromMarkdown(List(paragraphs) { "Paragraph $it with **bold** and some more words to make it as long as usual, about a hundred." }.joinToString("\n\n"))
            val server = Server(document); val a = Client(1, server, document); val b = Client(2, server, document)
            repeat(5) { a.localEdit { addTextAtIndex(10, "x") }; a.send(); b.receive() }
            val plain = (1..10).map { measureTime { a.state.addTextAtIndex(10, "y") } }.sorted()[5]
            a.localEdit { }; a.send(); b.receive()
            val find = (1..10).map { val t = measureTime { a.localEdit { addTextAtIndex(10, "x") } }; t }.sorted()[5]
            val show = (1..10).map { a.localEdit { addTextAtIndex(10, "x") }; a.send(); measureTime { b.receive() } }.sorted()[5]
            println("$paragraphs paragraphs, ${document.blocks.sumOf { it.text.length }} chars: edit alone $plain, edit and find the change $find, show a remote change $show")
        }
    }
}
