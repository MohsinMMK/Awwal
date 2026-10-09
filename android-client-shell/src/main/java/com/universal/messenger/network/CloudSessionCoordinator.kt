package com.universal.messenger.network

import com.universal.messenger.prefs.StoredCloudSession
import io.ktor.client.plugins.ClientRequestException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Serializes rotating refresh credentials and preserves login during transient outages. */
class CloudSessionCoordinator(
    private val read: suspend () -> StoredCloudSession?,
    private val save: suspend (StoredCloudSession) -> Unit,
    private val clear: suspend () -> Unit,
    private val refresh: suspend (String) -> CloudSessionDto,
    private val now: () -> Long = System::currentTimeMillis
) {
    private val mutex = Mutex()
    private var generation = 0L
    var current: StoredCloudSession? = null
        private set

    suspend fun restore(): StoredCloudSession? = mutex.withLock {
        generation++
        current = read()
        current?.let { refreshLocked(it) }
    }

    suspend fun accept(value: CloudSessionDto): StoredCloudSession = mutex.withLock {
        generation++
        saveLocked(value)
    }

    suspend fun signOut() = mutex.withLock {
        generation++
        clearLocked()
    }

    suspend fun <T> withSession(request: suspend (StoredCloudSession) -> T): T {
        val observed = validSession()
        return try {
            val result = request(observed.first)
            mutex.withLock { check(generation == observed.second) { "Account session changed. Try again." } }
            result
        } catch (error: ClientRequestException) {
            if (error.response.status.value != 401) throw error
            // Another request may already have rotated this credential while we waited.
            val refreshed = mutex.withLock {
                check(generation == observed.second) { "Account session changed. Try again." }
                val latest = requireCurrent()
                if (latest.accessToken != observed.first.accessToken) latest else refreshLocked(latest)
            }
            val result = request(refreshed)
            mutex.withLock { check(generation == observed.second) { "Account session changed. Try again." } }
            result
        }
    }

    private suspend fun validSession(): Pair<StoredCloudSession, Long> = mutex.withLock {
        val latest = requireCurrent()
        val valid = if (latest.accessExpiresAt > now() + 30_000L) latest else refreshLocked(latest)
        valid to generation
    }

    private fun requireCurrent(): StoredCloudSession = current
        ?: throw IllegalStateException("Sign in to Awwal before continuing setup.")

    private suspend fun refreshLocked(value: StoredCloudSession): StoredCloudSession = try {
        saveLocked(refresh(value.refreshToken))
    } catch (error: ClientRequestException) {
        if (error.response.status.value in setOf(401, 403)) {
            generation++
            clearLocked()
        }
        throw error
    }

    private suspend fun clearLocked() = withContext(NonCancellable) {
        clear()
        current = null
    }

    private suspend fun saveLocked(value: CloudSessionDto): StoredCloudSession {
        val stored = StoredCloudSession(
            accessToken = value.accessToken,
            refreshToken = value.refreshToken,
            refreshExpiresAt = value.refreshExpiresAt,
            accountId = value.account.accountId,
            email = value.account.email,
            displayName = value.account.displayName,
            accessExpiresAt = now() + value.accessExpiresIn * 1000L
        )
        withContext(NonCancellable) {
            save(stored)
            current = stored
        }
        return stored
    }
}
