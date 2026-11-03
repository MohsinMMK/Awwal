package com.universal.messenger.ui.input

import android.content.ClipData
import android.content.ClipDescription
import android.net.Uri
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.content.MediaType
import androidx.compose.foundation.content.ReceiveContentListener
import androidx.compose.foundation.content.TransferableContent
import androidx.compose.foundation.content.consume
import androidx.compose.foundation.content.hasMediaType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.semantics.SemanticsPropertyKey
import com.universal.messenger.attachments.RichContentImporter
import com.universal.messenger.attachments.RichContentResult
import com.universal.messenger.attachments.RichContentSource
import com.universal.messenger.model.InputAttachment
import java.util.Collections
import kotlinx.coroutines.launch

/** Outcome of one received clip: how many images were attached and why the first one failed. */
data class RichContentReport(
    val attached: Int,
    val total: Int,
    val firstRejection: RichContentResult.Reason? = null
)

/**
 * Test-visible semantics flag set on the composer field: true only while `Modifier.contentReceiver`
 * is attached (the IME is then told the field accepts any MIME type).
 */
val RichContentEnabledKey = SemanticsPropertyKey<Boolean>("RichContentEnabled")

private const val ImageMimeWildcard = "image/*"

/**
 * Returns the URIs of the clip items that carry an image. `ClipDescription` describes the whole
 * clip, so an item is selected when it has a URI and the clip advertises an `image/` type; the
 * importer then re-checks each file's own type with `ContentResolver.getType`.
 */
internal fun selectImageUris(clip: ClipData, description: ClipDescription): List<Uri> {
    if (!description.hasMimeType(ImageMimeWildcard)) return emptyList()
    return (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).uri }
}

internal fun firstImageMimeType(description: ClipDescription): String? =
    description.filterMimeTypes(ImageMimeWildcard)?.firstOrNull()

@OptIn(ExperimentalFoundationApi::class)
internal fun TransferableContent.Source.toRichContentSource(): RichContentSource = when (this) {
    TransferableContent.Source.Keyboard -> RichContentSource.Keyboard
    TransferableContent.Source.DragAndDrop -> RichContentSource.DragAndDrop
    else -> RichContentSource.Clipboard
}

/**
 * Builds the composer's [ReceiveContentListener] following the official contentReceiver and
 * copy-and-paste guidance: no pre-filtering exists, so the listener checks
 * `hasMediaType(MediaType.Image)`, consumes only image items and returns the remainder so the
 * default handler still inserts text. The payload is kept referenced in [pendingPayloads] until
 * every off-main-thread import has finished, so the platform does not revoke the read grant early.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun rememberComposerContentReceiver(
    importer: RichContentImporter,
    onAttachment: (InputAttachment) -> Unit,
    onReport: (RichContentReport) -> Unit,
    onDragHover: (Boolean) -> Unit
): ReceiveContentListener {
    val scope = rememberCoroutineScope()
    val currentOnAttachment by rememberUpdatedState(onAttachment)
    val currentOnReport by rememberUpdatedState(onReport)
    val currentOnDragHover by rememberUpdatedState(onDragHover)
    val pendingPayloads = remember { Collections.synchronizedSet(mutableSetOf<TransferableContent>()) }
    return remember(importer) {
        object : ReceiveContentListener {
            override fun onDragEnter() = currentOnDragHover(true)

            override fun onDragExit() = currentOnDragHover(false)

            override fun onDragEnd() = currentOnDragHover(false)

            override fun onReceive(transferableContent: TransferableContent): TransferableContent? {
                currentOnDragHover(false)
                if (!transferableContent.hasMediaType(MediaType.Image)) return transferableContent
                val description = transferableContent.clipMetadata.clipDescription
                val uris = selectImageUris(transferableContent.clipEntry.clipData, description)
                if (uris.isEmpty()) return transferableContent
                val selected = uris.toSet()
                val remaining = transferableContent.consume { item -> item.uri != null && item.uri in selected }
                val mimeHint = firstImageMimeType(description)
                val source = transferableContent.source.toRichContentSource()
                pendingPayloads += transferableContent
                scope.launch {
                    try {
                        val results = uris.map { uri -> importer.import(uri, mimeHint, source) }
                        results.filterIsInstance<RichContentResult.Attached>()
                            .forEach { currentOnAttachment(it.attachment) }
                        currentOnReport(
                            RichContentReport(
                                attached = results.count { it is RichContentResult.Attached },
                                total = results.size,
                                firstRejection = results.filterIsInstance<RichContentResult.Rejected>()
                                    .firstOrNull()?.reason
                            )
                        )
                    } finally {
                        pendingPayloads -= transferableContent
                    }
                }
                return remaining
            }
        }
    }
}
