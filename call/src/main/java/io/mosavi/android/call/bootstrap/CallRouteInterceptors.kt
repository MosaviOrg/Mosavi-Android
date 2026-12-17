package io.mosavi.android.call.bootstrap

import android.content.Context
import android.os.Bundle
import androidx.fragment.app.FragmentActivity
import io.mosavi.android.base.manager.RouterCheckInterceptor
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.permission.PermissionRequester
import io.mosavi.android.base.ui.fragment.AlertDialogFragment
import io.mosavi.android.call.R
import io.mosavi.android.call.domain.ChatType
import io.mosavi.android.call.moduleLog
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.repo.normal.ContactRelationshipRepo
import io.mosavi.android.sdk.util.NetworkUtils
import com.hjq.toast.Toaster
import com.xiaojinzi.component.anno.InterceptorAnno
import com.xiaojinzi.component.impl.RouterInterceptor
import com.xiaojinzi.component.impl.RouterRequest
import com.xiaojinzi.component.impl.RouterResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import io.mosavi.android.base.R as BaseR
import io.mosavi.android.sdk.nostr.model.CallType as RouteCallType

/**
 * Permission gate for call routes, shared by 1v1 and group (the two routes must be two Activities, since KSP only picks up the first
 * `@RouterAnno`, but interceptors have no such limit and the same name can be registered in both places).
 *
 * The bar is **what the route itself needs**: microphone always; camera only for 1v1 when video was chosen at start. Missing any required
 * permission blocks the route (no downgrade to voice). Group calls default to no video and the entry doesn't request the camera; it's requested
 * when the user turns on the camera during the call (see `BaseCallActivity.toggleCamera`).
 *
 * Interceptors only handle permissions, which no longer belong to individual screens; the start command is dispatched by the call screen itself
 * (see [io.mosavi.android.call.presentation.vm.OneToOneCallVM]). Letting it through earlier means
 * "Calling…" is presented by the call screen itself, instead of holding a loading spinner on the chat screen while waiting for the API.
 */
@InterceptorAnno(value = RouterCheckInterceptor.CALL)
class CallRouteInterceptor : RouterInterceptor {

    /**
     * @throws IllegalStateException when there is no network connection.
     * @throws IllegalStateException when a 1v1 call targets a peer that self has blocked.
     * @throws IllegalStateException when a 1v1 call targets a peer that has blocked or deleted self.
     * @throws IllegalStateException when another call is ringing, dialing or already holds the media session.
     * @throws IllegalStateException when a required permission is still missing after the request.
     */
    override suspend fun intercept(chain: RouterInterceptor.Chain): RouterResult {
        val request = chain.request()
        // Block immediately with no network: don't open the dialing screen or send requests. This goes before the permission gate:
        // showing permission dialogs offline and then telling the user the call can't go out would be two interruptions.
        if (!NetworkUtils.checkNetworkConnected()) {
            moduleLog.i("[ui] call route blocked, no network")
            runCatching { Toaster.show(BaseR.string.call_no_network_precheck_tip) }
                .onFailure { moduleLog.e("[ui] toast dropped: ${it.message}") }
            error("call route blocked, no network")
        }
        // Group routes carry no type (treated as voice if present), so the camera bar only applies to 1v1
        val chatType = if (request.uri.path == RouterMap.Call.Group.PATH) {
            ChatType.GROUP
        } else {
            ChatType.ONE_TO_ONE
        }
        val isVideo = chatType == ChatType.ONE_TO_ONE &&
            request.bundle.routeParam(RouterMap.Call.Params.TYPE) == RouteCallType.VIDEO.value
        if (chatType == ChatType.ONE_TO_ONE) {
            ensureFriendship(request, request.bundle.routeParam(RouterMap.Call.Params.PUBKEY))
        }
        val joiningGroupId = if (chatType == ChatType.GROUP) {
            request.bundle.routeParam(RouterMap.Call.Group.Params.GROUP_ID)
        } else {
            null
        }
        ensurePermissions(
            joiningGroupId = joiningGroupId,
            context = request.context ?: MossSDK.getContext(),
            required = CallPermissions.required(chatType, isVideo),
            requested = CallPermissions.requested(isVideo),
        )
        return chain.proceed(request)
    }
}

/**
 * Check the friendship before starting a 1v1 call: if I blocked them, or they blocked/deleted me, show a dialog and abort the route.
 * Check my side first: for someone I blocked, "unblock them" is more actionable than "they haven't added you".
 *
 * If no relationship record is found (stranger, or not yet synced locally), let it through: missing local data shouldn't block a call that would go through,
 * and the server is the backstop if it's actually rejected.
 *
 * @throws IllegalStateException when self has blocked [peer].
 * @throws IllegalStateException when [peer] has blocked or deleted self.
 */
private suspend fun ensureFriendship(request: RouterRequest, peer: String?) {
    val me = UserManager.getCurrentUserProfile()?.pubkey
    if (me.isNullOrEmpty() || peer.isNullOrEmpty()) return
    val repo = ContactRelationshipRepo.instance
    val descRes = withContext(Dispatchers.IO) {
        val peerSide = repo.queryRelationshipOnlySync(peer, me)
        when {
            repo.queryRelationshipOnlySync(me, peer)?.blocked == true -> R.string.chat_panel_self_blocked_desc
            peerSide?.blocked == true || peerSide?.deleted == true -> R.string.chat_panel_oppo_blocked_desc
            else -> null
        }
    } ?: return
    moduleLog.i("[ui] call route blocked, relationship desc=$descRes")
    // Both buttons just dismiss the dialog, no need to suspend for the result
    (request.aliveActivity as? FragmentActivity)?.let { act ->
        AlertDialogFragment.newInstance(
            titleRes = descRes,
            contentRes = null,
            negativeRes = BaseR.string.universal_cancel_button,
            positiveRes = BaseR.string.universal_done_button,
        ).show(act.supportFragmentManager, AlertDialogFragment.TAG)
    }
    error("call route blocked, not friends")
}

/**
 * If permissions are missing, show the system permission dialog once, then re-check against [required]; abort the route if still missing.
 *
 * Optional permissions (notifications) only ride along when required permissions are also missing, i.e. the "first entry to a call".
 * Prompting for notifications again after required permissions are granted would make users who denied notifications see the explanation dialog on every call,
 * long after the system dialog stopped appearing.
 *
 * **Block outright when in a call, dialing, or an incoming call is ringing**, even before permissions: the criterion is [io.mosavi.android.call.bootstrap.CallRuntime.isBusy].
 * Same criterion as `MossSDK.hasCallingRoom`, with one extra allowance: when ringing for an invite to [joiningGroupId],
 * tapping its banner to join is answering that same call, not calling someone else, so we call isBusy directly instead of reading that flag.
 *
 * @throws IllegalStateException when another call is ringing, dialing or already holds the media session.
 * @throws IllegalStateException when a required permission is still missing after the request.
 */
private suspend fun ensurePermissions(
    joiningGroupId: String?,
    context: Context,
    required: List<String>,
    requested: List<String>,
) {
    if (CallRuntime.isBusy(joiningGroupId)) {
        moduleLog.i("[ui] call route blocked, already ringing/dialing/in a call")
        // Toaster throws if not initialized (the library's checkInitStatus), which is exactly the environment of the library module's instrumented tests;
        // masking the real abort reason just to show a hint isn't worth it, same as CallFailureExt.toastApiFailure
        runCatching { Toaster.show(R.string.video_call_toast_feature_block) }
            .onFailure { moduleLog.e("[ui] toast dropped: ${it.message}") }
        error("call route blocked, already in a call")
    }
    val missingBefore = CallPermissions.missing(context, required)
    if (missingBefore.isNotEmpty()) {
        PermissionRequester.await(CallPermissions.missing(context, requested).toTypedArray())
    }
    // The state changed after the user's choice, so recompute; don't re-check with missingBefore
    val missing = CallPermissions.missing(context, required)
    if (missing.isNotEmpty()) {
        moduleLog.i("[ui] call route blocked, missing permissions=$missing")
        error("call permission denied: $missing")
    }
}

/**
 * Route params may come from `putString` or from the URL query string (the latter when launched from a notification/push).
 * Screens don't need this, since KComponent's `@AttrValueAutowiredAnno` already does the same;
 * only interceptors get no injection and must read it themselves.
 */
private fun Bundle.routeParam(key: String): String? =
    getString(key) ?: getBundle("_componentQueryBundle")?.getStringArrayList(key)?.firstOrNull()
