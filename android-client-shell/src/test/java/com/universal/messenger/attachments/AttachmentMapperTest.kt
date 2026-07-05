package com.universal.messenger.attachments

import com.universal.messenger.model.InputAttachmentType
import org.junit.Assert.assertEquals
import org.junit.Test

class AttachmentMapperTest {
    @Test
    fun attachmentTypeFromMimeMapsCommonTypes() {
        assertEquals(InputAttachmentType.Image, attachmentTypeFromMime("image/jpeg"))
        assertEquals(InputAttachmentType.Pdf, attachmentTypeFromMime("application/pdf"))
        assertEquals(InputAttachmentType.Sheet, attachmentTypeFromMime("application/vnd.ms-excel"))
        assertEquals(InputAttachmentType.Voice, attachmentTypeFromMime("audio/mp4"))
        assertEquals(InputAttachmentType.File, attachmentTypeFromMime("text/plain"))
    }

    @Test
    fun attachmentTypeFromNameUsesExtensionFallback() {
        assertEquals(InputAttachmentType.Image, attachmentTypeFromName("scan.PNG"))
        assertEquals(InputAttachmentType.Pdf, attachmentTypeFromName("briefing.pdf"))
        assertEquals(InputAttachmentType.Sheet, attachmentTypeFromName("budget.xlsx"))
        assertEquals(InputAttachmentType.Voice, attachmentTypeFromName("note.m4a"))
        assertEquals(InputAttachmentType.File, attachmentTypeFromName("notes.txt"))
    }

    @Test
    fun formatSizeLabelUsesReadableUnits() {
        assertEquals("512 B", formatSizeLabel(512))
        assertEquals("2 KB", formatSizeLabel(2048L))
        assertEquals("1.5 MB", formatSizeLabel((1.5 * 1024 * 1024).toLong()))
    }
}
