package com.universal.messenger.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ClientRequestIdsTest {
    @Test
    fun validIdPassesThrough() {
        val id = "hermes_20261103_101500_ab12cd_6f1c2e7a-1b2c-4d5e-8f90-123456789abc"
        assertEquals(id, ClientRequestIds.forWire(id))
    }

    @Test
    fun nonConformingIdIsHashedDeterministically() {
        val raw = "hermes_my session/with slashes_6f1c"
        val wire = ClientRequestIds.forWire(raw)!!
        assertTrue(wire.matches(Regex("^cr_[0-9a-f]{40}$")))
        assertEquals(wire, ClientRequestIds.forWire(raw))
        assertNotEquals(wire, ClientRequestIds.forWire("$raw-other"))
    }

    @Test
    fun blankIsNull() {
        assertNull(ClientRequestIds.forWire(""))
        assertNull(ClientRequestIds.forWire("   "))
        assertNull(ClientRequestIds.forWire(null))
    }
}
