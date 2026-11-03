package com.universal.messenger.ui.shell

import com.universal.messenger.db.AgentInboxSummary

/**
 * T4 system-surface hooks threaded from `MainActivity` through `AwwalNavHost` to the screens
 * (one object instead of one parameter per screen per hook).
 */
data class SystemSurfaceBindings(
    /** T4-F2: the launcher supports `requestPinShortcut`. */
    val canPinShortcuts: Boolean = false,
    val onPinConversationShortcut: (AgentInboxSummary) -> Unit = {},
    /** T4-F3: Settings → "Show message previews in widget". */
    val showWidgetPreviews: Boolean = true,
    val onShowWidgetPreviewsChange: (Boolean) -> Unit = {}
)
