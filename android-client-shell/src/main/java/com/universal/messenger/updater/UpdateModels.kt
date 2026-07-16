package com.universal.messenger.updater

import kotlinx.serialization.Serializable

@Serializable
data class UpdateFeedEnvelope(
    val schema: Int,
    val keyId: String,
    val payload: String,
    val signature: String
)

@Serializable
data class UpdateFeedPayload(
    val channel: String,
    val versionCode: Int,
    val versionName: String,
    val minimumSupportedVersion: Int,
    val publishedAt: String,
    val requiredAfter: String? = null,
    val notes: List<String> = emptyList(),
    val rolloutPercent: Int,
    val rolloutSalt: String,
    val apk: UpdateApkMetadata
)

@Serializable
data class UpdateApkMetadata(
    val url: String,
    val size: Long,
    val sha256: String,
    val packageName: String,
    val certificateSha256: String
)

data class AvailableUpdate(
    val payload: UpdateFeedPayload,
    val required: Boolean
)

enum class UpdatePhase {
    IDLE,
    CHECKING,
    UP_TO_DATE,
    AVAILABLE,
    DOWNLOADING,
    VERIFYING,
    PERMISSION_REQUIRED,
    READY,
    INSTALLING,
    COMPLETED,
    FAILED
}

data class UpdateUiState(
    val phase: UpdatePhase = UpdatePhase.IDLE,
    val available: AvailableUpdate? = null,
    val progressPercent: Int? = null,
    val error: String? = null,
    val detailsVisible: Boolean = false,
    val lastCheckedAt: Long = 0L,
    val installDeferred: Boolean = false
) {
    val blocksNewRuns: Boolean
        get() = available?.required == true && phase != UpdatePhase.COMPLETED

    val showBanner: Boolean
        get() = available != null && phase !in setOf(UpdatePhase.COMPLETED, UpdatePhase.UP_TO_DATE)
}

sealed interface UpdateAction {
    data object CheckNow : UpdateAction
    data object ShowDetails : UpdateAction
    data object HideDetails : UpdateAction
    data object Later : UpdateAction
    data object StartUpdate : UpdateAction
    data object Retry : UpdateAction
}

sealed interface UpdateEffect {
    data object RequestInstallPermission : UpdateEffect
}

object UpdateRunGate {
    @Volatile
    var blockReason: String? = null
}
