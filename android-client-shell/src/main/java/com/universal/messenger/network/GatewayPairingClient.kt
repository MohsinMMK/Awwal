package com.universal.messenger.network

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.call.body
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class GatewayIdentityDto(
    val gatewayId: String,
    val apiVersion: String = "",
    val pairing: Boolean = false,
    val localRecovery: Boolean = false,
    val cloudIssuer: String = ""
)

@Serializable
data class GatewayExchangeRequest(
    val grant: String,
    val label: String
)

@Serializable
data class GatewayMigrationRequest(
    val deviceId: String,
    val label: String
)

@Serializable
data class GatewayCredentialBundle(
    val gatewayId: String,
    val gatewayUrl: String,
    val deviceId: String,
    val deviceToken: String,
    val scopes: List<String> = emptyList(),
    val agentId: String = "hermes",
    val connectHermes: Boolean = true
)

class GatewayPairingClient(
    json: Json = Json { ignoreUnknownKeys = true },
    engine: HttpClientEngine? = null
) {
    private val configure: HttpClientConfig<*>.() -> Unit = {
        expectSuccess = true
        followRedirects = false
        install(ContentNegotiation) { json(json) }
    }

    // `HttpClient(OkHttp)` owns its engine, so close() also releases its threads and sockets.
    private val client = engine?.let { HttpClient(it, configure) } ?: HttpClient(OkHttp) { configure() }

    fun close() = client.close()

    suspend fun identity(gatewayUrl: String): GatewayIdentityDto {
        val origin = exactOrigin(gatewayUrl)
        return client.get("$origin/.well-known/awwal-gateway").body()
    }

    suspend fun exchange(
        gatewayUrl: String,
        grant: String,
        label: String
    ): GatewayCredentialBundle {
        val origin = exactOrigin(gatewayUrl)
        return client.post("$origin/api/setup/exchange") {
            contentType(ContentType.Application.Json)
            setBody(GatewayExchangeRequest(grant, label))
        }.body<GatewayCredentialBundle>().also { requireBundle(origin, it) }
    }

    suspend fun migrateLegacy(
        gatewayUrl: String,
        operatorCredential: String,
        deviceId: String,
        label: String
    ): GatewayCredentialBundle {
        val origin = exactOrigin(gatewayUrl)
        return client.post("$origin/api/setup/migrate-device") {
            bearerAuth(operatorCredential)
            contentType(ContentType.Application.Json)
            setBody(GatewayMigrationRequest(deviceId, label))
        }.body<GatewayCredentialBundle>().also { requireBundle(origin, it) }
    }

    suspend fun verify(bundle: GatewayCredentialBundle): Boolean {
        val origin = exactOrigin(bundle.gatewayUrl)
        val identity = identity(origin)
        if (identity.gatewayId != bundle.gatewayId) return false
        return runCatching {
            client.get("$origin/api/setup/discover") {
                bearerAuth(bundle.deviceToken)
            }.body<SetupDiscoverResponse>()
            true
        }.getOrDefault(false)
    }

    private fun exactOrigin(value: String): String = GatewayUrlPolicy.normalizeBaseUrl(value)
        ?: throw IllegalArgumentException("Gateway must use HTTPS (or an approved local development host).")

    private fun requireBundle(origin: String, bundle: GatewayCredentialBundle) {
        require(bundle.gatewayId.isNotBlank() && bundle.deviceId.isNotBlank())
        require(bundle.deviceToken.startsWith("awd_") && bundle.deviceToken.length >= 40)
        require(exactOrigin(bundle.gatewayUrl) == origin) {
            "Gateway credential response changed origin."
        }
    }
}
