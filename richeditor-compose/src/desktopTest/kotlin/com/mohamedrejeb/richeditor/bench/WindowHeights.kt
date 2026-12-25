package com.mohamedrejeb.richeditor.bench


/** Compares the heights measured ahead with those of the whole layout. */
internal object WindowHeights {
    @JvmStatic fun main(args: Array<String>) {
        for (size in listOf(30_000, 50_000)) {
            val md = benchMarkdown(size)
            val whole = WindowCheck.Editor(false, md); val part = WindowCheck.Editor(true, md)
            repeat(200) { whole.frame().close(); part.frame().close() }
            val real = whole.state.textLayoutOwner!!.layoutResult!!
            val ranges = whole.state.annotatedString.paragraphStyles
            var bad = 0; var sum = 0.0
            ranges.forEachIndexed { i, r ->
                if (r.start == r.end) return@forEachIndexed
                val top = real.getLineTop(real.getLineForOffset(r.start)); val line = real.getLineForOffset(r.end - 1); val bottom = if (line + 1 < real.lineCount) real.getLineTop(line + 1) else real.multiParagraph.height
                val mine = part.state.richParagraphList[i].laidOutHeight
                sum += mine
                if (kotlin.math.abs(mine - (bottom - top)) > 0.01f && bad++ < 8) println("  $i real ${bottom - top} mine $mine '${whole.state.annotatedString.text.substring(r.start, r.end).take(50)}'")
            }
            val owner = part.state.textLayoutOwner!!
            val shown = owner.layoutResult!!
            println("size $size: ${ranges.size} paragraphs, $bad wrong, real ${real.multiParagraph.height} sum $sum shown ${shown.multiParagraph.height}")
            owner.window!!.map.hidden.forEach { h ->
                val line = shown.getLineForOffset(owner.window!!.map.toLayout(h.min))
                val expected = ranges.indices.filter { ranges[it].start >= h.min && ranges[it].end <= h.max }.sumOf { part.state.richParagraphList[it].laidOutHeight.toDouble() }
                println("  hidden line ${shown.getLineBottom(line) - shown.getLineTop(line)} expected $expected em ${owner.window!!.emPx}")
            }
        }
    }
}
