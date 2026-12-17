package io.mosavi.android.call.telecom

import io.mosavi.android.call.media.AudioDeviceId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Priority of [ringerOutputDevice]: user choice > peripheral > foreground inference.
 *
 * The regression case is "1:1 voice incoming call, incoming screen in the foreground, user switches to speaker"; before the fix this tier was always forced back to earpiece by foreground inference.
 */
class RingerOutputDeviceTest {

    private fun incoming(
        userPicked: String? = null,
        deviceId: String? = null,
        followsForeground: Boolean = true,
        appInForeground: Boolean = true,
    ) = ringerOutputDevice(
        incoming = true,
        userPickedDeviceId = userPicked,
        deviceId = deviceId,
        followsForeground = followsForeground,
        appInForeground = appInForeground,
    )

    @Test
    fun `user picked speaker on the incoming screen - wins over the foreground guess`() {
        assertEquals(
            AudioDeviceId.SPEAKERPHONE,
            incoming(userPicked = AudioDeviceId.SPEAKERPHONE, deviceId = AudioDeviceId.EARPIECE),
        )
    }

    @Test
    fun `user picked earpiece while in background - wins too`() {
        assertEquals(
            AudioDeviceId.EARPIECE,
            incoming(userPicked = AudioDeviceId.EARPIECE, appInForeground = false),
        )
    }

    @Test
    fun `user picked speaker while a headset is plugged in - the pick still wins`() {
        assertEquals(
            AudioDeviceId.SPEAKERPHONE,
            incoming(userPicked = AudioDeviceId.SPEAKERPHONE, deviceId = AudioDeviceId.WIRED),
        )
    }

    @Test
    fun `user picked - later endpoint changes never flip it back`() {
        // After Telecom rejects speaker the endpoint falls back to earpiece; that change must not override it, since the user already decided for this call
        assertEquals(
            AudioDeviceId.SPEAKERPHONE,
            incoming(userPicked = AudioDeviceId.SPEAKERPHONE, deviceId = AudioDeviceId.EARPIECE),
        )
        assertEquals(
            AudioDeviceId.SPEAKERPHONE,
            incoming(
                userPicked = AudioDeviceId.SPEAKERPHONE,
                deviceId = AudioDeviceId.EARPIECE,
                appInForeground = false,
            ),
        )
    }

    @Test
    fun `no pick - external devices are followed`() {
        assertEquals(AudioDeviceId.BLUETOOTH, incoming(deviceId = AudioDeviceId.BLUETOOTH))
        assertEquals(AudioDeviceId.WIRED, incoming(deviceId = AudioDeviceId.WIRED))
    }

    @Test
    fun `no pick - telecom earpiece endpoint is ignored, foreground decides`() {
        // While unanswered the endpoint is always earpiece, and following it would make the ringtone "ring once and vanish"; foreground happens to be earpiece too,
        // but background must use speaker. Running the same deviceId twice proves foreground state decides, not the endpoint
        assertEquals(AudioDeviceId.EARPIECE, incoming(deviceId = AudioDeviceId.EARPIECE))
        assertNull(incoming(deviceId = AudioDeviceId.EARPIECE, appInForeground = false))
    }

    @Test
    fun `video call does not follow the foreground - falls back to the system route`() {
        assertNull(incoming(followsForeground = false))
        assertNull(incoming(followsForeground = false, appInForeground = false))
    }

    @Test
    fun `ringback follows the telecom endpoint as is`() {
        assertEquals(
            AudioDeviceId.EARPIECE,
            ringerOutputDevice(
                incoming = false,
                userPickedDeviceId = AudioDeviceId.SPEAKERPHONE,
                deviceId = AudioDeviceId.EARPIECE,
                followsForeground = false,
                appInForeground = true,
            ),
        )
    }
}
