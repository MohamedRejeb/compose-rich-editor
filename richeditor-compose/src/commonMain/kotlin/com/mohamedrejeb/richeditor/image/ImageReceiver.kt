package com.mohamedrejeb.richeditor.image

import androidx.compose.ui.Modifier
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.TraversableNode
import androidx.compose.ui.node.TraversableNode.Companion.TraverseDescendantsAction
import androidx.compose.ui.node.traverseDescendants
import androidx.compose.ui.platform.InspectorInfo
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichSpanStyle
import com.mohamedrejeb.richeditor.model.RichTextFeature
import com.mohamedrejeb.richeditor.model.RichTextState

/**
 * Lets the user add images to the rich text editor this modifier is set on: from the keyboard, by
 * pasting, and by dragging them from another app. Without it an editor takes only text.
 *
 * [onReceive] runs once for each image. It stores the image where the app keeps its images, and
 * returns the image to insert, or null to insert nothing:
 *
 * ```
 * RichTextEditor(
 *     state = state,
 *     modifier = Modifier.imageReceiver { image ->
 *         val url = image.readBytes()?.let { bytes -> uploadImage(bytes, image.mimeType) }
 *         url?.let { RichSpanStyle.Image(model = it) }
 *     },
 * )
 * ```
 *
 * The returned image needs an address that is still valid when the document is opened again, so do
 * not use the address of the received image itself.
 *
 * [onReceive] can take its time. The user can go on typing, and the image goes to the place where
 * it was pasted or dropped, in place of the text that was selected then. Several images are
 * received one after the other, and are inserted together as one undo step when the last one is
 * done. Nothing is inserted when the content of the state was replaced in the meantime, for example
 * with [RichTextState.setHtml], or when the image does not fit into the `maxLength` of the editor.
 *
 * [onReceive] runs on the main thread and is cancelled when the editor leaves the composition. An
 * exception it throws is not caught, so handle a failed upload there and return null.
 *
 * It is not called while the editor is disabled or read-only, when the caret is in a code block, or
 * without [RichTextFeature.Image] in the features of the state. Content that also has text, as copied
 * from a word processor, is pasted as text.
 *
 * Images are received on Android only. On the other platforms this modifier does nothing yet.
 *
 * @param onReceive Stores the received image and returns what to insert, or null.
 */
@ExperimentalRichTextApi
public fun Modifier.imageReceiver(
    onReceive: suspend (image: ReceivedImage) -> RichSpanStyle.Image?,
): Modifier = imageReceiver(ImageReceiver(onReceive))

internal fun Modifier.imageReceiver(receiver: ImageReceiver): Modifier =
    this
        .then(ImageReceiverElement(receiver))
        .platformImageInput(receiver)

/** Hands the images that reach the modifiers after it to [receiver]. */
internal expect fun Modifier.platformImageInput(receiver: ImageReceiver): Modifier

/**
 * Connects the platform's image input with the editor below the modifier. Compared by identity, so that
 * both elements of [imageReceiver] always change together.
 */
@OptIn(ExperimentalRichTextApi::class)
internal class ImageReceiver(
    private val onReceive: suspend (ReceivedImage) -> RichSpanStyle.Image?,
) {
    var node: ImageReceiverNode? = null

    /** The editor that takes images now: the focused one, if the modifier is around several. */
    fun findTarget(): ImageTargetNode? {
        val node = node?.takeIf { it.isAttached } ?: return null
        val targets = mutableListOf<ImageTargetNode>()
        node.traverseDescendants(ImageTargetKey) {
            targets += it as ImageTargetNode
            TraverseDescendantsAction.ContinueTraversal
        }
        val target = targets.singleOrNull() ?: targets.firstOrNull { it.state.isFocused }
        return target?.takeIf { it.canReceiveImages() }
    }

    fun receive(target: ImageTargetNode, images: List<ReceivedImage>) {
        target.receive(images, onReceive)
    }
}

private class ImageReceiverElement(
    private val receiver: ImageReceiver,
) : ModifierNodeElement<ImageReceiverNode>() {
    override fun create(): ImageReceiverNode = ImageReceiverNode().also { receiver.node = it }

    override fun update(node: ImageReceiverNode) {
        receiver.node = node
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "imageReceiver"
    }

    override fun equals(other: Any?): Boolean = other is ImageReceiverElement && other.receiver === receiver

    override fun hashCode(): Int = receiver.hashCode()
}

internal class ImageReceiverNode : Modifier.Node(), TraversableNode {
    override val traverseKey: Any = ImageReceiverKey
}

private object ImageReceiverKey
