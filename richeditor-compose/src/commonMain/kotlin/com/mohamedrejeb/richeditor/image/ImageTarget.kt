package com.mohamedrejeb.richeditor.image

import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.TraversableNode
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.text.TextRange
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichSpanStyle
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.model.canInsertImageAt
import com.mohamedrejeb.richeditor.model.replaceWithImages
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

internal object ImageTargetKey

/** Marks an editor as the place for the images of an [imageReceiver] around it. */
internal fun Modifier.imageTarget(state: RichTextState, isEditable: Boolean, maxLength: Int): Modifier =
    this then ImageTargetElement(state, isEditable, maxLength)

private data class ImageTargetElement(
    private val state: RichTextState,
    private val isEditable: Boolean,
    private val maxLength: Int,
) : ModifierNodeElement<ImageTargetNode>() {
    override fun create(): ImageTargetNode = ImageTargetNode(state, isEditable, maxLength)

    override fun update(node: ImageTargetNode) {
        node.state = state
        node.isEditable = isEditable
        node.maxLength = maxLength
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "imageTarget"
    }
}

@OptIn(ExperimentalRichTextApi::class)
internal class ImageTargetNode(
    var state: RichTextState,
    var isEditable: Boolean,
    var maxLength: Int,
) : Modifier.Node(), TraversableNode {
    override val traverseKey: Any = ImageTargetKey

    fun canReceiveImages(): Boolean = isEditable && state.canInsertImageAt(state.selection.min) && fits(1, state.selection.length)

    fun receive(images: List<ReceivedImage>, onReceive: suspend (ReceivedImage) -> RichSpanStyle.Image?) {
        val state = state
        // Rich text of the same clipboard entry must not wait for the next typed text.
        state.pendingClipboardHtml = null
        state.pendingClipboardPlainText = null

        val place = TrackedTextRange(state.annotatedString, state.selection)
        val replaceCount = state.history.programmaticReplaceCount
        coroutineScope.launch {
            val received = coroutineScope {
                val tracking = launch {
                    snapshotFlow { state.annotatedString }.collect { place.update(it, caret = state.selection.min) }
                }
                images.mapNotNull { onReceive(it) }.also { tracking.cancel() }
            }
            if (received.isEmpty() || !isEditable || this@ImageTargetNode.state !== state) return@launch
            if (state.history.programmaticReplaceCount != replaceCount) return@launch

            place.update(state.annotatedString, caret = state.selection.min)
            // Text that was changed since is not the text the image was meant to replace.
            val range = if (place.isUnchanged) place.range else TextRange(place.range.max)
            if (fits(received.size, range.length)) state.replaceWithImages(range, received)
        }
    }

    private fun fits(added: Int, removed: Int): Boolean =
        state.annotatedString.text.length - removed + added <= maxLength
}
