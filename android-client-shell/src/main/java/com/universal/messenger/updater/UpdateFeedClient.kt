package com.universal.messenger.updater

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentLength
import io.ktor.utils.io.readAvailable
import java.io.ByteArrayOutputStream

class UpdateFeedClient(
    private val feedUrl: String,
    engine: HttpClientEngine? = null
) : AutoCloseable {
    private val configure: HttpClientConfig<*>.() -> Unit = {
        expectSuccess = false
        followRedirects = false
    }

    // `HttpClient(OkHttp)` owns its engine, so close() also releases its threads and sockets.
    private val client = engine?.let { HttpClient(it, configure) } ?: HttpClient(OkHttp) { configure() }

    init {
        require(UpdateFeedVerifier.isAllowedFeedUrl(feedUrl)) { "Awwal update feed must use the approved HTTPS origin." }
    }

    suspend fun fetch(): String {
        val response = client.get(feedUrl)
        require(response.status == HttpStatusCode.OK) { "Update service returned ${response.status.value}." }
        response.contentLength()?.let { declaredLength ->
            require(declaredLength <= MAX_FEED_BYTES) { "Update feed is too large." }
        }
        val channel = response.bodyAsChannel()
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        while (true) {
            val read = channel.readAvailable(buffer)
            if (read < 0) break
            if (read == 0) continue
            require(output.size() + read <= MAX_FEED_BYTES) { "Update feed is too large." }
            output.write(buffer, 0, read)
        }
        return output.toString(Charsets.UTF_8.name())
    }

    override fun close() = client.close()

    companion object {
        private const val MAX_FEED_BYTES = 128 * 1024
    }
}
