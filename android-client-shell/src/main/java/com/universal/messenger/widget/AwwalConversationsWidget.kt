package com.universal.messenger.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.widget.RemoteViews
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceTheme
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.provideContent
import com.universal.messenger.AwwalApplication
import com.universal.messenger.R
import com.universal.messenger.conversations.WidgetState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.withContext

/**
 * T4-F3 "Awwal chats": recent conversations with a New chat action. Stateless: it collects the
 * app-owned [com.universal.messenger.conversations.ConversationSurfaceRepository] flow. Updates
 * come from `ConversationSurfaces` (`updateAll` after inbox changes, debounced 1 s) and the
 * hourly `updatePeriodMillis` for relative times.
 */
class AwwalConversationsWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Responsive(setOf(SMALL, WIDE, LARGE))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        // provideGlance runs on the main thread: resolve the app-scoped repository off it.
        val repository = withContext(Dispatchers.IO) {
            AwwalApplication.conversationSurfacesOrNull(context)?.widgetRepository
        }
        provideContent {
            GlanceTheme(colors = awwalGlanceColors()) {
                val states = remember(repository) { repository?.widgetState() ?: flowOf(WidgetState.Error) }
                val state by states.collectAsState(WidgetState.Loading)
                ConversationsWidgetContent(state)
            }
        }
    }

    /**
     * Error-handling guide: a lightweight, text-only RemoteViews (no bitmaps, which matters for the
     * Android 17 RemoteViews bitmap memory limit) instead of Glance's default error UI.
     */
    override fun onCompositionError(context: Context, glanceId: GlanceId, appWidgetId: Int, throwable: Throwable) {
        AppWidgetManager.getInstance(context)
            .updateAppWidget(appWidgetId, RemoteViews(context.packageName, R.layout.widget_error))
    }

    companion object {
        val SMALL = DpSize(110.dp, 110.dp)
        val WIDE = DpSize(250.dp, 110.dp)
        val LARGE = DpSize(250.dp, 250.dp)
    }
}
