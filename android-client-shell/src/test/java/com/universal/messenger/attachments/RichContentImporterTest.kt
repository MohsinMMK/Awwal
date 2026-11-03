package com.universal.messenger.attachments

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.universal.messenger.model.InputAttachment
import com.universal.messenger.model.InputAttachmentType
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class RichContentImporterTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val importer = RichContentImporter(context, Dispatchers.Unconfined)
    private val directory = File(context.cacheDir, RichContentImporter.DIRECTORY_NAME)
    private val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3, 4)

    /** Answers `getType` like a real provider; bytes come from registered stream suppliers. */
    private class TypedProvider(private val type: String) : ContentProvider() {
        override fun onCreate() = true
        override fun getType(uri: Uri) = type
        override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
    }

    @Before
    fun clean() {
        directory.deleteRecursively()
        ShadowContentResolver.registerProviderInternal("com.example.keyboard", TypedProvider("image/png"))
        ShadowContentResolver.registerProviderInternal("com.example.notes", TypedProvider("text/plain"))
    }

    private fun register(uri: Uri, stream: () -> InputStream) {
        shadowOf(context.contentResolver).registerInputStreamSupplier(uri) { stream() }
    }

    @Test
    fun importsImageIntoPrivateCache() = runTest {
        val uri = Uri.parse("content://com.example.keyboard/gif/1")
        register(uri) { ByteArrayInputStream(png) }

        val result = importer.import(uri, "image/png", RichContentSource.Keyboard)

        val attachment = (result as RichContentResult.Attached).attachment
        assertTrue(attachment.id.startsWith("rich-"))
        assertEquals(InputAttachmentType.Image, attachment.type)
        assertEquals("image/png", attachment.mimeType)
        assertEquals("Inserted from keyboard", attachment.statusLabel)
        assertEquals("12 B", attachment.sizeLabel)
        assertTrue(attachment.displayName.startsWith("keyboard-image."))
        val file = File(Uri.parse(attachment.contentUri).path!!)
        assertEquals(directory.canonicalFile, file.canonicalFile.parentFile)
        assertTrue(png.contentEquals(file.readBytes()))
        assertTrue(importer.owns(attachment))
    }

    @Test
    fun rejectsOversizedStreamAndLeavesNoFile() = runTest {
        val uri = Uri.parse("content://com.example.keyboard/huge")
        val size = RichContentImporter.MAX_BYTES + 1
        register(uri) {
            object : InputStream() {
                var remaining = size
                override fun read(): Int = if (remaining-- > 0) 7 else -1
                override fun read(b: ByteArray, off: Int, len: Int): Int {
                    if (remaining <= 0) return -1
                    val n = minOf(len.toLong(), remaining).toInt()
                    remaining -= n
                    return n
                }
            }
        }

        val result = importer.import(uri, "image/gif", RichContentSource.Clipboard)

        assertEquals(RichContentResult.Rejected(RichContentResult.Reason.TooLarge), result)
        assertTrue(directory.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun rejectsFileUriIntoPrivateStorage() = runTest {
        // A malicious clip pointing at this app's own private files must never be copied.
        val secret = File(context.filesDir, "secret.db").apply { writeBytes(png) }
        val result = importer.import(Uri.fromFile(secret), "image/png", RichContentSource.Clipboard)

        assertEquals(RichContentResult.Rejected(RichContentResult.Reason.Unreadable), result)
        assertTrue(directory.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun rejectsThisAppsOwnProviderAuthority() = runTest {
        val authority = "${context.packageName}.files"
        shadowOf(context.packageManager).addOrUpdateProvider(
            ProviderInfo().apply {
                this.authority = authority
                packageName = context.packageName
                name = "com.universal.messenger.InternalProvider"
            }
        )
        ShadowContentResolver.registerProviderInternal(authority, TypedProvider("image/png"))
        val uri = Uri.parse("content://$authority/private/avatar.png")
        register(uri) { ByteArrayInputStream(png) }

        val result = importer.import(uri, "image/png", RichContentSource.DragAndDrop)

        assertEquals(RichContentResult.Rejected(RichContentResult.Reason.Unreadable), result)
        assertTrue(directory.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun clipMimeHintAloneIsNotEnough() = runTest {
        // No provider answers getType: the sender-controlled "image/png" hint must not be trusted.
        val uri = Uri.parse("content://com.example.untyped/1")
        register(uri) { ByteArrayInputStream(png) }

        val result = importer.import(uri, "image/png", RichContentSource.Clipboard)

        assertEquals(RichContentResult.Rejected(RichContentResult.Reason.NotImage), result)
        assertTrue(directory.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun rejectsNonImageContent() = runTest {
        val uri = Uri.parse("content://com.example.notes/1")
        register(uri) { ByteArrayInputStream("hello".toByteArray()) }

        val result = importer.import(uri, "text/plain", RichContentSource.Clipboard)

        assertEquals(RichContentResult.Rejected(RichContentResult.Reason.NotImage), result)
        assertTrue(directory.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun permissionRevokedMidCopyIsUnreadable() = runTest {
        val uri = Uri.parse("content://com.example.keyboard/revoked")
        register(uri) {
            object : InputStream() {
                override fun read(): Int = throw SecurityException("grant revoked")
            }
        }
        val result = importer.import(uri, "image/png", RichContentSource.DragAndDrop)
        assertEquals(RichContentResult.Rejected(RichContentResult.Reason.Unreadable), result)
        assertTrue(directory.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun deleteRemovesOwnFilesAndRefusesOthers() = runTest {
        val uri = Uri.parse("content://com.example.keyboard/gif/2")
        register(uri) { ByteArrayInputStream(png) }
        val attachment = (importer.import(uri, "image/png", RichContentSource.Keyboard) as RichContentResult.Attached).attachment
        val file = File(Uri.parse(attachment.contentUri).path!!)

        val outside = File(context.filesDir, "keep.png").apply { writeBytes(png) }
        val forged = attachment.copy(contentUri = Uri.fromFile(outside).toString())
        val traversal = attachment.copy(
            contentUri = Uri.fromFile(File(directory, "../../files/keep.png")).toString()
        )
        val notRich = InputAttachment("shared", "a.png", InputAttachmentType.Image, "1 B", contentUri = attachment.contentUri)

        assertFalse(importer.delete(forged))
        assertFalse(importer.delete(traversal))
        assertFalse(importer.delete(notRich))
        assertTrue(outside.exists())
        assertTrue(file.exists())

        assertTrue(importer.delete(attachment))
        assertFalse(file.exists())
    }

    @Test
    fun clearAllEmptiesCacheDirectory() = runTest {
        val uri = Uri.parse("content://com.example.keyboard/gif/3")
        register(uri) { ByteArrayInputStream(png) }
        importer.import(uri, "image/png", RichContentSource.Keyboard)
        assertEquals(1, directory.listFiles()!!.size)
        importer.clearAll()
        assertTrue(directory.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun extensionFallsBackToMimeSubtype() {
        assertEquals("webp", RichContentImporter.extensionFor("image/webp"))
        assertEquals("svg", RichContentImporter.extensionFor("image/svg+xml"))
        assertEquals("img", RichContentImporter.extensionFor("image/*"))
    }
}
