package com.universal.messenger

import android.app.Application
import androidx.room.Room
import com.universal.messenger.network.AndroidConnectivityObserver
import com.universal.messenger.network.ConnectivityObserver
import com.universal.messenger.db.UniversalMessengerDatabase
import com.universal.messenger.notifications.AwwalNotificationCenter
import com.universal.messenger.conversations.ConversationSurfaces

class AwwalApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        AwwalNotificationCenter.from(this).ensureChannels()
    }

    /** Process-wide scope for app singletons such as the connectivity observer. */
    val applicationScope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default
    )

    /** Single default-network observer shared by the ViewModel and workers (T6-F3). */
    val connectivityObserver: ConnectivityObserver by lazy {
        AndroidConnectivityObserver(this, applicationScope)
    }

    val database: UniversalMessengerDatabase by lazy {
        Room.databaseBuilder(
            applicationContext,
            UniversalMessengerDatabase::class.java,
            "universal_messenger.db"
        )
            .addMigrations(*UniversalMessengerDatabase.ALL_MIGRATIONS)
            .build()
    }

    /**
     * T4 coordinator for conversation notifications, shortcuts and the widget. Lazy and with no
     * observers started in [onCreate], so receivers, the widget and tests start cheaply.
     */
    val conversationSurfaces: ConversationSurfaces by lazy {
        ConversationSurfaces(this, { database.chatDao() })
    }

    companion object {
        fun conversationSurfacesOrNull(context: android.content.Context): ConversationSurfaces? =
            (context.applicationContext as? AwwalApplication)?.conversationSurfaces

        fun databaseOrNull(context: android.content.Context): UniversalMessengerDatabase? =
            (context.applicationContext as? AwwalApplication)?.database

        fun connectivityObserverOrNull(context: android.content.Context): ConnectivityObserver? =
            (context.applicationContext as? AwwalApplication)?.connectivityObserver
    }
}