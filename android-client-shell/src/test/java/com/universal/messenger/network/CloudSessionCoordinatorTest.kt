package com.universal.messenger.network

import com.universal.messenger.prefs.StoredCloudSession
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.ClientRequestException
import io.ktor.client.request.get
import io.ktor.http.HttpStatusCode
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class CloudSessionCoordinatorTest {
    private val initial = StoredCloudSession("old-access", "old-refresh", 1_000_000L, "account", "owner@example.com", "Owner")
    private fun refreshed() = CloudSessionDto("new-access", "new-refresh", 900, 1_000_000L, CloudAccountDto("account", "owner@example.com", "Owner"))

    @Test
    fun concurrentExpiredRequestsRotateRefreshTokenOnce() = runTest {
        var refreshCount = 0
        var saved: StoredCloudSession? = initial
        // Concurrent calls after a restored session expires coalesce refreshes.
        var clock = 1000L
        val live = CloudSessionCoordinator({ initial }, { saved = it }, {}, {
            refreshCount++
            delay(10)
            refreshed()
        }, now = { clock })
        live.restore()
        val countBefore = refreshCount
        clock = 1_000_000L
        val tokens = List(8) { async { live.withSession { it.accessToken } } }.awaitAll()
        assertTrue(tokens.all { it == "new-access" })
        assertEquals(countBefore + 1, refreshCount)
        assertEquals("new-refresh", saved!!.refreshToken)
    }

    @Test
    fun offlineAndCancellationPreserveStoredLogin() = runTest {
        for (failure in listOf(IOException("offline"), CancellationException("cancelled"))) {
            var cleared = false
            val coordinator = CloudSessionCoordinator({ initial }, {}, { cleared = true }, { throw failure })
            try {
                coordinator.restore()
                fail("Expected refresh failure")
            } catch (error: Exception) {
                assertSame(failure, error)
            }
            assertFalse(cleared)
            assertEquals(initial, coordinator.current)
        }
    }

    @Test
    fun rejectedRefreshClearsLogin() = runTest {
        val client = HttpClient(MockEngine { respond("denied", HttpStatusCode.Unauthorized) })
        var cleared = false
        val coordinator = CloudSessionCoordinator({ initial }, {}, { cleared = true }, {
            throw ClientRequestException(client.get("https://cloud.test/refresh"), "denied")
        })
        try {
            coordinator.restore()
            fail("Expected refresh rejection")
        } catch (_: ClientRequestException) {
            assertTrue(cleared)
            assertNull(coordinator.current)
        } finally { client.close() }
    }

    @Test
    fun unauthorizedAccessRefreshesAndRetriesOnlyOnce() = runTest {
        val client = HttpClient(MockEngine { respond("denied", HttpStatusCode.Unauthorized) })
        val denied = ClientRequestException(client.get("https://cloud.test/request"), "denied")
        var refreshCount = 0
        val coordinator = CloudSessionCoordinator({ initial }, {}, {}, {
            refreshCount++
            refreshed().copy(accessToken = "access-$refreshCount")
        }, now = { 1000L })
        coordinator.restore()
        var calls = 0
        val result = coordinator.withSession { stored ->
            calls++
            if (calls == 1) throw denied
            stored.accessToken
        }
        assertEquals("access-2", result)
        assertEquals(2, calls)
        assertEquals(2, refreshCount)
        calls = 0
        try {
            coordinator.withSession { calls++; throw denied }
            fail("Repeated unauthorized access must fail")
        } catch (_: ClientRequestException) {
            assertEquals(2, calls)
        } finally { client.close() }
    }
    @Test
    fun supersededAccountRequestNeverRetriesWithReplacementCredentials() = runTest {
        val client = HttpClient(MockEngine { respond("denied", HttpStatusCode.Unauthorized) })
        val denied = ClientRequestException(client.get("https://cloud.test/request"), "denied")
        val coordinator = CloudSessionCoordinator({ initial }, {}, {}, { refreshed() }, now = { 1000L })
        coordinator.restore()
        var calls = 0
        try {
            coordinator.withSession {
                calls++
                coordinator.accept(refreshed().copy(account = CloudAccountDto("replacement", "other@example.com")))
                throw denied
            }
            fail("A superseded account operation must fail")
        } catch (error: IllegalStateException) {
            assertTrue(error.message!!.contains("session changed"))
            assertEquals(1, calls)
        } finally { client.close() }
    }

    @Test
    fun rejectedRefreshInvalidatesAlreadyRunningRequests() = runTest {
        val client = HttpClient(MockEngine { respond("denied", HttpStatusCode.Unauthorized) })
        val denied = ClientRequestException(client.get("https://cloud.test/refresh"), "denied")
        val coordinator = CloudSessionCoordinator({ initial }, {}, {}, { throw denied }, now = { 1000L })
        coordinator.accept(refreshed())
        val started = CompletableDeferred<Unit>()
        val resume = CompletableDeferred<Unit>()
        val inFlight = async {
            runCatching {
                coordinator.withSession {
                    started.complete(Unit)
                    resume.await()
                    "stale response"
                }
            }
        }
        try {
            started.await()
            try {
                coordinator.withSession<String> { throw denied }
                fail("Refresh must reject the revoked session")
            } catch (_: ClientRequestException) {
                assertNull(coordinator.current)
            }
            resume.complete(Unit)
            assertTrue(inFlight.await().exceptionOrNull() is IllegalStateException)
        } finally { client.close() }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test
    fun cancellationAfterCredentialWriteKeepsMemoryAndStorageConsistent() = runTest {
        val written = CompletableDeferred<Unit>()
        var saved: StoredCloudSession? = null
        val coordinator = CloudSessionCoordinator({ initial }, {
            saved = it
            written.complete(Unit)
            delay(100)
        }, {}, { refreshed() }, now = { 1000L })
        val acceptance = async { coordinator.accept(refreshed()) }
        written.await()
        acceptance.cancel()
        advanceUntilIdle()
        assertEquals(saved, coordinator.current)
        assertEquals("new-refresh", coordinator.current?.refreshToken)
    }

}
