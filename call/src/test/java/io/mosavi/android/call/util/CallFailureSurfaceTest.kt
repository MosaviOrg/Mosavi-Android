package io.mosavi.android.call.util

import io.mosavi.android.call.R
import io.mosavi.android.call.domain.CallCommandResult
import io.mosavi.android.call.domain.CallDialog
import io.mosavi.android.call.domain.ChatType
import io.mosavi.android.sdk.model.ApiError
import io.mosavi.android.sdk.net.http.ApiHttpException
import io.mosavi.android.sdk.nostr.model.GroupNotificationType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Routing of where start / accept failures are shown.
 *
 * Codes here are hard-coded literals rather than constant references: they're an external contract with the server, and changing them should turn the tests red
 * and be an explicit decision, rather than silently drifting with the constants.
 */
class CallFailureSurfaceTest {

    @Test
    fun `8615 leaves a local hint matching the requested call type`() {
        val failure = ApiHttpException(8615, "version incompatible")
        assertEquals(
            GroupNotificationType.VOICE_CALL_VERSION_INCOMPATIBLE,
            failure.versionIncompatibleNotification(ChatType.ONE_TO_ONE, isVideo = false),
        )
        assertEquals(
            GroupNotificationType.VIDEO_CALL_VERSION_INCOMPATIBLE,
            failure.versionIncompatibleNotification(ChatType.ONE_TO_ONE, isVideo = true),
        )
        assertNull(failure.versionIncompatibleNotification(ChatType.GROUP, isVideo = false))
    }

    @Test
    fun `8616 leaves a group hint even when the api failure is wrapped`() {
        val failure = IllegalStateException("start failed", ApiHttpException(8616, "version incompatible"))
        assertEquals(
            GroupNotificationType.GROUP_CALL_VERSION_INCOMPATIBLE,
            failure.versionIncompatibleNotification(ChatType.GROUP, isVideo = false),
        )
        assertNull(failure.versionIncompatibleNotification(ChatType.ONE_TO_ONE, isVideo = false))
        assertNull(failure.versionIncompatibleNotification(null, isVideo = false))
    }

    @Test
    fun `other failures leave no version incompatible hint`() {
        listOf(ApiHttpException(8601, "busy"), ApiHttpException(-1, "network"), RuntimeException("media"))
            .forEach { failure ->
                ChatType.entries.forEach { chatType ->
                    assertNull(failure.versionIncompatibleNotification(chatType, isVideo = false))
                }
            }
    }

    @Test
    fun `glare lost, answered elsewhere and state invalid close silently`() {
        listOf(8613, 8606, 8610).forEach { code ->
            assertEquals("code=$code", CallFailureSurface.SILENT, ApiHttpException(code, "x").callFailureSurface())
        }
    }

    @Test
    fun `rate limited and caller busy only toast`() {
        listOf(8604, 8601).forEach { code ->
            assertEquals("code=$code", CallFailureSurface.TOAST, ApiHttpException(code, "x").callFailureSurface())
        }
    }

    @Test
    fun `callee busy, room create failed and unknown codes land on the failure screen`() {
        listOf(8602, 8605, 8501, 8400, 9999).forEach { code ->
            assertEquals("code=$code", CallFailureSurface.SCREEN, ApiHttpException(code, "x").callFailureSurface())
        }
    }

    /** A peer on an outdated version can't be reached by redialing either: confirm in a dialog and close, without the failure screen's "Call again". */
    @Test
    fun `callee version incompatible pops a dialog`() {
        assertEquals(CallFailureSurface.DIALOG, ApiHttpException(8615, "x").callFailureSurface())
    }

    /** The two version compatibility codes each get their own title, the body is the server `msg`; other failures show no dialog and the caller hints as usual. */
    @Test
    fun `failure dialog maps only the version incompatible codes`() {
        val wrapped = IllegalStateException("start failed", ApiHttpException(8616, "all"))
        assertEquals(
            CallDialog(R.string.call_group_all_incompatible_dialog_title, "all", closesPage = false),
            wrapped.failureDialog(closesPage = false),
        )
        assertEquals(
            CallDialog(R.string.call_version_incompatible_dialog_title, "callee", closesPage = true),
            ApiHttpException(8615, "callee").failureDialog(closesPage = true),
        )
        assertNull(ApiHttpException(8601, "busy").failureDialog(closesPage = true))
    }

    /** When a command failure returns to the screen, the API exception hangs off the wrapper's cause, so routing must walk the chain. */
    @Test
    fun `surface is decided by the api exception on the cause chain`() {
        val wrapped = IllegalStateException("start failed", RuntimeException(ApiHttpException(8613, "x")))
        assertEquals(CallFailureSurface.SILENT, wrapped.callFailureSurface())
    }

    /** Local busy detection has no cause and can only be recognized by result type. */
    @Test
    fun `local busy result only toasts`() {
        val e = CallCommandFailedException(CallCommandResult.BusyWithAnotherCall("cmd", null), cause = null)
        assertEquals(CallFailureSurface.TOAST, e.callFailureSurface())
    }

    @Test
    fun `transport failures and plain exceptions land on the failure screen`() {
        assertEquals(CallFailureSurface.SCREEN, RuntimeException("boom").callFailureSurface())
        assertEquals(CallFailureSurface.SCREEN, ApiHttpException(-1, "java.net.UnknownHostException").callFailureSurface())
    }

    /** Transport failures are wrapped by the sdk as ApiHttpException with code ≤ 0 / timeout code and the exception's toString as message; not user-facing. */
    @Test
    fun `transport failures carry no server message`() {
        assertNull(ApiHttpException(-1, "java.net.UnknownHostException").apiMessage())
        assertNull(ApiHttpException(0, "com.squareup.moshi.JsonDataException").apiMessage())
        assertNull(ApiHttpException(ApiError.NETWORK_TIMEOUT_ERROR, "timeout").apiMessage())
    }

    @Test
    fun `server message is taken from the api exception on the chain`() {
        val wrapped = IllegalStateException("start failed", ApiHttpException(8602, "The other party is in a call"))
        assertEquals("The other party is in a call", wrapped.apiMessage())
        assertNull(IllegalStateException("x", ApiHttpException(8602, " ")).apiMessage())
    }
}
