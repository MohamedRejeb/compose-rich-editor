package com.mohamedrejeb.richeditor.image

import android.content.ClipDescription
import android.content.ContentResolver
import android.net.Uri
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.content.ReceiveContentListener
import androidx.compose.foundation.content.TransferableContent
import androidx.compose.foundation.content.consume
import androidx.compose.foundation.content.contentReceiver
import androidx.compose.ui.Modifier
import androidx.compose.ui.node.requireView
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi

@OptIn(ExperimentalFoundationApi::class)
internal actual fun Modifier.platformImageInput(receiver: ImageReceiver): Modifier =
    contentReceiver(ImageContentListener(receiver))

@OptIn(ExperimentalFoundationApi::class, ExperimentalRichTextApi::class)
private class ImageContentListener(private val receiver: ImageReceiver) : ReceiveContentListener {
    override fun onReceive(transferableContent: TransferableContent): TransferableContent? {
        val target = receiver.findTarget() ?: return transferableContent
        val resolver = target.requireView().context.contentResolver
        val images = mutableListOf<ReceivedImage>()
        val remaining = transferableContent.consume { item ->
            // A word processor adds a picture of the copied text to it.
            val uri = item.uri?.takeIf { item.text.isNullOrBlank() } ?: return@consume false
            val mimeType = resolver.imageTypeOf(uri, transferableContent.clipMetadata.clipDescription)
                ?: return@consume false
            images += ReceivedImage(mimeType, AndroidReceivedImageContent(uri, resolver, transferableContent))
            true
        }
        if (images.isNotEmpty()) receiver.receive(target, images)
        return remaining
    }
}

/**
 * The image type of [uri], or null when it is no image. Only a `content` address is read. With a `file`
 * address another app could name a private file of this one.
 */
private fun ContentResolver.imageTypeOf(uri: Uri, description: ClipDescription): String? {
    if (uri.scheme != ContentResolver.SCHEME_CONTENT) return null
    // The provider is code of another app, which can throw anything.
    val type = runCatching { getType(uri) }.getOrNull()
        ?: (0 until description.mimeTypeCount).map(description::getMimeType).firstOrNull { it.isImageType() }
    return type?.takeIf { it.isImageType() }
}

private fun String.isImageType(): Boolean = startsWith("image/", ignoreCase = true)
