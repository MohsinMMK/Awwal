package com.universal.messenger.attachments

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import android.webkit.MimeTypeMap
import androidx.annotation.StringRes
import com.universal.messenger.R
import com.universal.messenger.model.InputAttachment
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Where a rich-content item came from; mapped from Compose `TransferableContent.Source`. */
enum class RichContentSource(@param:StringRes val labelRes: Int) {
    Keyboard(R.string.rich_content_source_keyboard),
    Clipboard(R.string.rich_content_source_clipboard),
    DragAndDrop(R.string.rich_content_source_drop)
}

sealed interface RichContentResult {
    data class Attached(val attachment: InputAttachment) : RichContentResult
    data class Rejected(val reason: Reason) : RichContentResult

    enum class Reason { TooLarge, Unreadable, NotImage }
}

/**
 * Copies images received through `Modifier.contentReceiver` (keyboard GIFs/stickers, paste,
 * drag-and-drop) into app-private cache files so the attachment outlives the temporary URI read
 * grant (https://developer.android.com/develop/ui/views/receive-rich-content).
 *
 * - Only `content://` URIs of another app's provider are read (never `file://`, other schemes or
 *   this app's own authorities), and only `image/` content is accepted: `ContentResolver.getType`
 *   must report `image/` and the clip's MIME type, when present, must agree; file names are
 *   never trusted.
 * - Bytes are counted while streaming and the copy aborts above [MAX_BYTES]; the partial file is
 *   deleted (no reliance on `InputStream.available()`).
 * - Files live in `cacheDir/composer-rich-content/` (not backed up, evictable) and are deleted
 *   when the attachment is removed, sent, or its draft goes away.
 */
class RichContentImporter(
    context: Context,
    private val io: CoroutineDispatcher = Dispatchers.IO
) {
    private val appContext = context.applicationContext
    private val directory = File(appContext.cacheDir, DIRECTORY_NAME)
    private val cleanupScope = CoroutineScope(SupervisorJob() + io)

    suspend fun import(uri: Uri, mimeHint: String?, source: RichContentSource): RichContentResult =
        withContext(io) { importBlocking(uri, mimeHint, source) }

    private fun importBlocking(uri: Uri, mimeHint: String?, source: RichContentSource): RichContentResult {
        // Confused-deputy guard: a pasted/dropped clip from another app may carry file:// or
        // android.resource:// URIs, or content:// URIs of this app's own providers, which this app
        // would open with its own UID. Only another app's content provider is accepted.
        if (!isForeignContentUri(uri)) {
            return RichContentResult.Rejected(RichContentResult.Reason.Unreadable)
        }
        val resolver = appContext.contentResolver
        val resolvedType = try {
            resolver.getType(uri)
        } catch (_: SecurityException) {
            return RichContentResult.Rejected(RichContentResult.Reason.Unreadable)
        } catch (_: IllegalArgumentException) {
            null
        }?.lowercase(Locale.ROOT)
        // Both the provider's type and the clip's MIME type must be image/*; the sender-controlled
        // hint alone is never enough.
        val hint = mimeHint?.lowercase(Locale.ROOT)
        if (resolvedType == null || !resolvedType.startsWith("image/") || (hint != null && !hint.startsWith("image/"))) {
            return RichContentResult.Rejected(RichContentResult.Reason.NotImage)
        }
        val mime = resolvedType
        val extension = extensionFor(mime)
        if (!directory.isDirectory && !directory.mkdirs()) {
            return RichContentResult.Rejected(RichContentResult.Reason.Unreadable)
        }
        val id = UUID.randomUUID().toString()
        val target = File(directory, "$id.$extension")
        val copied: Long = try {
            val input = resolver.openInputStream(uri)
                ?: return RichContentResult.Rejected(RichContentResult.Reason.Unreadable)
            input.use { stream ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(BUFFER_SIZE)
                    var total = 0L
                    while (true) {
                        val read = stream.read(buffer)
                        if (read < 0) break
                        total += read
                        if (total > MAX_BYTES) {
                            output.close()
                            target.delete()
                            return RichContentResult.Rejected(RichContentResult.Reason.TooLarge)
                        }
                        output.write(buffer, 0, read)
                    }
                    total
                }
            }
        } catch (error: SecurityException) {
            Log.w(TAG, "Rich content read permission was revoked", error)
            target.delete()
            return RichContentResult.Rejected(RichContentResult.Reason.Unreadable)
        } catch (error: IOException) {
            Log.w(TAG, "Rich content could not be copied", error)
            target.delete()
            return RichContentResult.Rejected(RichContentResult.Reason.Unreadable)
        } catch (error: IllegalArgumentException) {
            Log.w(TAG, "Rich content URI was rejected", error)
            target.delete()
            return RichContentResult.Rejected(RichContentResult.Reason.Unreadable)
        }
        if (copied == 0L) {
            target.delete()
            return RichContentResult.Rejected(RichContentResult.Reason.Unreadable)
        }
        val displayName = queryDisplayName(uri)
            ?: "${appContext.getString(R.string.rich_content_default_name)}.$extension"
        return RichContentResult.Attached(
            InputAttachment(
                id = "$ID_PREFIX$id",
                displayName = displayName,
                type = attachmentTypeFromMime(mime),
                sizeLabel = formatSizeLabel(copied),
                statusLabel = appContext.getString(source.labelRes),
                contentUri = Uri.fromFile(target).toString(),
                mimeType = mime
            )
        )
    }

    private fun isForeignContentUri(uri: Uri): Boolean {
        if (uri.scheme != ContentResolver.SCHEME_CONTENT) return false
        val authority = uri.authority?.takeIf { it.isNotBlank() } ?: return false
        val owner = try {
            appContext.packageManager.resolveContentProvider(authority, 0)?.packageName
        } catch (_: RuntimeException) {
            null
        }
        return owner != appContext.packageName
    }

    private fun queryDisplayName(uri: Uri): String? = try {
        appContext.contentResolver
            .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (cursor.moveToFirst() && index >= 0) cursor.getString(index)?.takeIf { it.isNotBlank() } else null
            }
    } catch (_: RuntimeException) {
        null
    }

    /** True only for files this importer created inside its own cache directory. */
    fun owns(attachment: InputAttachment): Boolean = ownedFile(attachment) != null

    private fun ownedFile(attachment: InputAttachment): File? {
        if (!attachment.id.startsWith(ID_PREFIX)) return null
        val uri = attachment.contentUri?.let(Uri::parse) ?: return null
        if (uri.scheme != "file") return null
        val path = uri.path ?: return null
        return try {
            val file = File(path).canonicalFile
            val root = directory.canonicalFile
            file.takeIf { it.parentFile == root }
        } catch (_: IOException) {
            null
        }
    }

    /** Deletes the cache file behind [attachment]; refuses anything outside its own directory. */
    fun delete(attachment: InputAttachment): Boolean = ownedFile(attachment)?.delete() == true

    /** Deletes every cached rich-content file (unsent attachments only live in memory). */
    fun clearAll() {
        directory.listFiles()?.forEach { it.delete() }
    }

    fun deleteInBackground(attachments: Collection<InputAttachment>) {
        val owned = attachments.filter(::owns)
        if (owned.isEmpty()) return
        cleanupScope.launch { owned.forEach(::delete) }
    }

    fun clearAllInBackground() {
        cleanupScope.launch { clearAll() }
    }

    companion object {
        const val MAX_BYTES: Long = 10L * 1024 * 1024
        const val DIRECTORY_NAME = "composer-rich-content"
        const val ID_PREFIX = "rich-"
        private const val BUFFER_SIZE = 64 * 1024
        private const val TAG = "RichContentImporter"

        internal fun extensionFor(mime: String): String {
            MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)?.let { return it }
            val subtype = mime.substringAfter('/', "").substringBefore(';').substringBefore('+')
            return subtype.filter { it.isLetterOrDigit() }.take(8).ifEmpty { "img" }
        }
    }
}
