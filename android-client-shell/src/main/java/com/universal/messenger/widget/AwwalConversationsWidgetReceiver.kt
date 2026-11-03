package com.universal.messenger.widget

import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver

/** T4-F3 "Awwal chats" widget provider (exported for the AppWidget host, per the Glance guide). */
class AwwalConversationsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = AwwalConversationsWidget()
}
