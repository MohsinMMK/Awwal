package com.universal.messenger.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowNetwork
import org.robolectric.shadows.ShadowNetworkCapabilities

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class AndroidConnectivityObserverTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val shadowCm = shadowOf(context.getSystemService(ConnectivityManager::class.java))

    private fun caps(vararg capabilities: Int): NetworkCapabilities =
        ShadowNetworkCapabilities.newInstance().also { nc ->
            capabilities.forEach { shadowOf(nc).addCapability(it) }
        }

    @Test
    fun registersOnceMapsCallbacksAndUnregistersAfterIdleWindow() = runTest {
        val observer = AndroidConnectivityObserver(context, backgroundScope)
        val collector = backgroundScope.launch { observer.status.collect { } }
        runCurrent()
        val callback = shadowCm.networkCallbacks.single()

        val network = ShadowNetwork.newInstance(1)
        callback.onAvailable(network)
        callback.onCapabilitiesChanged(
            network,
            caps(NetworkCapabilities.NET_CAPABILITY_INTERNET, NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        )
        runCurrent()
        assertTrue(observer.status.value.isUsable)
        assertEquals(network.networkHandle, observer.status.value.networkHandle)

        callback.onCapabilitiesChanged(
            network,
            caps(NetworkCapabilities.NET_CAPABILITY_INTERNET, NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL)
        )
        runCurrent()
        assertTrue(observer.status.value.captivePortal)
        assertFalse(observer.status.value.isUsable)

        callback.onCapabilitiesChanged(
            network,
            caps(NetworkCapabilities.NET_CAPABILITY_INTERNET, NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        )
        callback.onBlockedStatusChanged(network, true)
        runCurrent()
        assertTrue(observer.status.value.blocked)
        assertFalse(observer.status.value.isUsable)

        callback.onLost(network)
        runCurrent()
        assertFalse(observer.status.value.hasDefaultNetwork)

        assertEquals(1, shadowCm.networkCallbacks.size)
        collector.cancel()
        advanceTimeBy(AndroidConnectivityObserver.STOP_TIMEOUT_MILLIS + 1)
        runCurrent()
        assertTrue("callback unregistered after the idle window", shadowCm.networkCallbacks.isEmpty())
    }

    @Test
    fun availableAloneDoesNotEmitAnUnvalidatedFlash() = runTest {
        val observer = AndroidConnectivityObserver(context, backgroundScope)
        backgroundScope.launch { observer.status.collect { } }
        runCurrent()
        val before = observer.status.value
        shadowCm.networkCallbacks.single().onAvailable(ShadowNetwork.newInstance(7))
        runCurrent()
        assertEquals(before, observer.status.value)
    }
}
