package com.universal.messenger.widget

import android.content.Context
import android.content.Intent
import android.os.Build
import android.text.format.DateUtils
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.components.CircleIconButton
import androidx.glance.appwidget.components.FilledButton
import androidx.glance.appwidget.components.Scaffold
import androidx.glance.appwidget.components.TitleBar
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.semantics.testTag
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import com.universal.messenger.MainActivity
import com.universal.messenger.R
import com.universal.messenger.conversations.ConversationLaunchIntents
import com.universal.messenger.conversations.LaunchSource
import com.universal.messenger.conversations.WidgetRow
import com.universal.messenger.conversations.WidgetState

/** Test tags of the T4-F3 widget (Glance semantics). */
object ConversationsWidgetTags {
    const val NEW_CHAT = "widget_new_chat"
    const val MESSAGE = "widget_message"
    const val ACTION = "widget_action"
    fun row(row: WidgetRow) = "widget_row_${row.key.shortcutId}"
}

/**
 * T4-F3 widget UI, stateless so `runGlanceAppWidgetUnitTest` can render it. Glance cannot use app
 * fonts, so system text uses M3-equivalent sizes (titleSmall 14sp Medium, bodySmall 12sp).
 */
@Composable
fun ConversationsWidgetContent(state: WidgetState, nowMillis: Long = System.currentTimeMillis()) {
    val context = LocalContext.current
    Scaffold(
        titleBar = {
            TitleBar(
                startIcon = ImageProvider(R.drawable.ic_forum),
                title = context.getString(R.string.widget_conversations_label),
                iconColor = GlanceTheme.colors.primary,
                actions = {
                    CircleIconButton(
                        imageProvider = ImageProvider(R.drawable.ic_add_comment),
                        contentDescription = context.getString(R.string.widget_new_chat),
                        onClick = actionStartActivity(ConversationLaunchIntents.newChat(context, LaunchSource.WIDGET)),
                        backgroundColor = null,
                        contentColor = GlanceTheme.colors.primary,
                        modifier = GlanceModifier.semantics { testTag = ConversationsWidgetTags.NEW_CHAT }
                    )
                }
            )
        },
        backgroundColor = GlanceTheme.colors.widgetBackground,
        // The system widget radius exists on Android 12+; older launchers clip with their own frame.
        modifier = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            GlanceModifier.cornerRadius(android.R.dimen.system_app_widget_background_radius)
        } else {
            GlanceModifier
        }
    ) {
        when (state) {
            // The host shows @layout/glance_default_loading_layout until the first composition.
            WidgetState.Loading -> Box(modifier = GlanceModifier.fillMaxSize()) {}
            WidgetState.NotConnected -> WidgetMessage(
                message = context.getString(R.string.widget_not_connected),
                actionLabel = context.getString(R.string.widget_open_awwal),
                action = actionStartActivity(openAppIntent(context))
            )
            WidgetState.Empty -> WidgetMessage(
                message = context.getString(R.string.widget_empty),
                actionLabel = context.getString(R.string.widget_new_chat),
                action = actionStartActivity(ConversationLaunchIntents.newChat(context, LaunchSource.WIDGET))
            )
            WidgetState.Error -> WidgetMessage(
                message = context.getString(R.string.widget_error),
                actionLabel = context.getString(R.string.widget_open_awwal),
                action = actionStartActivity(openAppIntent(context))
            )
            is WidgetState.Content -> {
                // Narrow (2-cell) widgets drop the preview line to keep two rows visible.
                val showPreviews = state.showPreviews && LocalSize.current.width >= PREVIEW_MIN_WIDTH
                LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
                    items(state.rows, itemId = { it.key.shortcutId.hashCode().toLong() }) { row ->
                        Box(modifier = GlanceModifier.fillMaxWidth().padding(bottom = 4.dp)) {
                            ConversationRow(row, showPreviews, nowMillis)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ConversationRow(row: WidgetRow, showPreview: Boolean, nowMillis: Long) {
    val context = LocalContext.current
    val unread = row.unreadCount > 0
    val onTitle = if (unread) GlanceTheme.colors.onSecondaryContainer else GlanceTheme.colors.onSurface
    val onRow = if (unread) GlanceTheme.colors.onSecondaryContainer else GlanceTheme.colors.onSurfaceVariant
    val relativeTime = relativeTime(row.lastActivityAt, nowMillis)
    val description = rowDescription(context, row, relativeTime)
    // Glance has no heightIn(): two text lines plus 10dp vertical padding give ≥ 56dp, and no fixed
    // height means a 200% font scale grows the row instead of clipping it.
    Column(
        modifier = GlanceModifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .background(if (unread) GlanceTheme.colors.secondaryContainer else GlanceTheme.colors.surfaceVariant)
            .cornerRadius(12.dp)
            .clickable(actionStartActivity(ConversationLaunchIntents.openConversation(context, row.key, LaunchSource.WIDGET)))
            .semantics {
                contentDescription = description
                testTag = ConversationsWidgetTags.row(row)
            }
    ) {
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = row.title,
                maxLines = 1,
                style = TextStyle(fontWeight = FontWeight.Medium, fontSize = 14.sp, color = onTitle),
                modifier = GlanceModifier.defaultWeight()
            )
            if (unread) {
                Spacer(modifier = GlanceModifier.width(6.dp))
                Box(
                    modifier = GlanceModifier
                        .size(8.dp)
                        .background(GlanceTheme.colors.primary)
                        .cornerRadius(4.dp)
                ) {}
                Spacer(modifier = GlanceModifier.width(4.dp))
                Text(
                    text = row.unreadCount.toString(),
                    style = TextStyle(fontWeight = FontWeight.Bold, fontSize = 12.sp, color = onTitle)
                )
            }
        }
        Text(
            text = context.getString(R.string.widget_row_meta, row.agentName, relativeTime),
            maxLines = 1,
            style = TextStyle(fontSize = 12.sp, color = onRow)
        )
        if (showPreview && row.preview.isNotBlank()) {
            Text(text = row.preview, maxLines = 1, style = TextStyle(fontSize = 12.sp, color = onRow))
        }
    }
}

@Composable
fun WidgetMessage(message: String, actionLabel: String, action: Action) {
    Column(
        modifier = GlanceModifier.fillMaxSize().padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = message,
            style = TextStyle(fontSize = 14.sp, color = GlanceTheme.colors.onSurface, textAlign = TextAlign.Center),
            modifier = GlanceModifier.semantics { testTag = ConversationsWidgetTags.MESSAGE }
        )
        Spacer(modifier = GlanceModifier.height(8.dp))
        FilledButton(
            text = actionLabel,
            onClick = action,
            modifier = GlanceModifier.semantics { testTag = ConversationsWidgetTags.ACTION }
        )
    }
}

private val PREVIEW_MIN_WIDTH = 180.dp

internal fun relativeTime(timestamp: Long, nowMillis: Long): String =
    DateUtils.getRelativeTimeSpanString(timestamp, nowMillis, DateUtils.MINUTE_IN_MILLIS).toString()

/** "Deploy plan, Hermes, 5 minutes ago, 2 unread". */
internal fun rowDescription(context: Context, row: WidgetRow, relativeTime: String): String {
    val base = context.getString(R.string.widget_row_description, row.title, row.agentName, relativeTime)
    if (row.unreadCount <= 0) return base
    return base + ", " + context.resources.getQuantityString(R.plurals.widget_unread_count, row.unreadCount, row.unreadCount)
}

/** Explicit launch of the app (no trampoline, per the Glance user-interaction guide). */
internal fun openAppIntent(context: Context): Intent =
    Intent(context, MainActivity::class.java)
        .setAction(Intent.ACTION_MAIN)
        .addCategory(Intent.CATEGORY_LAUNCHER)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
