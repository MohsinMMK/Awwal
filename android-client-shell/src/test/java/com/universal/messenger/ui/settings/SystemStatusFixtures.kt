package com.universal.messenger.ui.settings

import com.universal.messenger.network.SystemStatusDto
import kotlinx.serialization.json.Json

/** T5-F5: decoded T1 §5.2 fixture (src/test/resources/system-status-ok.json) and variants. */
internal object SystemStatusFixtures {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun ok(): SystemStatusDto = json.decodeFromString(
        SystemStatusDto.serializer(),
        requireNotNull(javaClass.classLoader?.getResource("system-status-ok.json")).readText()
    )

    fun degraded(): SystemStatusDto = ok().let { status ->
        status.copy(
            status = "degraded",
            gateway = status.gateway.copy(draining = true),
            bridges = status.bridges.mapIndexed { index, bridge ->
                if (index == 0) bridge.copy(healthy = false, errorCode = "RPC_TIMEOUT", latencyMs = 3_000, cached = true) else bridge
            },
            plugins = status.plugins.map {
                it.copy(stats = it.stats.copy(errors = 2, lastErrorAt = "2026-11-03T10:25:00.000Z"))
            }
        )
    }
}
