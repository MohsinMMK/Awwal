package com.universal.messenger.ui

import com.universal.messenger.model.ThoughtFramePayload
import org.junit.Assert.assertEquals
import org.junit.Test

class CognitivePipelineTest {
    @Test
    fun `thought accessibility description uses activity and friendly state`() {
        assertEquals(
            "Querying Hermes, running",
            thoughtA11yDescription(
                ThoughtFramePayload(
                    state = "RUNNING",
                    activity = "Querying Hermes"
                )
            )
        )
        assertEquals(
            "OCR complete, complete",
            thoughtA11yDescription(
                ThoughtFramePayload(
                    state = "SUCCESS",
                    activity = "OCR complete"
                )
            )
        )
        assertEquals(
            "Agent activity, failed",
            thoughtA11yDescription(
                ThoughtFramePayload(
                    state = "FAILED",
                    activity = ""
                )
            )
        )
    }
}
