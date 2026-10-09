package com.universal.messenger.attachments

import android.content.Context
import android.util.Log
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import com.universal.messenger.model.InputAttachment
import com.universal.messenger.model.InputAttachmentType
import java.util.Locale
import kotlin.math.roundToInt

fun attachmentTypeFromMime(mimeType: String?): InputAttachmentType {
    val mime = mimeType?.lowercase(Locale.US).orEmpty()
    return when {
        mime.startsWith("image/") -> InputAttachmentType.Image
        mime == "application/pdf" -> InputAttachmentType.Pdf
        mime.contains("spreadsheet") ||
            mime.contains("excel") ||
            mime.endsWith(".sheet") -> InputAttachmentType.Sheet
        else -> InputAttachmentType.File
    }
}

fun attachmentTypeFromName(fileName: String): InputAttachmentType {
    val extension = fileName.substringAfterLast('.', "").lowercase(Locale.US)
    return when (extension) {
        "jpg", "jpeg", "png", "webp", "gif", "heic", "heif" -> InputAttachmentType.Image
        "pdf" -> InputAttachmentType.Pdf
        "xls", "xlsx", "csv", "ods" -> InputAttachmentType.Sheet
        else -> InputAttachmentType.File
    }
}

fun formatSizeLabel(bytes: Long): String = when {
    bytes <= 0L -> "Unknown size"
    bytes < 1024L -> "$bytes B"
    bytes < 1024L * 1024L -> "${(bytes / 1024.0).roundToInt()} KB"
    else -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
}

fun buildInputAttachment(
    context: Context,
    uri: Uri,
    mimeType: String? = null
): InputAttachment? {
    return try {
        val resolver = context.contentResolver
        val resolvedMime = mimeType?.takeIf { it.isNotBlank() }
            ?: resolver.getType(uri)
        var displayName = uri.lastPathSegment.orEmpty()
        var sizeBytes = 0L
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIndex >= 0) {
                        displayName = cursor.getString(nameIndex).orEmpty().ifBlank { displayName }
                    }
                    val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) {
                        sizeBytes = cursor.getLong(sizeIndex)
                    }
                }
            }
        if (displayName.isBlank()) {
            displayName = "shared_file"
        }
        val type = resolvedMime?.let(::attachmentTypeFromMime)
            ?: attachmentTypeFromName(displayName)
        val id = "${uri}_${displayName.hashCode()}"
        InputAttachment(
            id = id,
            displayName = displayName,
            type = type,
            sizeLabel = formatSizeLabel(sizeBytes),
            statusLabel = "Selected locally",
            contentUri = uri.toString(),
            mimeType = resolvedMime ?: guessMimeFromName(displayName)
        )
    } catch (error: SecurityException) {
        Log.w("AttachmentMapper", "Shared attachment permission was denied", error)
        null
    } catch (error: IllegalArgumentException) {
        Log.w("AttachmentMapper", "Shared attachment URI was rejected", error)
        null
    } catch (error: android.database.SQLException) {
        Log.w("AttachmentMapper", "Shared attachment metadata could not be queried", error)
        null
    } catch (error: IllegalStateException) {
        Log.w("AttachmentMapper", "Shared attachment provider was unavailable", error)
        null
    }
}

private fun guessMimeFromName(fileName: String): String? {
    val extension = fileName.substringAfterLast('.', "").lowercase(Locale.US)
    return MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension)
}
