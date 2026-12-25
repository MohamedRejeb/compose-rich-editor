package com.mohamedrejeb.richeditor.bench

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import kotlin.time.measureTime

/** Only Compose: one text with many paragraphs, against the same paragraphs measured one by one. */
fun main() {
    val measurer = TextMeasurer(createFontFamilyResolver(), Density(1f), LayoutDirection.Ltr, cacheSize = 0)
    val constraints = Constraints(maxWidth = 1000)
    fun AnnotatedString.Builder.paragraph(index: Int) = withStyle(ParagraphStyle()) {
        repeat(4) { withStyle(SpanStyle(color = Color.Red)) { append("word$index ") } }
    }
    fun best(block: () -> Unit) = (1..12).minOf { measureTime(block) }

    for (count in listOf(500, 1000, 2000, 4000)) {
        val whole = buildAnnotatedString { repeat(count) { paragraph(it) } }
        val single = List(count) { buildAnnotatedString { paragraph(it) } }
        println(
            "$count paragraphs: one text ${best { measurer.measure(whole, constraints = constraints) }}, " +
                "one by one ${best { single.forEach { measurer.measure(it, constraints = constraints) } }}"
        )
    }
}
