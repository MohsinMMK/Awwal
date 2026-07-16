package com.universal.messenger.model

import org.junit.Assert.assertEquals
import org.junit.Test

class SessionSourcePresentationTest {
    @Test
    fun knownSourcesUseCompactMobileLabels() {
        assertEquals("Awwal", sessionSourceLabel("awwal"))
        assertEquals("On this phone", sessionSourceLabel("awwal_local"))
        assertEquals("Desktop", sessionSourceLabel("tui"))
        assertEquals("API", sessionSourceLabel("api_server"))
    }

    @Test
    fun unknownSourceFallsBackToTitleCaseWithoutFilteringItOut() {
        assertEquals("Whatsapp Business", sessionSourceLabel("whatsapp_business"))
    }
}
