package com.mohamedrejeb.richeditor.bench
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
internal object LayoutCostMain {
    @JvmStatic fun main(args: Array<String>) {
        val m = TextMeasurer(createFontFamilyResolver(), Density(2.75f), LayoutDirection.Ltr, cacheSize = 0)
        LayoutCost.run(m, listOf(5000, 5000, 5000), 15) {}
        LayoutCost.run(m, Sizes, 9, ::println)
    }
}
