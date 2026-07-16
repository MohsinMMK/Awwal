package com.universal.messenger.updater

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class UpdateFeedClientTest {
    @Test
    fun acceptsOnlySuccessfulBoundedResponse() = runTest {
        val engine = MockEngine {
            respond("signed-envelope", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
        }

        assertEquals("signed-envelope", UpdateFeedClient(FEED_URL, engine).fetch())
    }

    @Test
    fun rejectsRedirectsAndOversizedFeeds() {
        assertThrows(IllegalArgumentException::class.java) {
            runTest {
                UpdateFeedClient(FEED_URL, MockEngine {
                    respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "https://evil.example/feed"))
                }).fetch()
            }
        }
        assertThrows(IllegalArgumentException::class.java) {
            runTest {
                UpdateFeedClient(FEED_URL, MockEngine {
                    respond("x".repeat(129 * 1024), HttpStatusCode.OK)
                }).fetch()
            }
        }
    }

    @Test
    fun rejectsUnapprovedFeedOriginBeforeNetworking() {
        assertThrows(IllegalArgumentException::class.java) {
            UpdateFeedClient("https://evil.example/v1/android/stable.json", MockEngine { error("unused") })
        }
    }

    companion object {
        private const val FEED_URL = "https://updates.awwal.khanect.com/v1/android/stable.json"
    }
}
