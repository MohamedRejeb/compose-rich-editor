package com.mohamedrejeb.richeditor.sample.common.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.isSpecified
import com.hrm.diagram.core.draw.Color
import com.hrm.diagram.core.theme.DiagramTheme
import com.hrm.diagram.render.compose.DiagramView
import com.hrm.latex.renderer.Latex
import com.hrm.latex.renderer.model.LatexConfig
import com.hrm.latex.renderer.model.LatexTheme

/**
 * The library has no formula renderer, so an app brings one. This is [Latex](https://github.com/huarangmeng/latex), drawn in
 * the size and color of the text around it.
 */
@Composable
internal fun Formula(latex: String, textStyle: TextStyle, modifier: Modifier = Modifier) {
    val fontSize = if (textStyle.fontSize.isSpecified) textStyle.fontSize else MaterialTheme.typography.bodyLarge.fontSize
    Latex(
        latex = latex,
        config = LatexConfig(
            fontSize = fontSize,
            theme = LatexTheme.light(color = textStyle.color.takeOrElse { LocalContentColor.current }),
        ),
        // A screen reader reads the source. A drawing alone would be silent.
        modifier = modifier.semantics { contentDescription = latex },
    )
}

/** A Mermaid diagram, drawn with [Diagram](https://github.com/huarangmeng/diagram). */
@Composable
internal fun MermaidDiagram(source: String, modifier: Modifier = Modifier) {
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    // Without a color of its own the diagram is drawn on the background of the text.
    val theme = remember(isDark) {
        val base = if (isDark) DiagramTheme.Dark else DiagramTheme.Default
        base.copy(graphColors = base.graphColors.copy(background = Color(0)))
    }
    DiagramView(
        source = source,
        theme = theme,
        modifier = modifier.fillMaxWidth().semantics { contentDescription = "Diagram: $source" },
    )
}
