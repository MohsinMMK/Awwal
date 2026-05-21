package com.universal.messenger.db

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [ChatMessageEntity::class, ThoughtEntity::class, AgentEntity::class],
    version = 2,
    exportSchema = false
)
abstract class UniversalMessengerDatabase : RoomDatabase() {
    abstract fun chatDao(): ChatDao
}
