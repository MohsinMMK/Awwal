package com.universal.messenger.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.util.Log
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn

/** Snapshot of the default network as reported by `ConnectivityManager.NetworkCallback`. */
@Immutable
data class NetworkStatus(
    val hasDefaultNetwork: Boolean,
    /** `NET_CAPABILITY_VALIDATED`: actual connectivity, not only setup (`NET_CAPABILITY_INTERNET`). */
    val validated: Boolean,
    /** `NET_CAPABILITY_CAPTIVE_PORTAL`. */
    val captivePortal: Boolean,
    /** `onBlockedStatusChanged` (API 29+); always false on API 26–28. */
    val blocked: Boolean,
    /** `!NET_CAPABILITY_NOT_METERED`; informational only. */
    val metered: Boolean,
    /** `Network.getNetworkHandle()`: identity used to detect default-network switches. */
    val networkHandle: Long?
) {
    val isUsable: Boolean get() = hasDefaultNetwork && !blocked && validated

    companion object {
        /** Optimistic default before the first callback, so cold start never flashes "offline". */
        val Unknown = NetworkStatus(
            hasDefaultNetwork = true,
            validated = true,
            captivePortal = false,
            blocked = false,
            metered = false,
            networkHandle = null
        )
        val Disconnected = NetworkStatus(
            hasDefaultNetwork = false,
            validated = false,
            captivePortal = false,
            blocked = false,
            metered = false,
            networkHandle = null
        )
    }
}

interface ConnectivityObserver {
    val status: StateFlow<NetworkStatus>

    suspend fun awaitUsable() {
        status.first { it.isUsable }
    }

    /** Default for JVM tests and callers without a Context: always online. */
    object AlwaysOnline : ConnectivityObserver {
        override val status: StateFlow<NetworkStatus> = MutableStateFlow(NetworkStatus.Unknown).asStateFlow()
    }
}

/**
 * Default-network observer following "Read network state"
 * (https://developer.android.com/develop/connectivity/network-ops/reading-network-state):
 * `registerDefaultNetworkCallback` instead of polling or the deprecated `CONNECTIVITY_ACTION`,
 * callback arguments only (no synchronous `getNetworkCapabilities` inside callbacks), one
 * registration per active subscription, unregistered when no longer collected.
 */
class AndroidConnectivityObserver(
    context: Context,
    scope: CoroutineScope,
    started: SharingStarted = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS)
) : ConnectivityObserver {
    private val connectivityManager: ConnectivityManager? =
        context.applicationContext.getSystemService(ConnectivityManager::class.java)

    override val status: StateFlow<NetworkStatus> = callbackFlow {
        val cm = connectivityManager
        if (cm == null) {
            trySend(NetworkStatus.Unknown)
            close()
            awaitClose { }
            return@callbackFlow
        }
        // Synchronous snapshot outside callbacks is allowed and avoids waiting for the first one.
        var current = snapshot(cm)
        trySend(current)
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                // API 26+: onCapabilitiesChanged follows immediately; emitting here would flash
                // an unvalidated state.
                current = current.copy(hasDefaultNetwork = true, networkHandle = network.networkHandle)
            }

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                current = current.copy(
                    hasDefaultNetwork = true,
                    networkHandle = network.networkHandle,
                    validated = networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
                    captivePortal = networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL),
                    metered = !networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
                )
                trySend(current)
            }

            override fun onBlockedStatusChanged(network: Network, blocked: Boolean) {
                current = current.copy(blocked = blocked)
                trySend(current)
            }

            override fun onLost(network: Network) {
                current = NetworkStatus.Disconnected
                trySend(current)
            }
        }
        try {
            cm.registerDefaultNetworkCallback(callback)
        } catch (error: RuntimeException) {
            // Too many callbacks for this app (limit 100): degrade to the snapshot only.
            Log.w(TAG, "Unable to register default network callback", error)
            close()
            awaitClose { }
            return@callbackFlow
        }
        awaitClose { runCatching { cm.unregisterNetworkCallback(callback) } }
    }
        .distinctUntilChanged()
        .stateIn(scope, started, NetworkStatus.Unknown)

    private fun snapshot(cm: ConnectivityManager): NetworkStatus {
        val network = cm.activeNetwork ?: return NetworkStatus.Disconnected
        val caps = cm.getNetworkCapabilities(network) ?: return NetworkStatus.Unknown.copy(
            networkHandle = network.networkHandle
        )
        return NetworkStatus(
            hasDefaultNetwork = true,
            validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
            captivePortal = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL),
            blocked = false,
            metered = !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED),
            networkHandle = network.networkHandle
        )
    }

    companion object {
        private const val TAG = "ConnectivityObserver"
        const val STOP_TIMEOUT_MILLIS = 5_000L
    }
}
