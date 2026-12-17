package io.mosavi.android.call.bootstrap

import org.junit.Assert.assertEquals
import org.junit.Test

class CallPermissionsTest {

    @Test
    fun `notification is requested only on Android 13 and above`() {
        assertEquals(
            listOf(CallPermissions.MICROPHONE),
            CallPermissions.requested(isVideo = false, sdkInt = 32),
        )
        assertEquals(
            listOf(CallPermissions.MICROPHONE, CallPermissions.NOTIFICATIONS),
            CallPermissions.requested(isVideo = false, sdkInt = 33),
        )
    }

    @Test
    fun `video requests camera alongside microphone`() {
        assertEquals(
            listOf(CallPermissions.MICROPHONE, CallPermissions.CAMERA),
            CallPermissions.requested(isVideo = true, sdkInt = 32),
        )
    }
}
