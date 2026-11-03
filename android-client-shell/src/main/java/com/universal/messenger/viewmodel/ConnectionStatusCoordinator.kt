package com.universal.messenger.viewmodel

import com.universal.messenger.model.ConnectionBannerUi
import com.universal.messenger.network.ConnectivityObserver
import com.universal.messenger.network.NetworkStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Derives the connection banner from the OS default network and the last gateway probe, and
 * triggers recovery once when the network becomes usable again.
 *
 * Priority: no default network or blocked → Offline; not validated → NoInternet(captive);
 * gateway Offline → GatewayUnreachable(host); gateway NeedsReconnect → NeedsReconnect; else Hidden.
 * Offline/NoInternet are shown only after a 1.5 s debounce (validation blips during handoff);
 * every other state, including Hidden, is published at once.
 */
internal class ConnectionStatusCoordinator(
    private val connectivity: ConnectivityObserver,
    private val scope: CoroutineScope,
    private val gatewayStatus: () -> GatewayConnectionStatus,
    private val gatewayHost: () -> String,
    private val onNetworkRegained: () -> Unit,
    private val nowMillis: () -> Long = System::currentTimeMillis,
    private val publish: (ConnectionBannerUi) -> Unit
) {
    private val gatewayStatusFlow = MutableStateFlow(gatewayStatus())
    private var jobs: List<Job> = emptyList()

    fun start() {
        if (jobs.any { it.isActive }) return
        jobs = listOf(
            scope.launch {
                combine(connectivity.status, gatewayStatusFlow) { network, gateway ->
                    derive(network, gateway, gatewayHost())
                }
                    .distinctUntilChanged()
                    .collectLatest { banner ->
                        if (banner is ConnectionBannerUi.Offline || banner is ConnectionBannerUi.NoInternet) {
                            delay(SHOW_DEBOUNCE_MILLIS)
                        }
                        publish(banner)
                    }
            },
            scope.launch {
                var previousUsable: Boolean? = null
                var lastRegainAt: Long? = null
                connectivity.status
                    .map { it.isUsable }
                    .distinctUntilChanged()
                    .collect { usable ->
                        val regained = previousUsable == false && usable
                        previousUsable = usable
                        if (!regained) return@collect
                        val now = nowMillis()
                        val last = lastRegainAt
                        if (last == null || now - last >= REGAIN_THROTTLE_MILLIS) {
                            lastRegainAt = now
                            onNetworkRegained()
                        }
                    }
            }
        )
    }

    fun onGatewayStatusChanged(status: GatewayConnectionStatus) {
        gatewayStatusFlow.value = status
    }

    companion object {
        const val SHOW_DEBOUNCE_MILLIS = 1_500L
        const val REGAIN_THROTTLE_MILLIS = 5_000L

        fun derive(
            network: NetworkStatus,
            gateway: GatewayConnectionStatus,
            host: String
        ): ConnectionBannerUi = when {
            !network.hasDefaultNetwork || network.blocked -> ConnectionBannerUi.Offline
            !network.validated -> ConnectionBannerUi.NoInternet(captivePortal = network.captivePortal)
            gateway == GatewayConnectionStatus.Offline -> ConnectionBannerUi.GatewayUnreachable(host)
            gateway == GatewayConnectionStatus.NeedsReconnect -> ConnectionBannerUi.NeedsReconnect
            else -> ConnectionBannerUi.Hidden
        }
    }
}
