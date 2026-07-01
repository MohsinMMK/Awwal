package com.universal.messenger

import android.app.Application
import androidx.room.Room
import com.universal.messenger.db.UniversalMessengerDatabase
import com.universal.messenger.notifications.AwwalNotificationCenter

class AwwalApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        AwwalNotificationCenter.from(this).ensureChannels()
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

    companion object {
        fun databaseOrNull(context: android.content.Context): UniversalMessengerDatabase? =
            (context.applicationContext as? AwwalApplication)?.database
    }
}