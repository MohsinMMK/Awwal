package com.universal.messenger.conversations

import android.content.Context
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.updateAll
import com.universal.messenger.widget.AwwalConversationsWidget
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.onEach

/** T4-F3 seam over Glance so the sync policy is testable without an AppWidget host. */
interface WidgetUpdater {
    suspend fun hasWidgets(): Boolean
    suspend fun updateAll()
}

class GlanceWidgetUpdater(context: Context) : WidgetUpdater {
    private val appContext = context.applicationContext

    override suspend fun hasWidgets(): Boolean =
        GlanceAppWidgetManager(appContext).getGlanceIds(AwwalConversationsWidget::class.java).isNotEmpty()

    override suspend fun updateAll() = AwwalConversationsWidget().updateAll(appContext)
}

/**
 * Widget refresh policy: bursts of inbox changes (streaming ends, sync pages) collapse into one
 * `updateAll` per second, identical states are skipped, and nothing runs when no widget is placed
 * (the Glance guide asks for infrequent updates).
 */
@OptIn(FlowPreview::class)
internal fun widgetSyncFlow(states: Flow<WidgetState>, updater: WidgetUpdater, debounceMillis: Long = 1_000L): Flow<WidgetState> =
    states
        .debounce(debounceMillis)
        .distinctUntilChanged()
        .onEach { if (updater.hasWidgets()) updater.updateAll() }
