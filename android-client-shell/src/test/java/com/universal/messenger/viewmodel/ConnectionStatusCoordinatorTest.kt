package com.universal.messenger.viewmodel

import com.universal.messenger.model.ConnectionBannerUi
import com.universal.messenger.network.ConnectivityObserver
import com.universal.messenger.network.NetworkStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class ConnectionStatusCoordinatorTest {
    private class FakeObserver : ConnectivityObserver {
        val flow = MutableStateFlow(NetworkStatus.Unknown)
        override val status: StateFlow<NetworkStatus> = flow
    }

    private val usable = NetworkStatus.Unknown.copy(networkHandle = 1L)
    private val offline = NetworkStatus.Disconnected
    private val captive = usable.copy(validated = false, captivePortal = true)

    @Test
    fun priorityMapping() {
        val host = "gw.example"
        fun d(n: NetworkStatus, g: GatewayConnectionStatus) = ConnectionStatusCoordinator.derive(n, g, host)
        assertEquals(ConnectionBannerUi.Offline, d(offline, GatewayConnectionStatus.Offline))
        assertEquals(ConnectionBannerUi.Offline, d(usable.copy(blocked = true), GatewayConnectionStatus.Online))
        assertEquals(ConnectionBannerUi.NoInternet(true), d(captive, GatewayConnectionStatus.Offline))
        assertEquals(ConnectionBannerUi.NoInternet(false), d(usable.copy(validated = false), GatewayConnectionStatus.Online))
        assertEquals(ConnectionBannerUi.GatewayUnreachable(host), d(usable, GatewayConnectionStatus.Offline))
        assertEquals(ConnectionBannerUi.NeedsReconnect, d(usable, GatewayConnectionStatus.NeedsReconnect))
        listOf(GatewayConnectionStatus.Online, GatewayConnectionStatus.Checking, GatewayConnectionStatus.Unknown)
            .forEach { assertEquals(ConnectionBannerUi.Hidden, d(usable, it)) }
    }

    private class Harness(scope: TestScope) {
        val observer = FakeObserver()
        val published = mutableListOf<ConnectionBannerUi>()
        var regained = 0
        val gateway = MutableStateFlow(GatewayConnectionStatus.Online)
        val coordinator = ConnectionStatusCoordinator(
            connectivity = observer,
            scope = scope.backgroundScope,
            gatewayStatus = gateway,
            gatewayHost = { "gw.example" },
            onNetworkRegained = { regained++ },
            nowMillis = { scope.testScheduler.currentTime }
        ) { published += it }
    }

    @Test
    fun offlineIsDebouncedAndRecoveryHidesImmediately() = runTest {
        val h = Harness(this)
        h.coordinator.start()
        runCurrent()
        assertEquals(ConnectionBannerUi.Hidden, h.published.last())

        h.observer.flow.value = offline
        runCurrent()
        advanceTimeBy(1_000)
        assertEquals("not shown before 1.5 s", ConnectionBannerUi.Hidden, h.published.last())
        advanceTimeBy(600)
        assertEquals(ConnectionBannerUi.Offline, h.published.last())

        h.observer.flow.value = usable
        runCurrent()
        assertEquals(ConnectionBannerUi.Hidden, h.published.last())
    }

    @Test
    fun shortBlipNeverShowsTheBanner() = runTest {
        val h = Harness(this)
        h.coordinator.start()
        runCurrent()
        h.observer.flow.value = captive
        runCurrent()
        advanceTimeBy(500)
        h.observer.flow.value = usable
        runCurrent()
        advanceTimeBy(5_000)
        assertEquals(listOf<ConnectionBannerUi>(ConnectionBannerUi.Hidden), h.published.distinct())
    }

    @Test
    fun regainTriggersOncePerTransitionWithThrottle() = runTest {
        val h = Harness(this)
        h.coordinator.start()
        runCurrent()
        assertEquals("initial state is not a regain", 0, h.regained)

        h.observer.flow.value = offline; runCurrent()
        h.observer.flow.value = usable; runCurrent()
        assertEquals(1, h.regained)

        advanceTimeBy(1_000)
        h.observer.flow.value = offline; runCurrent()
        h.observer.flow.value = usable; runCurrent()
        assertEquals("throttled within 5 s", 1, h.regained)

        advanceTimeBy(5_000)
        h.observer.flow.value = offline; runCurrent()
        h.observer.flow.value = usable; runCurrent()
        assertEquals(2, h.regained)
    }

    @Test
    fun gatewayStatusChangesPublishHostOnly() = runTest {
        val h = Harness(this)
        h.observer.flow.value = usable
        h.coordinator.start()
        runCurrent()
        h.gateway.value = GatewayConnectionStatus.Offline
        runCurrent()
        assertEquals(ConnectionBannerUi.GatewayUnreachable("gw.example"), h.published.last())
        // Any writer of the status reaches the banner (e.g. revoking this device).
        h.gateway.value = GatewayConnectionStatus.NeedsReconnect
        runCurrent()
        assertEquals(ConnectionBannerUi.NeedsReconnect, h.published.last())
        // A gateway install resets the status to Unknown and clears the previous gateway's banner.
        h.gateway.value = GatewayConnectionStatus.Unknown
        runCurrent()
        assertEquals(ConnectionBannerUi.Hidden, h.published.last())
    }

    @Test
    fun gatewayOfflineProbedWhileOfflineDoesNotFlashOnRegain() = runTest {
        val h = Harness(this)
        h.observer.flow.value = usable
        h.coordinator.start()
        runCurrent()

        h.observer.flow.value = offline
        runCurrent()
        // A foreground probe runs without a network and fails.
        h.gateway.value = GatewayConnectionStatus.Checking
        runCurrent()
        h.gateway.value = GatewayConnectionStatus.Offline
        runCurrent()
        advanceTimeBy(2_000)
        assertEquals(ConnectionBannerUi.Offline, h.published.last())

        h.observer.flow.value = usable
        runCurrent()
        assertEquals(1, h.regained)
        assertEquals(
            "a probe taken offline is not reported as an unreachable gateway",
            listOf(ConnectionBannerUi.Hidden, ConnectionBannerUi.Offline, ConnectionBannerUi.Hidden),
            h.published
        )

        // The re-probe after the regain is trusted again.
        h.gateway.value = GatewayConnectionStatus.Checking
        runCurrent()
        h.gateway.value = GatewayConnectionStatus.Offline
        runCurrent()
        assertEquals(ConnectionBannerUi.GatewayUnreachable("gw.example"), h.published.last())
    }
}
