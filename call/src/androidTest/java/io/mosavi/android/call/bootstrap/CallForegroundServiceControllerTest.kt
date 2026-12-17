package io.mosavi.android.call.bootstrap

import android.content.ComponentName
import android.content.ContextWrapper
import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.mosavi.android.call.domain.initMossSdkForTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CallForegroundServiceControllerTest {

    @Test
    fun publishesStopRequestForPendingAndEnteredForeground() {
        initMossSdkForTest()
        val stopRequests = mutableListOf<Boolean>()
        val context = object : ContextWrapper(InstrumentationRegistry.getInstrumentation().targetContext) {
            override fun startForegroundService(service: Intent): ComponentName =
                ComponentName(this, CallForegroundService::class.java)

            override fun stopService(name: Intent): Boolean {
                stopRequests += CallForegroundService.stopRequested
                return true
            }
        }
        val controller = CallForegroundServiceController(context)
        try {
            for (awaiting in listOf(true, false)) {
                assertTrue(controller.start("c1", isVideo = false, ringing = false))
                CallForegroundService.awaitingForeground = awaiting
                controller.stop()

                // Always publish the stop request, whether or not the service is in the foreground yet; never call stopService while startForeground is still owed.
                assertTrue(CallForegroundService.stopRequested)
                assertEquals(if (awaiting) emptyList<Boolean>() else listOf(true), stopRequests)
                controller.stop()
                assertEquals(if (awaiting) 0 else 1, stopRequests.size)
            }
        } finally {
            CallForegroundService.awaitingForeground = false
            CallForegroundService.stopRequested = false
        }
    }
}
