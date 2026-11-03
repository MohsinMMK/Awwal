package com.universal.messenger.voice

import org.junit.Assert.assertEquals
import org.junit.Test

class MicPermissionStepTest {
    @Test
    fun followsOfficialDecisionTree() {
        assertEquals(MicPermissionStep.Granted, micPermissionStep(granted = true, shouldShowRationale = false))
        assertEquals(MicPermissionStep.Granted, micPermissionStep(granted = true, shouldShowRationale = true))
        assertEquals(MicPermissionStep.ShowRationale, micPermissionStep(granted = false, shouldShowRationale = true))
        assertEquals(MicPermissionStep.Request, micPermissionStep(granted = false, shouldShowRationale = false))
    }
}
