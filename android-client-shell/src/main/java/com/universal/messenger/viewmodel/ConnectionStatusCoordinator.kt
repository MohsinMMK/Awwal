package com.universal.messenger.viewmodel

import com.universal.messenger.model.ConnectionBannerUi
import com.universal.messenger.network.ConnectivityObserver
import com.universal.messenger.network.NetworkStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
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
 *
 * [gatewayStatus] is observed (not pushed), so every writer of the gateway status, such as a
 * device revoke (NeedsReconnect) or a gateway install (Unknown), reaches the banner. A gateway
 * Offline that was recorded while the phone had no usable network says nothing about the gateway,
 * so it is ignored once the network is back, until the next probe changes the status.
 */
internal class ConnectionStatusCoordinator(
    private val connectivity: ConnectivityObserver,
    private val scope: CoroutineScope,
    private val gatewayStatus: Flow<GatewayConnectionStatus>,
    private val gatewayHost: () -> String,
    private val onNetworkRegained: () -> Unit,
    private val nowMillis: () -> Long = System::currentTimeMillis,
    private val publish: (ConnectionBannerUi) -> Unit
) {
    private var jobs: List<Job> = emptyList()

    fun start() {
        if (jobs.any { it.isActive }) return
        jobs = listOf(
            scope.launch {
                var lastGateway: GatewayConnectionStatus? = null
                var gatewayResultStale = false
                combine(connectivity.status, gatewayStatus.distinctUntilChanged()) { network, gateway ->
                    if (gateway != lastGateway) {
                        lastGateway = gateway
                        gatewayResultStale = !network.isUsable
                    }
                    val effectiveGateway = if (gatewayResultStale && gateway == GatewayConnectionStatus.Offline) {
                        GatewayConnectionStatus.Unknown
                    } else {
                        gateway
                    }
                    derive(network, effectiveGateway, gatewayHost())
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
