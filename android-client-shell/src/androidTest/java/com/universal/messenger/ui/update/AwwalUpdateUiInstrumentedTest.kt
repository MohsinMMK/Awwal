package com.universal.messenger.ui.update

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.universal.messenger.ui.theme.UniversalMessengerTheme
import com.universal.messenger.updater.AvailableUpdate
import com.universal.messenger.updater.UpdateApkMetadata
import com.universal.messenger.updater.UpdateFeedPayload
import com.universal.messenger.updater.UpdatePhase
import com.universal.messenger.updater.UpdateUiState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AwwalUpdateUiInstrumentedTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun optionalUpdateShowsReleaseAndLaterAction() {
        composeRule.setContent {
            UniversalMessengerTheme {
                AwwalUpdateDetailsSheet(
                    UpdateUiBindings(
                        state = UpdateUiState(
                            phase = UpdatePhase.AVAILABLE,
                            available = AvailableUpdate(payload(), required = false),
                            detailsVisible = true
                        )
                    )
                )
            }
        }

        composeRule.onNodeWithText("Update to Awwal 1.1.4").assertIsDisplayed()
        composeRule.onNodeWithText("Update now").assertIsDisplayed()
        composeRule.onNodeWithText("Later").assertIsDisplayed()
    }

    @Test
    fun requiredUpdateRemovesLaterAction() {
        composeRule.setContent {
            UniversalMessengerTheme(darkTheme = true) {
                AwwalUpdateDetailsSheet(
                    UpdateUiBindings(
                        state = UpdateUiState(
                            phase = UpdatePhase.PERMISSION_REQUIRED,
                            available = AvailableUpdate(payload(minimum = 30), required = true),
                            detailsVisible = true
                        )
                    )
                )
            }
        }

        composeRule.onNodeWithText("Awwal 1.1.4 is required").assertIsDisplayed()
        composeRule.onNodeWithText("Allow and continue").assertIsDisplayed()
        composeRule.onAllNodesWithText("Later").assertCountEquals(0)
    }

    @Test
    fun verifiedUpdateWaitsForActiveHermesRun() {
        composeRule.setContent {
            UniversalMessengerTheme {
                AwwalUpdateDetailsSheet(
                    UpdateUiBindings(
                        state = UpdateUiState(
                            phase = UpdatePhase.READY,
                            available = AvailableUpdate(payload(), required = false),
                            detailsVisible = true,
                            installDeferred = true
                        )
                    )
                )
            }
        }

        composeRule.onNodeWithText("Ready after the current Hermes run").assertIsDisplayed()
        composeRule.onNodeWithText("Finish current run to install").assertIsDisplayed()
    }

    private fun payload(minimum: Int = 1) = UpdateFeedPayload(
        channel = "stable",
        versionCode = 30,
        versionName = "1.1.4",
        minimumSupportedVersion = minimum,
        publishedAt = "2026-07-16T00:00:00Z",
        notes = listOf("Secure updates inside Awwal"),
        rolloutPercent = 100,
        rolloutSalt = "instrumented-test-salt",
        apk = UpdateApkMetadata(
            url = "https://github.com/MohsinMMK/awwal-releases/releases/download/v1.1.4/AwwalAndroidClient-1.1.4.apk",
            size = 25_000_000,
            sha256 = "a".repeat(64),
            packageName = "com.universal.messenger",
            certificateSha256 = "acf3cd0d4e72ba432845face619cedebd2cb9f87ab65d02330cf60acca1abb4c"
        )
    )
}
