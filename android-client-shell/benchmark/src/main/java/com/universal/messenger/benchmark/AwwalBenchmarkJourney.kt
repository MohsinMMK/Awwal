package com.universal.messenger.benchmark

import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.uiautomator.By
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.Until

internal const val AWWAL_PACKAGE = "com.universal.messenger"
private const val UI_TIMEOUT_MS = 10_000L

internal fun MacrobenchmarkScope.startAwwalFromHome() {
    pressHome()
    device.executeShellCommand(
        "pm grant $AWWAL_PACKAGE android.permission.POST_NOTIFICATIONS"
    )
    startActivityAndWait()
    device.wait(Until.findObject(By.desc("Close sheet")), 2_000)?.click()
    device.wait(Until.findObject(By.text("Later")), 500)?.click()
    device.waitForIdle()
    requireNotNull(device.wait(Until.findObject(By.desc("Home")), UI_TIMEOUT_MS)) {
        "Awwal Home dock did not appear"
    }
}

internal fun MacrobenchmarkScope.navigateCoreJourney() {
    clickDockItem("Agents")
    clickDockItem("Settings")
    clickDockItem("Home")
}

internal fun MacrobenchmarkScope.openSharedChat() {
    device.executeShellCommand(
        "am start -W -n $AWWAL_PACKAGE/.MainActivity " +
            "-a android.intent.action.SEND -t text/plain " +
            "--es android.intent.extra.TEXT awwal-benchmark"
    )
    requireNotNull(device.wait(Until.findObject(By.desc("Back")), UI_TIMEOUT_MS)) {
        "Shared content did not open Chat"
    }
    device.waitForIdle()
}

internal fun MacrobenchmarkScope.returnFromChat() {
    device.pressBack()
    requireNotNull(device.wait(Until.findObject(By.desc("Home")), UI_TIMEOUT_MS)) {
        "Home dock did not return after Chat Back"
    }
    device.waitForIdle()
}

private fun MacrobenchmarkScope.clickDockItem(contentDescription: String) {
    repeat(5) {
        device.waitForIdle()
        val item = requireNotNull(
            device.wait(Until.findObject(By.desc(contentDescription)), UI_TIMEOUT_MS)
        ) {
            "$contentDescription dock item did not appear"
        }
        try {
            item.click()
            device.waitForIdle()
            return
        } catch (_: StaleObjectException) {
            // Compose may replace semantics nodes while gateway state settles.
        }
    }
    error("$contentDescription dock item remained stale")
}
