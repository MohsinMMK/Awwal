package com.universal.messenger.notifications

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AwwalNotificationPolicyTest {
    @Test
    fun canNotifyWithoutRuntimePermissionBeforeAndroid13() {
        assertTrue(canPostNotificationForSdk(sdkInt = 32, permissionGranted = false))
    }

    @Test
    fun cannotNotifyOnAndroid13WhenPermissionDenied() {
        assertFalse(canPostNotificationForSdk(sdkInt = 33, permissionGranted = false))
    }

    @Test
    fun canNotifyOnAndroid13WhenPermissionGranted() {
        assertTrue(canPostNotificationForSdk(sdkInt = 33, permissionGranted = true))
    }
}
