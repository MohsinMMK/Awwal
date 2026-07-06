package com.universal.messenger.attachments

import android.content.Intent
import android.net.Uri
import android.os.Build

data class ParsedSharePayload(
    val text: String = "",
    val streamUri: Uri? = null,
    val mimeType: String? = null
)

fun parseShareIntent(intent: Intent?): ParsedSharePayload? {
    if (intent == null) return null
    val action = intent.action ?: return null
    if (action != Intent.ACTION_SEND && action != Intent.ACTION_SEND_MULTIPLE) return null

    val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty().trim()
    val mimeType = intent.type
    val streamUri = when (action) {
        Intent.ACTION_SEND -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(Intent.EXTRA_STREAM)
        }
        Intent.ACTION_SEND_MULTIPLE -> {
            val streams = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
            }
            streams?.firstOrNull()
        }
        else -> null
    }

    if (sharedText.isBlank() && streamUri == null) return null
    return ParsedSharePayload(
        text = sharedText,
        streamUri = streamUri,
        mimeType = mimeType
    )
}
