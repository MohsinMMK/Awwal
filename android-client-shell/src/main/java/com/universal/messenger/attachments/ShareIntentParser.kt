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
    val streamUri = firstShareStreamForAction(
        action = action,
        single = getParcelableExtraCompat(intent, Intent.EXTRA_STREAM),
        multiple = getParcelableArrayListExtraCompat(intent, Intent.EXTRA_STREAM)
    )

    if (sharedText.isBlank() && streamUri == null) return null
    return ParsedSharePayload(
        text = sharedText,
        streamUri = streamUri,
        mimeType = mimeType
    )
}

internal fun firstShareStreamForAction(
    action: String,
    single: Uri?,
    multiple: List<Uri>?
): Uri? = when (action) {
    Intent.ACTION_SEND -> single
    Intent.ACTION_SEND_MULTIPLE -> multiple?.firstOrNull()
    else -> null
}

private fun getParcelableExtraCompat(intent: Intent, name: String): Uri? =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        intent.getParcelableExtra(name, Uri::class.java)
    } else {
        @Suppress("DEPRECATION")
        intent.getParcelableExtra(name)
    }

private fun getParcelableArrayListExtraCompat(intent: Intent, name: String): ArrayList<Uri>? =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        intent.getParcelableArrayListExtra(name, Uri::class.java)
    } else {
        @Suppress("DEPRECATION")
        intent.getParcelableArrayListExtra(name)
    }
