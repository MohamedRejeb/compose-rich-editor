package com.mohamedrejeb.richeditor.image

import android.content.ContentResolver
import android.net.Uri
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.content.TransferableContent
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The address of the image in the app it comes from, for reading a large image as a stream or
 * decoding a smaller version of it.
 *
 * Do not store it in the document: the permission to read it ends. Keep a reference to this
 * [ReceivedImage] until the image is read, because a keyboard takes its permission back without one.
 */
@ExperimentalRichTextApi
public val ReceivedImage.uri: Uri
    get() = (content as AndroidReceivedImageContent).uri

@OptIn(ExperimentalFoundationApi::class)
internal class AndroidReceivedImageContent(
    val uri: Uri,
    private val resolver: ContentResolver,
    /** Holds the permission of an image from the keyboard, which ends when this is garbage collected. */
    @Suppress("unused") private val payload: TransferableContent,
) : ReceivedImageContent {
    override suspend fun readBytes(): ByteArray? = withContext(Dispatchers.IO) {
        try {
            resolver.openInputStream(uri)?.use { it.readBytes() }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }
}
