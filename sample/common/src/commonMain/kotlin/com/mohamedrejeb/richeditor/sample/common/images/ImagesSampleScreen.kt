package com.mohamedrejeb.richeditor.sample.common.images

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.coil3.Coil3ImageLoader
import com.mohamedrejeb.richeditor.image.imageReceiver
import com.mohamedrejeb.richeditor.model.LocalImageLoader
import com.mohamedrejeb.richeditor.model.RichSpanStyle
import com.mohamedrejeb.richeditor.model.rememberRichTextState
import com.mohamedrejeb.richeditor.sample.common.components.OutputPanel
import com.mohamedrejeb.richeditor.sample.common.components.SampleColumn
import com.mohamedrejeb.richeditor.sample.common.components.SampleIntro
import com.mohamedrejeb.richeditor.sample.common.components.SamplePanel
import com.mohamedrejeb.richeditor.sample.common.components.SampleScaffold
import com.mohamedrejeb.richeditor.ui.material3.OutlinedRichTextEditor
import com.mohamedrejeb.richeditor.ui.material3.RichText
import kotlin.io.encoding.Base64

private data class ImagePreset(
    val label: String,
    val url: String,
    val width: Int,
    val height: Int,
)

private val imagePresets = listOf(
    ImagePreset("Landscape", "https://picsum.photos/id/1018/600/400", 600, 400),
    ImagePreset("Portrait", "https://picsum.photos/id/1025/400/600", 400, 600),
    // Wider than any screen: shows that images shrink to the container width.
    ImagePreset("Very wide", "https://picsum.photos/id/1043/1600/900", 1600, 900),
)

private const val SeedHtml = """
<p>Images are inline spans, loaded here with Coil.</p>
<p><img src="https://picsum.photos/id/1015/600/400" width="600" height="400" /></p>
"""

@OptIn(ExperimentalLayoutApi::class, ExperimentalRichTextApi::class)
@Composable
fun ImagesSampleScreen(navigateBack: () -> Unit) {
    val state = rememberRichTextState()
    var html by remember { mutableStateOf(SeedHtml.trimIndent()) }

    LaunchedEffect(html) {
        state.setHtml(html)
    }

    // Coil loads the network URLs. The default loader draws no image at all.
    CompositionLocalProvider(LocalImageLoader provides Coil3ImageLoader) {
        SampleScaffold(
            title = "Images",
            navigateBack = navigateBack,
        ) { paddingValues ->
            SampleColumn(paddingValues) {
                SampleIntro("Add an image to the end of the text. Images wider than the screen shrink to fit.")

                SamplePanel(title = null) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        imagePresets.forEach { preset ->
                            AssistChip(
                                onClick = { html = appendImage(html, preset) },
                                label = { Text(preset.label) },
                                leadingIcon = { Icon(Icons.Outlined.Image, contentDescription = null) },
                            )
                        }
                        AssistChip(
                            onClick = { html = SeedHtml.trimIndent() },
                            label = { Text("Reset") },
                            leadingIcon = { Icon(Icons.Outlined.RestartAlt, contentDescription = null) },
                        )
                    }
                }

                SamplePanel(title = "RichText") {
                    RichText(
                        state = state,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                OutputPanel(title = "HTML", content = remember(state.annotatedString) { state.toHtml() })

                ImageInputPanel()
            }
        }
    }
}

/** Only Android hands over images for now. The editor keeps their place, and the text below draws them. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalRichTextApi::class)
@Composable
private fun ImageInputPanel() {
    val state = rememberRichTextState()

    SamplePanel(title = "Add your own (Android)") {
        OutlinedRichTextEditor(
            state = state,
            modifier = Modifier
                .fillMaxWidth()
                .imageReceiver { image ->
                    // An app uploads the image or copies it to its own files here.
                    image.readBytes()?.let { bytes ->
                        RichSpanStyle.Image(model = "data:${image.mimeType};base64,${Base64.encode(bytes)}")
                    }
                },
            placeholder = { Text("Paste an image, drag one here, or pick a GIF on the keyboard") },
        )
        RichText(
            state = state,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private fun appendImage(html: String, preset: ImagePreset): String =
    html.trimEnd() + "\n<p><img src=\"${preset.url}\" width=\"${preset.width}\" height=\"${preset.height}\" /></p>"
