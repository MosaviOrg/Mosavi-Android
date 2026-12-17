package io.mosavi.android.call.telecom

import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.mosavi.android.call.domain.initMossSdkForTest
import io.mosavi.android.call.media.AudioDeviceId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.coroutines.Continuation
import kotlin.coroutines.intrinsics.suspendCoroutineUninterceptedOrReturn

@RunWith(AndroidJUnit4::class)
class TelecomActivationSettleTest {

    private val call = TelecomCallInfo("c1", "Caller", "caller", isVideo = false, isIncoming = true)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var gateway: TelecomGatewayImpl

    @Before
    fun setUp() {
        initMossSdkForTest()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        gateway = TelecomGatewayImpl(
            context, scope, CallNotifications(context), CallRinger(context),
            onAnswer = {}, onHangUp = {}, onEndpointChanged = {},
        )
        setField("current", call)
        setField("_state", MutableStateFlow(TelecomState(activeEndpointId = AudioDeviceId.EARPIECE)))
        gateway.setAudioEndpoint(AudioDeviceId.EARPIECE)
    }

    @After
    fun tearDown() = scope.cancel()

    @Test
    fun opensWindowWhenAlreadyOnEarpieceWithoutAnyEndpointRequest() = runBlocking {
        val before = SystemClock.elapsedRealtime()

        rearm(call)

        val until = getField("activationSettleUntil") as Long
        assertTrue("Already aligned calls still need the activation window", until >= before + 2_000L)
        assertTrue(until <= SystemClock.elapsedRealtime() + 2_000L)
        assertFalse(getField("endpointRequested") as Boolean)
    }

    @Test
    fun staleActivationCannotOpenWindowForReplacementCall() = runBlocking {
        setField("current", call.copy())
        setField("endpointRequested", true)

        rearm(call)

        assertEquals(0L, getField("activationSettleUntil"))
        assertTrue(getField("endpointRequested") as Boolean)
    }

    @Test
    fun noDesiredDeviceLeavesWindowClosed() = runBlocking {
        setField("desiredDeviceId", null)
        setField("endpointRequested", true)

        rearm(call)

        assertEquals(0L, getField("activationSettleUntil"))
        assertTrue(getField("endpointRequested") as Boolean)
    }

    @Test
    fun priorRequestStillRearmsAndRetiresUnusedOpportunity() = runBlocking {
        setField("endpointRequested", true)
        val rearming = launch(start = CoroutineStart.UNDISPATCHED) { rearm(call) }

        assertTrue((getField("activationSettleUntil") as Long) > SystemClock.elapsedRealtime())
        assertFalse(getField("endpointRequested") as Boolean)
        assertTrue(getField("desiredEndpointReached") as Boolean)

        rearming.join()

        assertTrue(getField("endpointRequested") as Boolean)
    }

    @Test
    fun delayedRearmCannotConsumeNewDeviceSelection() = runBlocking {
        setField("endpointRequested", true)
        val rearming = launch(start = CoroutineStart.UNDISPATCHED) { rearm(call) }

        gateway.setAudioEndpoint(AudioDeviceId.SPEAKERPHONE)
        rearming.join()

        assertEquals(AudioDeviceId.SPEAKERPHONE, getField("desiredDeviceId"))
        assertFalse(getField("endpointRequested") as Boolean)
    }

    @Test
    fun delayedRearmCannotChangeReplacementCall() = runBlocking {
        setField("endpointRequested", true)
        val rearming = launch(start = CoroutineStart.UNDISPATCHED) { rearm(call) }

        setField("current", call.copy(callId = "c2"))
        rearming.join()

        assertFalse(getField("endpointRequested") as Boolean)
    }

    // Verifies the real implementation directly, without widening the production API for tests or registering a call with the system.
    private suspend fun rearm(call: TelecomCallInfo): Unit = suspendCoroutineUninterceptedOrReturn { continuation ->
        TelecomGatewayImpl::class.java.getDeclaredMethod(
            "rearmEndpointAfterActivation", TelecomCallInfo::class.java, Continuation::class.java,
        ).apply { isAccessible = true }.invoke(gateway, call, continuation)
    }

    private fun setField(name: String, value: Any?) {
        TelecomGatewayImpl::class.java.getDeclaredField(name).apply { isAccessible = true }.set(gateway, value)
    }

    private fun getField(name: String): Any? =
        TelecomGatewayImpl::class.java.getDeclaredField(name).apply { isAccessible = true }.get(gateway)
}
