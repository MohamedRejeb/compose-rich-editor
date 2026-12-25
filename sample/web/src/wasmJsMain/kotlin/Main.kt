import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.ComposeViewport
import com.mohamedrejeb.richeditor.sample.common.App
import com.mohamedrejeb.richeditor.sample.common.probe.BlocksProbe

@OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
private fun hash(): String = js("location.hash")

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    val args = hash()
    com.mohamedrejeb.richeditor.model.separateBlocksAfterInput = "fix=0" !in args
    ComposeViewport(viewportContainerId = "composeApp") {
        Box(Modifier.fillMaxSize()) {
            if ("probe=1" in args) BlocksProbe(args) else App()
        }
    }
}
