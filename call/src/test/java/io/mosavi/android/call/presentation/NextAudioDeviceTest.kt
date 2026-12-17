package io.mosavi.android.call.presentation

import io.mosavi.android.call.media.AudioDeviceId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NextAudioDeviceTest {

    private val earpieceAndSpeaker = listOf(AudioDeviceId.EARPIECE, AudioDeviceId.SPEAKERPHONE)

    @Test
    fun `only earpiece and speaker - switches to the other one`() {
        assertEquals(
            AudioDeviceId.EARPIECE,
            nextAudioDevice(earpieceAndSpeaker, AudioDeviceId.SPEAKERPHONE),
        )
        assertEquals(
            AudioDeviceId.SPEAKERPHONE,
            nextAudioDevice(earpieceAndSpeaker, AudioDeviceId.EARPIECE),
        )
    }

    @Test
    fun `active device unknown - falls back to the speaker`() {
        assertEquals(AudioDeviceId.EARPIECE, nextAudioDevice(earpieceAndSpeaker, null))
    }

    @Test
    fun `bluetooth available - opens the sheet instead`() {
        val devices = earpieceAndSpeaker + AudioDeviceId.BLUETOOTH
        assertNull(nextAudioDevice(devices, AudioDeviceId.SPEAKERPHONE))
    }

    @Test
    fun `two devices but not earpiece plus speaker - opens the sheet instead`() {
        val devices = listOf(AudioDeviceId.SPEAKERPHONE, AudioDeviceId.BLUETOOTH)
        assertNull(nextAudioDevice(devices, AudioDeviceId.SPEAKERPHONE))
    }
}
