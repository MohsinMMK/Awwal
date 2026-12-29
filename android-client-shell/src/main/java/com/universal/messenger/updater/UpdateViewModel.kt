package com.universal.messenger.updater

import android.app.Application
import android.content.Intent
import android.provider.Settings
import android.annotation.SuppressLint
import androidx.lifecycle.AndroidViewModel
import androidx.core.net.toUri
import androidx.lifecycle.viewModelScope
import com.universal.messenger.BuildConfig
import com.universal.messenger.R
import java.io.File
import java.time.Instant
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@SuppressLint("StaticFieldLeak") // Every retained context below is application-scoped by AndroidViewModel.
class UpdateViewModel(application: Application) : AndroidViewModel(application) {
    private val context = application.applicationContext
    private val preferences = UpdatePreferences(context)
    private val downloader = AndroidUpdateDownloader(context)
    private val installer = AndroidUpdateInstaller(context)
    private val installStatus = UpdateInstallStatusStore(context)
    private val feedClient = UpdateFeedClient(BuildConfig.AWWAL_UPDATE_FEED_URL)
    private val verifier = UpdateFeedVerifier(
        mapOf(UPDATE_KEY_ID to context.resources.openRawResource(R.raw.awwal_update_signing_public).bufferedReader().use { it.readText() })
    )

    private val _state = MutableStateFlow(UpdateUiState())
    val state: StateFlow<UpdateUiState> = _state.asStateFlow()
    private val _effects = MutableSharedFlow<UpdateEffect>(extraBufferCapacity = 2)
    val effects: SharedFlow<UpdateEffect> = _effects.asSharedFlow()

    private var foreground = false
    private var activeRun = false
    private var pollJob: Job? = null
    private var installJob: Job? = null
    private var verificationInProgress = false

    init {
        viewModelScope.launch {
            state.collect { current ->
                UpdateRunGate.blockReason = if (current.blocksNewRuns) {
                    "Update Awwal before starting another agent run."
                } else null
            }
        }
        viewModelScope.launch {
            restore(preferences.state.first())
        }
    }

    fun handle(action: UpdateAction) {
        when (action) {
            UpdateAction.CheckNow -> check(userInitiated = true)
            UpdateAction.ShowDetails -> _state.value = _state.value.copy(detailsVisible = true)
            UpdateAction.HideDetails -> _state.value = _state.value.copy(detailsVisible = false)
            UpdateAction.Later -> if (_state.value.available?.required != true) {
                _state.value = _state.value.copy(detailsVisible = false)
            }
            UpdateAction.StartUpdate -> startUpdate()
            UpdateAction.Retry -> retry()
        }
    }

    fun onHostResumed(hasActiveRun: Boolean) {
        foreground = true
        activeRun = hasActiveRun
        _state.value = _state.value.copy(installDeferred = hasActiveRun)
        reconcileInstallStatus()
        viewModelScope.launch {
            val stored = preferences.state.first()
            if (stored.downloadId != null) reconcileDownload(stored)
            if (System.currentTimeMillis() - stored.lastCheckedAt >= CHECK_INTERVAL_MS) {
                check(userInitiated = false)
            }
        }
        installIfReady()
    }

    fun onHostPaused() {
        foreground = false
    }

    fun setActiveRun(active: Boolean) {
        activeRun = active
        _state.value = _state.value.copy(installDeferred = active)
        if (!active) installIfReady()
    }

    fun onInstallPermissionResult() {
        if (installer.canRequestInstalls()) enqueueDownload() else {
            fail("Allow Awwal to install updates, then return and try again.")
        }
    }

    private fun check(userInitiated: Boolean) {
        if (_state.value.phase in setOf(
                UpdatePhase.CHECKING,
                UpdatePhase.DOWNLOADING,
                UpdatePhase.VERIFYING,
                UpdatePhase.READY,
                UpdatePhase.INSTALLING
            )
        ) return
        viewModelScope.launch {
            val previous = _state.value
            _state.value = previous.copy(phase = UpdatePhase.CHECKING, error = null)
            runCatching {
                val payload = verifier.verify(feedClient.fetch())
                val installationId = preferences.installationId()
                UpdatePolicy.evaluate(payload, BuildConfig.VERSION_CODE, installationId, Instant.now())
            }.onSuccess { available ->
                val now = System.currentTimeMillis()
                preferences.recordCheck(now)
                if (available == null) {
                    preferences.clearAvailable(now)
                    _state.value = UpdateUiState(
                        phase = UpdatePhase.UP_TO_DATE,
                        detailsVisible = userInitiated,
                        lastCheckedAt = now,
                        installDeferred = activeRun
                    )
                } else {
                    preferences.saveAvailable(available.payload, available.required, now)
                    _state.value = UpdateUiState(
                        phase = UpdatePhase.AVAILABLE,
                        available = available,
                        detailsVisible = userInitiated || available.required,
                        lastCheckedAt = now,
                        installDeferred = activeRun
                    )
                }
            }.onFailure { error ->
                if (userInitiated) fail(error.safeMessage("Could not check for updates."))
                else _state.value = previous
            }
        }
    }

    private fun startUpdate() {
        if (_state.value.available == null) {
            check(userInitiated = true)
            return
        }
        if (_state.value.phase == UpdatePhase.READY) {
            installIfReady()
            return
        }
        if (!installer.canRequestInstalls()) {
            viewModelScope.launch { preferences.savePhase(UpdatePhase.PERMISSION_REQUIRED) }
            _state.value = _state.value.copy(phase = UpdatePhase.PERMISSION_REQUIRED, detailsVisible = true)
            _effects.tryEmit(UpdateEffect.RequestInstallPermission)
            return
        }
        enqueueDownload()
    }

    private fun enqueueDownload() {
        val payload = _state.value.available?.payload ?: return
        if (_state.value.phase in setOf(
                UpdatePhase.DOWNLOADING,
                UpdatePhase.VERIFYING,
                UpdatePhase.READY,
                UpdatePhase.INSTALLING
            )
        ) return
        _state.value = _state.value.copy(
            phase = UpdatePhase.DOWNLOADING,
            progressPercent = 0,
            error = null,
            detailsVisible = true
        )
        viewModelScope.launch {
            runCatching { downloader.enqueue(payload) }
                .onSuccess { (id, file) ->
                    preferences.saveDownload(id, file.absolutePath)
                    _state.value = _state.value.copy(
                        phase = UpdatePhase.DOWNLOADING,
                        progressPercent = 0,
                        error = null,
                        detailsVisible = true
                    )
                    pollDownload(id)
                }
                .onFailure { fail(it.safeMessage("Could not start the update download.")) }
        }
    }

    private fun pollDownload(downloadId: Long) {
        pollJob?.cancel()
        pollJob = viewModelScope.launch {
            while (true) {
                val stored = preferences.state.first()
                if (stored.downloadId != downloadId) return@launch
                val snapshot = downloader.query(downloadId)
                when (snapshot.state) {
                    DownloadSnapshot.State.PENDING,
                    DownloadSnapshot.State.RUNNING,
                    DownloadSnapshot.State.PAUSED -> {
                        preferences.savePhase(UpdatePhase.DOWNLOADING, progress = snapshot.progressPercent)
                        _state.value = _state.value.copy(
                            phase = UpdatePhase.DOWNLOADING,
                            progressPercent = snapshot.progressPercent
                        )
                    }
                    DownloadSnapshot.State.SUCCESSFUL -> {
                        verifyDownloaded(stored)
                        return@launch
                    }
                    DownloadSnapshot.State.FAILED,
                    DownloadSnapshot.State.MISSING -> {
                        fail(snapshot.reason ?: "The update download is no longer available.")
                        return@launch
                    }
                }
                delay(DOWNLOAD_POLL_MS)
            }
        }
    }

    private suspend fun reconcileDownload(stored: StoredUpdateState) {
        val downloadId = stored.downloadId ?: return
        when (downloader.query(downloadId).state) {
            DownloadSnapshot.State.SUCCESSFUL -> verifyDownloaded(stored)
            DownloadSnapshot.State.FAILED,
            DownloadSnapshot.State.MISSING -> fail("The previous update download could not be recovered.")
            else -> pollDownload(downloadId)
        }
    }

    private suspend fun verifyDownloaded(stored: StoredUpdateState) {
        if (verificationInProgress) return
        verificationInProgress = true
        try {
            val available = _state.value.available ?: stored.toAvailableOrNull()
                ?: return fail("Update metadata is missing.")
            val path = stored.downloadPath ?: return fail("Downloaded update path is missing.")
            preferences.savePhase(UpdatePhase.VERIFYING)
            _state.value = _state.value.copy(phase = UpdatePhase.VERIFYING, progressPercent = 100)
            runCatching {
                withContext(Dispatchers.IO) {
                    AwwalApkVerifier.verify(context, File(path), available.payload, BuildConfig.VERSION_CODE)
                }
            }.onSuccess {
                preferences.savePhase(UpdatePhase.READY)
                _state.value = _state.value.copy(
                    phase = UpdatePhase.READY,
                    error = null,
                    installDeferred = activeRun
                )
                installIfReady()
            }.onFailure { error ->
                stored.downloadId?.let(downloader::remove)
                preferences.clearDownload()
                fail(error.safeMessage("Downloaded update could not be verified."))
            }
        } finally {
            verificationInProgress = false
        }
    }

    private fun installIfReady() {
        if (!foreground || _state.value.phase != UpdatePhase.READY) return
        if (activeRun) {
            _state.value = _state.value.copy(installDeferred = true)
            return
        }
        if (installJob?.isActive == true) return
        val available = _state.value.available ?: return
        _state.value = _state.value.copy(installDeferred = false)
        installJob = viewModelScope.launch {
            val stored = preferences.state.first()
            val path = stored.downloadPath ?: return@launch fail("Verified update file is missing.")
            runCatching {
                withContext(Dispatchers.IO) {
                    val verified = AwwalApkVerifier.verify(context, File(path), available.payload, BuildConfig.VERSION_CODE)
                    installer.install(verified)
                }
            }.onSuccess {
                preferences.savePhase(UpdatePhase.INSTALLING)
                _state.value = _state.value.copy(phase = UpdatePhase.INSTALLING, error = null)
            }.onFailure { fail(it.safeMessage("Android could not start the update installation.")) }
        }
    }

    private fun retry() {
        viewModelScope.launch {
            val stored = preferences.state.first()
            stored.downloadId?.let(downloader::remove)
            preferences.clearDownload()
            preferences.savePhase(UpdatePhase.AVAILABLE)
            _state.value = _state.value.copy(phase = UpdatePhase.AVAILABLE, error = null)
            startUpdate()
        }
    }

    private suspend fun restore(stored: StoredUpdateState) {
        withContext(Dispatchers.IO) { downloader.cleanupStaleFiles(stored.downloadPath) }
        val available = stored.toAvailableOrNull()
        if (available != null && BuildConfig.VERSION_CODE >= available.payload.versionCode) {
            stored.downloadId?.let(downloader::remove)
            stored.downloadPath?.let(::File)?.delete()
            preferences.clearAvailable()
            _state.value = UpdateUiState(phase = UpdatePhase.COMPLETED, lastCheckedAt = stored.lastCheckedAt)
            return
        }
        _state.value = UpdateUiState(
            phase = stored.phase,
            available = available,
            progressPercent = stored.progressPercent,
            error = stored.error,
            detailsVisible = available?.required == true,
            lastCheckedAt = stored.lastCheckedAt,
            installDeferred = activeRun
        )
        if (stored.downloadId != null && foreground) reconcileDownload(stored)
        reconcileInstallStatus()
    }

    private fun reconcileInstallStatus() {
        when (val status = installStatus.consume()) {
            null -> Unit
            else -> when (status.status) {
                "success" -> _state.value = UpdateUiState(phase = UpdatePhase.COMPLETED)
                "failed" -> fail(status.message ?: "Android could not install the update.")
                "pending_confirmation" -> _state.value = _state.value.copy(phase = UpdatePhase.INSTALLING)
            }
        }
    }

    override fun onCleared() {
        feedClient.close()
        super.onCleared()
    }

    private fun fail(message: String) {
        viewModelScope.launch { preferences.savePhase(UpdatePhase.FAILED, message) }
        _state.value = _state.value.copy(
            phase = UpdatePhase.FAILED,
            error = message,
            detailsVisible = true
        )
    }

    private fun StoredUpdateState.toAvailableOrNull(): AvailableUpdate? = payloadJson?.let { encoded ->
        runCatching {
            AvailableUpdate(UpdatePreferences.JSON.decodeFromString<UpdateFeedPayload>(encoded), required)
        }.getOrNull()
    }

    private fun Throwable.safeMessage(fallback: String): String = message
        ?.takeIf { it.isNotBlank() }
        ?.take(240)
        ?: fallback

    companion object {
        const val UPDATE_KEY_ID = "awwal-update-2026-01"
        private const val CHECK_INTERVAL_MS = 24L * 60L * 60L * 1000L
        private const val DOWNLOAD_POLL_MS = 1_000L

        fun permissionSettingsIntent(packageName: String): Intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            "package:$packageName".toUri()
        )
    }
}
