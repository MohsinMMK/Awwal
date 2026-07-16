package com.universal.messenger.updater

import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode

class UpdateFeedClient(
    private val feedUrl: String,
    engine: HttpClientEngine = OkHttp.create()
) {
    private val client = HttpClient(engine) {
        expectSuccess = false
        followRedirects = false
    }

    init {
        require(UpdateFeedVerifier.isAllowedFeedUrl(feedUrl)) { "Awwal update feed must use the approved HTTPS origin." }
    }

    suspend fun fetch(): String {
        val response = client.get(feedUrl)
        require(response.status == HttpStatusCode.OK) { "Update service returned ${response.status.value}." }
        return response.bodyAsText().also {
            require(it.toByteArray().size <= MAX_FEED_BYTES) { "Update feed is too large." }
        }
    }

    companion object {
        private const val MAX_FEED_BYTES = 128 * 1024
    }
}
