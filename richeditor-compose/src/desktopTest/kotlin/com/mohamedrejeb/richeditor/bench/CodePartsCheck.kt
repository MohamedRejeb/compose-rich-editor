package com.mohamedrejeb.richeditor.bench
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.ui.BasicRichTextViewer
import com.mohamedrejeb.richeditor.ui.viewer.MaxLinesInOneText
import org.jetbrains.skia.Bitmap
@OptIn(ExperimentalRichTextApi::class)
internal object CodePartsCheck {
    @JvmStatic fun main(args: Array<String>) {
        listOf(TextStyle.Default, TextStyle(lineHeight = 26.sp)).forEach { style ->
            listOf(3900, 4100, 9000).forEach { size ->
                val shots = listOf(100_000, 1).map { most ->
                    MaxLinesInOneText = most
                    val scene = ImageComposeScene(1080, 14000, Density(2f)) { Column(Modifier.fillMaxWidth().background(Color.White)) { BasicRichTextViewer(codeMarkdown(size) + "```\n\nAfter", textStyle = style) } }
                    repeat(3) { scene.render(it * 16_000_000L).close() }
                    Bitmap.makeFromImage(scene.render(100_000_000L)).readPixels()!!
                }
                println("lineHeight=${style.lineHeight} chars=$size differing=${shots[0].indices.count { shots[0][it] != shots[1][it] }}")
            }
        }
    }
}
