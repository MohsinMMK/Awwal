package com.universal.messenger.model

fun sessionSourceLabel(source: String): String = when (source.trim().lowercase()) {
    "awwal" -> "Awwal"
    "awwal_local" -> "On this phone"
    "telegram" -> "Telegram"
    "desktop", "tui" -> "Desktop"
    "api_server" -> "API"
    else -> source.trim()
        .replace('_', ' ')
        .replace('-', ' ')
        .split(Regex("\\s+"))
        .filter { it.isNotBlank() }
        .joinToString(" ") { word -> word.lowercase().replaceFirstChar(Char::uppercaseChar) }
        .ifBlank { "Other" }
}
