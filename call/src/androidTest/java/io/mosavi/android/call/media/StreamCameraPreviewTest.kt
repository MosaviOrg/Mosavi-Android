package io.mosavi.android.call.media

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.mosavi.android.call.presentation.StreamCameraPreviewView
import io.getstream.video.android.core.Call
import io.getstream.video.android.core.CameraDirection
import io.getstream.video.android.core.RealtimeConnection
import io.getstream.video.android.core.StreamVideo
import io.getstream.video.android.core.StreamVideoBuilder
import io.getstream.video.android.core.notifications.NotificationConfig
import io.getstream.video.android.model.User
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.webrtc.VideoSink
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

class PreviewTestActivity : ComponentActivity()

@RunWith(AndroidJUnit4::class)
class StreamCameraPreviewTest {
    @Test
    fun sdkPreviewAndCameraSwitchWorkBeforeJoining() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        // Needs a real device with both front and back cameras (to test switching); emulators/single-camera devices are skipped rather than failed
        val pm = instrumentation.targetContext.packageManager
        assumeTrue(
            pm.hasSystemFeature(PackageManager.FEATURE_CAMERA) &&
                pm.hasSystemFeature(PackageManager.FEATURE_CAMERA_FRONT),
        )
        instrumentation.uiAutomation.grantRuntimePermission(
            instrumentation.targetContext.packageName,
            Manifest.permission.CAMERA,
        )
        ActivityScenario.launch(PreviewTestActivity::class.java).use { scenario ->
            var call: Call? = null
            val rendered = CountDownLatch(1)
            val frames = CountDownLatch(60)
            val expectedFrames = AtomicReference(frames)
            val sink = VideoSink { expectedFrames.get().countDown() }
            try {
                scenario.onActivity { activity ->
                    val client = StreamVideoBuilder(
                        context = activity.applicationContext,
                        apiKey = "local-preview-test",
                        user = User(id = "preview-test"),
                        token = StreamVideo.devToken("preview-test"),
                        connectOnInit = false,
                        notificationConfig = NotificationConfig(
                            requestPermissionOnAppLaunch = { false },
                            autoRegisterPushDevice = false,
                            enableCallNotificationUpdates = false,
                        ),
                        ringStatePolling = null,
                    ).build()
                    val previewCall = client.call("default", "preview-test")
                    call = previewCall
                    previewCall.camera.setEnabled(true)
                    previewCall.camera.mediaManager.videoTrack.addSink(sink)
                    activity.setContentView(ComposeView(activity).apply {
                        setContent {
                            StreamCameraPreviewView(
                                camera = previewCall.camera,
                                modifier = Modifier.fillMaxSize(),
                                onFirstFrame = { rendered.countDown() },
                            )
                        }
                    })
                    assertNull(client.state.activeCall.value)
                    assertTrue(previewCall.state.connection.value is RealtimeConnection.PreJoin)
                }
                assertTrue("SDK preview did not render before join", rendered.await(10, TimeUnit.SECONDS))
                assertTrue("SDK preview stopped producing frames before join", frames.await(10, TimeUnit.SECONDS))
                val previewCall = requireNotNull(call)
                scenario.onActivity { previewCall.camera.flip() }
                runBlocking {
                    withTimeout(10_000) {
                        previewCall.camera.direction.first { it == CameraDirection.Back }
                    }
                }
                val switchedFrames = CountDownLatch(60)
                expectedFrames.set(switchedFrames)
                assertTrue("SDK preview stopped after switching cameras", switchedFrames.await(10, TimeUnit.SECONDS))
                assertTrue(previewCall.state.connection.value is RealtimeConnection.PreJoin)
            } finally {
                scenario.onActivity { activity ->
                    activity.setContentView(android.view.View(activity))
                    call?.camera?.mediaManager?.videoTrack?.removeSink(sink)
                    call?.camera?.setEnabled(false)
                    call?.cleanup()
                    StreamVideo.removeClient()
                }
            }
        }
    }
}
