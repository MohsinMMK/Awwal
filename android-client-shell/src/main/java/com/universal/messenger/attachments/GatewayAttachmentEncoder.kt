package com.universal.messenger.attachments

import android.content.Context
import android.net.Uri
import android.util.Base64
import com.universal.messenger.model.InputAttachment
import com.universal.messenger.model.InputAttachmentType
import com.universal.messenger.network.GatewayAttachmentUpload
import java.io.ByteArrayOutputStream
import java.io.File

private const val DEFAULT_MAX_ATTACHMENT_BYTES = 4 * 1024 * 1024

class GatewayAttachmentEncoder(
    private val context: Context,
    private val maxAttachmentBytes: Int = DEFAULT_MAX_ATTACHMENT_BYTES
) {
    fun encode(attachments: List<InputAttachment>): List<GatewayAttachmentUpload> =
        attachments.map { attachment ->
            val uri = attachment.contentUri?.let(Uri::parse)
                ?: error("${attachment.displayName} is missing file data.")
            val bytes = readBounded(uri, attachment.displayName)
            GatewayAttachmentUpload(
                id = attachment.id,
                displayName = attachment.displayName,
                mimeType = attachment.mimeType ?: "application/octet-stream",
                kind = attachment.type.gatewayKind(),
                sizeBytes = bytes.size.toLong(),
                dataBase64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
            )
        }

    private fun readBounded(uri: Uri, displayName: String): ByteArray {
        if (uri.scheme == "file") {
            return readBoundedBytes(File(uri.path.orEmpty()).readBytes(), displayName)
        }
        val resolver = context.contentResolver
        resolver.openInputStream(uri)?.use { input ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            var total = 0
            while (true) {
                val read = input.read(buffer)
                if (read == -1) break
                total += read
                if (total > maxAttachmentBytes) {
                    error("$displayName is larger than ${maxAttachmentBytes / (1024 * 1024)} MB.")
                }
                output.write(buffer, 0, read)
            }
            return output.toByteArray()
        }
        error("Unable to read $displayName from device storage.")
    }

    private fun readBoundedBytes(bytes: ByteArray, displayName: String): ByteArray {
        if (bytes.size > maxAttachmentBytes) {
            error("$displayName is larger than ${maxAttachmentBytes / (1024 * 1024)} MB.")
        }
        return bytes
    }
}

private fun InputAttachmentType.gatewayKind(): String = when (this) {
    InputAttachmentType.Image -> "image"
    InputAttachmentType.Voice -> "audio"
    InputAttachmentType.Pdf,
    InputAttachmentType.Sheet,
    InputAttachmentType.File -> "file"
}
