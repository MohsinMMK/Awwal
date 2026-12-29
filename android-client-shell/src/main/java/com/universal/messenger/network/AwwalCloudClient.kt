package com.universal.messenger.network

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.call.body
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class CloudAccountDto(
    val accountId: String,
    val email: String,
    val displayName: String = ""
)

@Serializable
data class CloudSessionDto(
    val accessToken: String,
    val refreshToken: String,
    val accessExpiresIn: Long,
    val refreshExpiresAt: Long,
    val account: CloudAccountDto
)

@Serializable
data class EmailStartRequest(val email: String, val state: String)

@Serializable
data class EmailStartResponse(val accepted: Boolean, val expiresAt: Long? = null)

@Serializable
data class EmailCompleteRequest(val token: String, val state: String)

@Serializable
data class GoogleAuthRequest(val idToken: String, val nonce: String)

@Serializable
data class RefreshRequest(val refreshToken: String)

@Serializable
data class InstallationRequest(
    val domain: String,
    val mode: String
)

@Serializable
data class InstallationDto(
    val installationId: String,
    val domain: String,
    val mode: String,
    val state: String,
    val errorCode: String = "",
    val gatewayId: String = "",
    val expiresAt: Long,
    val updatedAt: String,
    val command: String = ""
)

@Serializable
data class GatewaySummaryDto(
    val gatewayId: String,
    val domain: String,
    val publicBaseUrl: String,
    val version: String = "",
    val readiness: String,
    val errorCode: String = "",
    val lastSeenAt: String? = null
)

@Serializable
data class GatewayListResponse(val gateways: List<GatewaySummaryDto> = emptyList())

@Serializable
data class PairingGrantRequest(val deviceId: String, val deviceLabel: String)

@Serializable
data class PairingGrantDto(
    val grant: String,
    val expiresAt: Long,
    val gatewayUrl: String,
    val gatewayId: String
)

class AwwalCloudClient(
    baseUrl: String,
    json: Json = Json { ignoreUnknownKeys = true },
    engine: HttpClientEngine? = null
) {
    private val origin = GatewayUrlPolicy.normalizeBaseUrl(baseUrl)
        ?: throw IllegalArgumentException("Awwal Cloud must use an HTTPS origin.")
    private val configure: HttpClientConfig<*>.() -> Unit = {
        expectSuccess = true
        followRedirects = false
        install(ContentNegotiation) { json(json) }
    }

    // `HttpClient(OkHttp)` owns its engine, so close() also releases its threads and sockets.
    private val client = engine?.let { HttpClient(it, configure) } ?: HttpClient(OkHttp) { configure() }

    fun close() = client.close()

    suspend fun startEmail(email: String, state: String): EmailStartResponse =
        client.post("$origin/v1/auth/email/start") {
            contentType(ContentType.Application.Json)
            setBody(EmailStartRequest(email.trim(), state))
        }.body()

    suspend fun completeEmail(token: String, state: String): CloudSessionDto =
        client.post("$origin/v1/auth/email/complete") {
            contentType(ContentType.Application.Json)
            setBody(EmailCompleteRequest(token, state))
        }.body()

    suspend fun signInWithGoogle(idToken: String, nonce: String): CloudSessionDto =
        client.post("$origin/v1/auth/google") {
            contentType(ContentType.Application.Json)
            setBody(GoogleAuthRequest(idToken, nonce))
        }.body()

    suspend fun refresh(refreshToken: String): CloudSessionDto =
        client.post("$origin/v1/auth/refresh") {
            contentType(ContentType.Application.Json)
            setBody(RefreshRequest(refreshToken))
        }.body()

    suspend fun logout(refreshToken: String) {
        client.post("$origin/v1/auth/logout") {
            contentType(ContentType.Application.Json)
            setBody(RefreshRequest(refreshToken))
        }
    }

    suspend fun createInstallation(
        accessToken: String,
        request: InstallationRequest
    ): InstallationDto = client.post("$origin/v1/installations") {
        bearerAuth(accessToken)
        contentType(ContentType.Application.Json)
        setBody(request)
    }.body()

    suspend fun installation(accessToken: String, installationId: String): InstallationDto =
        client.get("$origin/v1/installations/$installationId") {
            bearerAuth(accessToken)
        }.body()

    suspend fun gateways(accessToken: String): List<GatewaySummaryDto> =
        client.get("$origin/v1/gateways") { bearerAuth(accessToken) }
            .body<GatewayListResponse>().gateways

    suspend fun pairingGrant(
        accessToken: String,
        gatewayId: String,
        request: PairingGrantRequest
    ): PairingGrantDto = client.post("$origin/v1/gateways/$gatewayId/pairing-grants") {
        bearerAuth(accessToken)
        contentType(ContentType.Application.Json)
        setBody(request)
    }.body()

    suspend fun unclaim(accessToken: String, gatewayId: String) {
        client.delete("$origin/v1/gateways/$gatewayId") { bearerAuth(accessToken) }
    }
}
