@file:OptIn(ExperimentalRichTextApi::class)

package com.mohamedrejeb.richeditor.beyond

import androidx.compose.ui.text.TextRange
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextBlock
import com.mohamedrejeb.richeditor.document.RichTextDocument
import com.mohamedrejeb.richeditor.document.RichTextSpanMark
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.model.withRange

/**
 * A document as one line of characters, each with its marks, and a break at the end of each block that holds the
 * block's own attributes. Quill's Delta and Yjs' Y.Text have the same form, so what works on it works with them.
 */
internal data class Atom(val char: Char?, val marks: Set<RichTextSpanMark> = emptySet(), val block: RichTextBlock? = null) {
    fun sameContent(other: Atom) = char == other.char && (block == null) == (other.block == null)
}

internal fun RichTextDocument.toAtoms(): List<Atom> = blocks.flatMap { block ->
    block.text.mapIndexed { i, c ->
        Atom(c, block.spans.filter { i in it.range }.map { it.withRange(0..0) }.toSet())
    } + Atom(null, block = block.copy(text = "", spans = emptyList()))
}

internal fun List<Atom>.toDocument(): RichTextDocument {
    val blocks = mutableListOf<RichTextBlock>()
    var chars = mutableListOf<Atom>()
    for (atom in this) {
        if (atom.block == null) { chars += atom; continue }
        val spans = chars.flatMap { it.marks }.distinct().flatMap { mark ->
            buildList {
                var start = -1
                for (i in 0..chars.size) {
                    val has = i < chars.size && mark in chars[i].marks
                    if (has && start < 0) start = i
                    if (!has && start >= 0) { add(mark.withRange(start until i)); start = -1 }
                }
            }
        }
        blocks += atom.block.copy(text = chars.map { it.char!! }.joinToString(""), spans = spans)
        chars = mutableListOf()
    }
    return RichTextDocument(blocks.ifEmpty { listOf(RichTextBlock()) })
}

internal sealed interface Op {
    val length: Int
    data class Keep(override val length: Int) : Op
    /** One character whose marks or block attributes change. */
    data class Restyle(val add: Set<RichTextSpanMark>, val remove: Set<RichTextSpanMark>, val block: RichTextBlock?) : Op { override val length = 1 }
    data class Insert(val atoms: List<Atom>) : Op { override val length = atoms.size }
    data class Delete(override val length: Int) : Op
}
internal typealias Delta = List<Op>

internal fun diff(old: List<Atom>, new: List<Atom>): Delta {
    val max = minOf(old.size, new.size)
    var prefix = 0
    while (prefix < max && old[prefix].sameContent(new[prefix])) prefix++
    var suffix = 0
    while (suffix < max - prefix && old[old.lastIndex - suffix].sameContent(new[new.lastIndex - suffix])) suffix++
    fun kept(a: Atom, b: Atom): Op = if (a == b) Op.Keep(1) else Op.Restyle(b.marks - a.marks, a.marks - b.marks, b.block.takeIf { it != a.block })
    return buildList {
        for (i in 0 until prefix) add(kept(old[i], new[i]))
        if (new.size - prefix - suffix > 0) add(Op.Insert(new.subList(prefix, new.size - suffix)))
        if (old.size - prefix - suffix > 0) add(Op.Delete(old.size - prefix - suffix))
        for (i in suffix downTo 1) add(kept(old[old.size - i], new[new.size - i]))
    }.compact()
}

internal fun Delta.compact(): Delta = buildList {
    for (op in this@compact) {
        if (op !is Op.Restyle && op.length == 0) continue
        val last = lastOrNull()
        when {
            op is Op.Keep && last is Op.Keep -> set(lastIndex, Op.Keep(last.length + op.length))
            op is Op.Delete && last is Op.Delete -> set(lastIndex, Op.Delete(last.length + op.length))
            op is Op.Insert && last is Op.Insert -> set(lastIndex, Op.Insert(last.atoms + op.atoms))
            else -> add(op)
        }
    }
    while (lastOrNull() is Op.Keep) removeLast()
}

private fun Atom.restyled(op: Op.Restyle) = Atom(char, marks - op.remove + op.add, if (block != null) op.block ?: block else null)

internal fun List<Atom>.apply(delta: Delta): List<Atom> {
    var at = 0
    val out = mutableListOf<Atom>()
    for (op in delta) when (op) {
        is Op.Keep -> { out += subList(at, at + op.length); at += op.length }
        is Op.Restyle -> { out += this[at].restyled(op); at++ }
        is Op.Insert -> out += op.atoms
        is Op.Delete -> at += op.length
    }
    out += subList(at, size)
    return out
}

internal fun List<Atom>.invert(delta: Delta): Delta {
    var at = 0
    return buildList {
        for (op in delta) when (op) {
            is Op.Keep -> { add(op); at += op.length }
            is Op.Restyle -> {
                val old = this@invert[at++]
                add(Op.Restyle(op.remove.intersect(old.marks), op.add - old.marks, op.block?.let { old.block }))
            }
            is Op.Insert -> add(Op.Delete(op.length))
            is Op.Delete -> { add(Op.Insert(this@invert.subList(at, at + op.length))); at += op.length }
        }
    }.compact()
}

/** [this] as it has to be after [other] was applied. [first] says whose insert is in front at the same place. */
internal fun Delta.after(other: Delta, first: Boolean): Delta {
    val a = ArrayDeque(this); val b = ArrayDeque(other)
    fun ArrayDeque<Op>.take(n: Int): Op {
        val op = removeFirst()
        if (op.length == n) return op
        addFirst(if (op is Op.Keep) Op.Keep(op.length - n) else Op.Delete(op.length - n))
        return if (op is Op.Keep) Op.Keep(n) else Op.Delete(n)
    }
    return buildList {
        while (a.isNotEmpty()) {
            if (a.first() is Op.Insert && (first || b.firstOrNull() !is Op.Insert)) { add(a.removeFirst()); continue }
            if (b.firstOrNull() is Op.Insert) { add(Op.Keep(b.removeFirst().length)); continue }
            val n = minOf(a.first().length, b.firstOrNull()?.length ?: Int.MAX_VALUE)
            val mine = a.take(n)
            val theirs = if (b.isEmpty()) Op.Keep(n) else b.take(n)
            when {
                theirs is Op.Delete -> Unit
                mine is Op.Restyle && theirs is Op.Restyle && !first ->
                    // The later writer of the same attribute loses, so both sides end the same.
                    add(Op.Restyle(mine.add - theirs.remove, mine.remove - theirs.add, mine.block.takeIf { theirs.block == null }))
                else -> add(mine)
            }
        }
    }.compact()
}

internal fun Delta.map(position: Int, stays: Boolean = true): Int {
    var at = 0; var out = position
    for (op in this) {
        if (at > position) break
        when (op) {
            is Op.Keep, is Op.Restyle -> at += op.length
            is Op.Insert -> if (at < position || !stays) out += op.length
            is Op.Delete -> { out -= minOf(op.length, (position - at).coerceAtLeast(0)); at += op.length }
        }
    }
    return out
}

/** Puts all changes in one order. A real one is about as long, plus the network. */
internal class Server(start: RichTextDocument) {
    var atoms = start.toAtoms()
    val log = mutableListOf<Pair<Int, Delta>>()
    fun receive(client: Int, delta: Delta) { atoms = atoms.apply(delta); log += client to delta }
}

internal class Client(val id: Int, private val server: Server, start: RichTextDocument) {
    val state = RichTextState().setRichTextDocument(start)
    private var known = state.toRichTextDocument().toAtoms()
    private var revision = 0
    private val pending = mutableListOf<Delta>()
    private val undo = mutableListOf<Delta>()
    var normalised = 0
    var unexplained = 0

    /** What a change event of the library would give for free: here it is found by comparing whole documents. */
    fun localEdit(edit: RichTextState.() -> Unit) {
        state.edit()
        val now = state.toRichTextDocument().toAtoms()
        val delta = diff(known, now)
        if (delta.isEmpty()) return
        undo += known.invert(delta)
        known = now
        pending += delta
    }

    fun send() {
        while (pending.isNotEmpty()) {
            receive()
            server.receive(id, pending.removeFirst())
            revision++
        }
    }

    fun receive() {
        while (revision < server.log.size) {
            val (_, remote) = server.log[revision++]
            var incoming = remote
            for (i in pending.indices) {
                val mine = pending[i]
                pending[i] = mine.after(incoming, first = false)
                incoming = incoming.after(mine, first = true)
            }
            // The last undo step is for the text as it is now, the one before it for the text after that step, and so on.
            var past = incoming
            for (i in undo.indices.reversed()) {
                val step = undo[i]
                undo[i] = step.after(past, first = false)
                past = past.after(step, first = true)
            }
            show(incoming)
        }
    }

    private fun show(delta: Delta) {
        val anchor = delta.map(state.selection.start.toAtomOffset())
        known = known.apply(delta)
        val wanted = known.toDocument()
        state.setRichTextDocument(wanted)
        state.selection = TextRange(anchor.toTextOffset())
        // Two known differences: a heading is bold by itself, so the editor leaves out a bold mark in one, and it lists marks by
        // where they start. Nothing else may differ.
        fun RichTextDocument.comparable() = blocks.map { b -> b.copy(spans = b.spans.filter { b.headingLevel == 0 || it !is RichTextSpanMark.Bold }.sortedBy { it.toString() }) }
        val shown = state.toRichTextDocument()
        if (shown != wanted) {
            normalised++
            if (shown.comparable() != wanted.comparable()) unexplained++
        }
    }

    fun undoOwn() {
        val delta = undo.removeLastOrNull() ?: return
        show(delta)
        pending += delta
    }

    private fun starts() = state.richParagraphList.map { it.type.startRichSpan.textRange.max }
    fun Int.toAtomOffset(): Int {
        val starts = starts()
        val index = starts.indexOfLast { it <= this }.coerceAtLeast(0)
        val before = state.toRichTextDocument().blocks.take(index).sumOf { it.text.length + 1 }
        return before + (this - starts[index]).coerceAtLeast(0)
    }
    fun Int.toTextOffset(): Int {
        var left = this
        state.toRichTextDocument().blocks.forEachIndexed { i, block ->
            if (left <= block.text.length) return starts()[i] + left
            left -= block.text.length + 1
        }
        return state.annotatedString.length
    }
}
