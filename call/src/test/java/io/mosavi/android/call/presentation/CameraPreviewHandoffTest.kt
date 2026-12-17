package io.mosavi.android.call.presentation

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CameraPreviewHandoffTest {
    @Test
    fun `peer joins with camera off - hands over to avatar without a video frame`() {
        assertTrue(canRetainCameraPreview(isVideoEnabled = true, isConnected = false, hasMainVideo = false))
        assertFalse(canRetainCameraPreview(isVideoEnabled = true, isConnected = true, hasMainVideo = false))
    }

    @Test
    fun `peer has video - keeps preview until the first frame`() {
        assertTrue(canRetainCameraPreview(isVideoEnabled = true, isConnected = true, hasMainVideo = true))
    }

    @Test
    fun `alone in room - keeps preview while waiting for the local participant track`() {
        assertTrue(canRetainCameraPreview(isVideoEnabled = true, isConnected = false, hasMainVideo = false))
    }

    @Test
    fun `local camera off - never retains preview`() {
        for (connected in listOf(false, true)) {
            for (hasVideo in listOf(false, true)) {
                assertFalse(canRetainCameraPreview(isVideoEnabled = false, isConnected = connected, hasMainVideo = hasVideo))
            }
        }
    }
}
