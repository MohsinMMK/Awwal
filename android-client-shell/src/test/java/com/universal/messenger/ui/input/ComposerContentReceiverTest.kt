package com.universal.messenger.ui.input

import android.content.ClipData
import android.content.ClipDescription
import android.net.Uri
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.universal.messenger.attachments.RichContentResult
import com.universal.messenger.ui.chat.ChatTestTags
import com.universal.messenger.ui.theme.UniversalMessengerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class ComposerContentReceiverTest {
    @get:Rule
    val rule = createComposeRule()

    private val imageUri = Uri.parse("content://com.example.keyboard/sticker.png")

    @Test
    fun selectImageUrisReturnsOnlyImageItems() {
        val description = ClipDescription("mixed", arrayOf("image/png", "text/plain"))
        val clip = ClipData(description, ClipData.Item(imageUri))
        clip.addItem(ClipData.Item("caption text"))

        assertEquals(listOf(imageUri), selectImageUris(clip, description))
        assertEquals("image/png", firstImageMimeType(description))
    }

    @Test
    fun selectImageUrisIgnoresClipsWithoutImageTypes() {
        val description = ClipDescription("text", arrayOf("text/plain", "text/uri-list"))
        val clip = ClipData(description, ClipData.Item(Uri.parse("content://com.example/doc")))
        assertTrue(selectImageUris(clip, description).isEmpty())
    }

    private fun setComposer(accepts: Boolean, enabled: Boolean = true, dragHoverPreview: Boolean = false) {
        rule.setContent {
            UniversalMessengerTheme(darkTheme = false) {
                HermesInputBar(
                    placeholder = "Message Hermes…",
                    attachments = emptyList(),
                    composerEnabled = enabled,
                    onRemoveAttachment = {},
                    onSend = { _, _, _ -> },
                    textFieldState = TextFieldState(),
                    acceptsRichContent = accepts,
                    dragHoverPreview = dragHoverPreview
                )
            }
        }
    }

    private fun richContentEnabled(): Boolean? =
        rule.onNodeWithTag(ChatTestTags.ComposerField).fetchSemanticsNode().config.getOrNull(RichContentEnabledKey)

    @Test
    fun receiverNotAttachedWhenGateIsOff() {
        setComposer(accepts = false)
        assertEquals(false, richContentEnabled())
    }

    @Test
    fun receiverNotAttachedWhenComposerDisabled() {
        setComposer(accepts = true, enabled = false)
        assertEquals(false, richContentEnabled())
    }

    @Test
    fun receiverAttachedWhenGateIsOn() {
        setComposer(accepts = true)
        assertEquals(true, richContentEnabled())
    }

    @Test
    fun dragHoverShowsDropPlaceholder() {
        setComposer(accepts = true, dragHoverPreview = true)
        rule.onNodeWithText("Drop image to attach").assertExists()
    }

    @Test
    fun reportMessagesMatchOutcome() {
        val reports = listOf(
            RichContentReport(1, 1) to "Image attached",
            RichContentReport(2, 3, RichContentResult.Reason.TooLarge) to "2 of 3 images attached",
            RichContentReport(0, 1, RichContentResult.Reason.TooLarge) to "Couldn't attach that image (larger than 10 MB)"
        )
        reports.forEach { (report, expected) ->
            assertEquals(expected, richContentReportMessage(report, androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>().resources))
        }
    }
}
