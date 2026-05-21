package com.universal.messenger.ui.files

import com.universal.messenger.model.HermesMockOcrActivitySteps
import com.universal.messenger.model.OcrActivityStep
import com.universal.messenger.model.ThoughtFramePayload

/** Mock-only OCR activity feed compatible with CognitivePipeline display modes. */
fun mockOcrThoughtFrames(
    steps: List<OcrActivityStep> = HermesMockOcrActivitySteps
): List<ThoughtFramePayload> = steps.map { it.toThoughtFramePayload() }
