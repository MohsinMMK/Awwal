package com.universal.messenger.ui.shell

import android.content.ClipData
import android.content.ClipDescription
import android.os.PersistableBundle
import android.os.Build
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard

internal fun parseCapabilities(value: String): List<String> =
    value.split(',')
        .map { it.trim() }
        .filter { it.isNotBlank() }
        .distinct()

internal fun formatCapabilities(capabilities: List<String>): String =
    capabilities.map { it.trim() }
        .filter { it.isNotBlank() }
        .distinct()
        .joinToString(",")

internal fun toggleCapability(currentValue: String, capability: String): String {
    val current = parseCapabilities(currentValue)
    return if (capability in current) {
        formatCapabilities(current.filterNot { it == capability })
    } else {
        formatCapabilities(current + capability)
    }
}

internal suspend fun Clipboard.setPlainText(
    label: String,
    text: String,
    sensitive: Boolean = false
) {
    val clipData = ClipData.newPlainText(label, text)
    if (sensitive) {
        clipData.description.extras = PersistableBundle().apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            } else {
                putBoolean("android.content.extra.IS_SENSITIVE", true)
            }
        }
    }
    setClipEntry(ClipEntry(clipData))
}
