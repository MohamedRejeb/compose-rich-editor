package com.mohamedrejeb.richeditor.sample.common.listsconfig

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.model.rememberRichTextState
import com.mohamedrejeb.richeditor.paragraph.type.ListPrefixAlignment
import com.mohamedrejeb.richeditor.paragraph.type.OrderedListStyleType
import com.mohamedrejeb.richeditor.paragraph.type.UnorderedListStyleType
import com.mohamedrejeb.richeditor.sample.common.components.RichTextStyleRow
import com.mohamedrejeb.richeditor.sample.common.components.SampleColumn
import com.mohamedrejeb.richeditor.sample.common.components.SampleEditor
import com.mohamedrejeb.richeditor.sample.common.components.SampleIntro
import com.mohamedrejeb.richeditor.sample.common.components.SamplePanel
import com.mohamedrejeb.richeditor.sample.common.components.SampleScaffold

private val OrderedStyles: List<Pair<String, OrderedListStyleType>> = listOf(
    "1, i, a" to OrderedListStyleType.Multiple(
        OrderedListStyleType.Decimal,
        OrderedListStyleType.LowerRoman,
        OrderedListStyleType.LowerAlpha,
    ),
    "1, 2, 3" to OrderedListStyleType.Decimal,
    "a, b, c" to OrderedListStyleType.LowerAlpha,
    "A, B, C" to OrderedListStyleType.UpperAlpha,
    "i, ii, iii" to OrderedListStyleType.LowerRoman,
    "I, II, III" to OrderedListStyleType.UpperRoman,
)

private val UnorderedStyles: List<Pair<String, UnorderedListStyleType>> = listOf(
    // The library default, because its square is not the same character on every platform.
    "Default" to RichTextState().config.unorderedListStyleType,
    "− ∙ ·" to UnorderedListStyleType.from("−", "∙", "·"),
    "▸ ▹ ›" to UnorderedListStyleType.from("▸", "▹", "›"),
    "★ ☆ ✦" to UnorderedListStyleType.from("★", "☆", "✦"),
)

private const val SeedHtml = """
<ol>
    <li>Plan</li>
    <li>Sketch</li>
    <li>Design</li>
    <li>Build</li>
    <li>Review</li>
    <li>Test</li>
    <li>Fix</li>
    <li>Document</li>
    <li>Ship</li>
    <li>Celebrate</li>
</ol>
<ul>
    <li>Fruit
        <ul>
            <li>Citrus
                <ul>
                    <li>Lemon</li>
                    <li>Orange</li>
                </ul>
            </li>
            <li>Berries</li>
        </ul>
    </li>
    <li>Vegetables</li>
</ul>
"""

@OptIn(ExperimentalLayoutApi::class, ExperimentalRichTextApi::class)
@Composable
fun ListsConfigSampleScreen(navigateBack: () -> Unit) {
    val state = rememberRichTextState()

    LaunchedEffect(Unit) {
        state.setHtml(SeedHtml)
    }

    var orderedIndent by remember { mutableFloatStateOf(state.config.orderedListIndent.toFloat()) }
    var unorderedIndent by remember { mutableFloatStateOf(state.config.unorderedListIndent.toFloat()) }
    var alignment by remember { mutableStateOf(state.config.listPrefixAlignment) }
    var orderedStyleIndex by remember { mutableIntStateOf(0) }
    var unorderedStyleIndex by remember { mutableIntStateOf(0) }

    SampleScaffold(
        title = "Lists",
        navigateBack = navigateBack,
    ) { paddingValues ->
        SampleColumn(paddingValues) {
            SampleIntro("Change the markers, the indent and the alignment. The editor updates as you go.")

            SamplePanel(title = null) {
                RichTextStyleRow(state = state)
                HorizontalDivider(Modifier.padding(vertical = 12.dp))
                SampleEditor(state)
            }

            SamplePanel(title = "Markers") {
                Label("Numbered lists")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OrderedStyles.forEachIndexed { index, (label, styleType) ->
                        FilterChip(
                            selected = orderedStyleIndex == index,
                            onClick = {
                                orderedStyleIndex = index
                                state.config.orderedListStyleType = styleType
                            },
                            label = { Text(label) },
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Label("Bulleted lists")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    UnorderedStyles.forEachIndexed { index, (label, styleType) ->
                        FilterChip(
                            selected = unorderedStyleIndex == index,
                            onClick = {
                                unorderedStyleIndex = index
                                state.config.unorderedListStyleType = styleType
                            },
                            label = { Text(label) },
                        )
                    }
                }
            }

            SamplePanel(title = "Indent") {
                Label("Numbered lists: ${orderedIndent.toInt()} sp")
                Slider(
                    value = orderedIndent,
                    valueRange = 0f..80f,
                    onValueChange = {
                        orderedIndent = it
                        state.config.orderedListIndent = it.toInt()
                    },
                )
                Label("Bulleted lists: ${unorderedIndent.toInt()} sp")
                Slider(
                    value = unorderedIndent,
                    valueRange = 0f..80f,
                    onValueChange = {
                        unorderedIndent = it
                        state.config.unorderedListIndent = it.toInt()
                    },
                )
            }

            SamplePanel(title = "Marker alignment") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ListPrefixAlignment.entries.forEach { option ->
                        FilterChip(
                            selected = alignment == option,
                            onClick = {
                                alignment = option
                                state.config.listPrefixAlignment = option
                            },
                            label = { Text(option.name) },
                        )
                    }
                }
                Label("End lines up the dots of 9. and 10. Start gives every item the same left edge.")
            }
        }
    }
}

@Composable
private fun Label(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
