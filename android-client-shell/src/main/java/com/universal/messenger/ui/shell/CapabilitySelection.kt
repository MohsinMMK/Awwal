package com.universal.messenger.ui.shell

import android.content.ClipData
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

internal suspend fun Clipboard.setPlainText(label: String, text: String) {
    setClipEntry(ClipEntry(ClipData.newPlainText(label, text)))
}
