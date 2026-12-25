import androidx.compose.runtime.Composable
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import com.mohamedrejeb.richeditor.sample.common.codeblocks.CodeBlocksSampleScreen
import com.mohamedrejeb.richeditor.sample.common.editorblocks.EditorBlocksSampleScreen
import com.mohamedrejeb.richeditor.sample.common.expandable.ExpandableTextSampleScreen
import com.mohamedrejeb.richeditor.sample.common.headings.HeadingsSampleScreen
import com.mohamedrejeb.richeditor.sample.common.home.HomeScreen
import com.mohamedrejeb.richeditor.sample.common.htmleditor.HtmlEditorContent
import com.mohamedrejeb.richeditor.sample.common.links.LinksSampleScreen
import com.mohamedrejeb.richeditor.sample.common.listsconfig.ListsConfigSampleScreen
import com.mohamedrejeb.richeditor.sample.common.markdowneditor.MarkdownEditorContent
import com.mohamedrejeb.richeditor.sample.common.mentions.MentionsSampleScreen
import com.mohamedrejeb.richeditor.sample.common.notion.NotionDemoScreen
import com.mohamedrejeb.richeditor.sample.common.richeditor.RichEditorScreen
import com.mohamedrejeb.richeditor.sample.common.ui.theme.ComposeRichEditorTheme
import com.mohamedrejeb.richeditor.sample.common.undoredo.UndoRedoSampleScreen
import com.mohamedrejeb.richeditor.sample.common.viewer.ViewerSampleScreen
import org.jetbrains.skia.EncodedImageFormat
import java.io.File

private val screens: Map<String, @Composable () -> Unit> = mapOf(
    "home" to { HomeScreen(onOpen = {}) },
    "editors" to { RichEditorScreen(navigateBack = {}) },
    "code-blocks" to { CodeBlocksSampleScreen(navigateBack = {}) },
    "editor-blocks" to { EditorBlocksSampleScreen(navigateBack = {}) },
    "notion" to { NotionDemoScreen(navigateBack = {}) },
    "headings" to { HeadingsSampleScreen(navigateBack = {}) },
    "lists" to { ListsConfigSampleScreen(navigateBack = {}) },
    "links" to { LinksSampleScreen(navigateBack = {}) },
    "mentions" to { MentionsSampleScreen(navigateBack = {}) },
    "html" to { HtmlEditorContent(navigateBack = {}) },
    "markdown" to { MarkdownEditorContent(navigateBack = {}) },
    "undo-redo" to { UndoRedoSampleScreen(navigateBack = {}) },
    "viewer" to { ViewerSampleScreen(navigateBack = {}) },
    "expandable" to { ExpandableTextSampleScreen(navigateBack = {}) },
)

/**
 * Renders sample screens to PNG files without a device, in light and dark theme.
 * Args: output directory, then optional screen names (all screens when omitted).
 */
fun main(args: Array<String>) {
    val outDir = File(args.firstOrNull() ?: "build/screenshots").apply { mkdirs() }
    val names = args.drop(1).ifEmpty { screens.keys.toList() }

    for (name in names) {
        val screen = screens.getValue(name)
        for (dark in listOf(false, true)) {
            val scene = ImageComposeScene(width = 1170, height = 2532, density = Density(3f)) {
                ComposeRichEditorTheme(initialDarkTheme = dark) { screen() }
            }
            // Let fonts load and launched effects settle before the final frame.
            repeat(20) { frame ->
                scene.render(frame * 50_000_000L)
                Thread.sleep(50)
            }
            val png = checkNotNull(scene.render(1_000_000_000L).encodeToData(EncodedImageFormat.PNG)) {
                "Could not encode $name as PNG"
            }.bytes
            File(outDir, "$name-${if (dark) "dark" else "light"}.png").writeBytes(png)
            scene.close()
        }
    }
}
