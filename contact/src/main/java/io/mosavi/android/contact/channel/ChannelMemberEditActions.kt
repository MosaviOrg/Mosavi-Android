package io.mosavi.android.contact.channel

import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import io.mosavi.android.base.activity.BaseRootActivity
import io.mosavi.android.base.cache.ChannelOwnerTransferCache
import io.mosavi.android.base.data.ChannelRepository
import io.mosavi.android.base.eventbus.CoroutineEventBus
import io.mosavi.android.base.manager.ChannelManager
import io.mosavi.android.base.manager.ChannelMemberSelectionManager
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.model.eventbus.ChannelMemberChangedEvent
import io.mosavi.android.base.model.eventbus.ChannelOwnerTransferEvent
import io.mosavi.android.base.ui.fragment.AlertDialogFragment
import io.mosavi.android.base.util.ChannelHelper
import io.mosavi.android.base.util.catchApiHttpException
import io.mosavi.android.base.util.dismissLoadingDialog
import io.mosavi.android.base.util.showLoadingDialog
import io.mosavi.android.contact.R
import io.mosavi.android.contact.channel.ChannelMemberEditActions.doBlacklist
import io.mosavi.android.contact.channel.ChannelMemberEditActions.doRemoveBlacklist
import io.mosavi.android.contact.select.RemoveAlertFragment
import io.mosavi.android.sdk.model.ApiError
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.model.req.AddBlacklistRequest
import io.mosavi.android.sdk.model.req.AppointAdminsRequest
import io.mosavi.android.sdk.model.req.ChannelOwnerTransferReq
import io.mosavi.android.sdk.model.req.RemoveBlacklistRequest
import io.mosavi.android.sdk.model.req.RemoveMembersRequest
import io.mosavi.android.sdk.model.schema.ChannelMemberRole
import io.mosavi.android.sdk.repo.normal.ChannelMemberRepo
import io.mosavi.android.sdk.util.L
import com.hjq.toast.Toaster
import kotlinx.coroutines.launch

/**
 * Shared Done submission logic for ChannelMemberEditActivity / the embedded ChannelMemberSearchActivity.
 *
 * The caller passes the current Activity; dispatches based on the current action of [ChannelMemberSelectionManager.session]:
 * - REMOVE_MEMBER -> show confirmation -> call ChannelRepository.removeMembers;
 * - ADD_ADMIN -> take `selectedItems - preselectedPubkeys` and call ChannelRepository.appointAdmins directly
 *   (eventList is empty for now; it will be filled once Nostr signing is wired up in a later PR);
 * - BLACKLIST_MEMBER -> show block confirmation -> call ChannelRepository.addBlacklist (`POST /v1/channels/{channelId}/blacklist`);
 * - REMOVE_BLACKLIST -> show removal confirmation -> call ChannelRepository.removeBlacklist (`POST /v1/channels/{channelId}/blacklist/remove`).
 *
 * On success calls [ChannelMemberSelectionManager.end]; both pages observe session=null and finish automatically.
 */
object ChannelMemberEditActions {

    /**
     * Popup shown when the selection count (preselected existing admins + new user picks) reaches the limit while adding admins.
     * The limit comes from [ChannelMemberSelectionManager.Session.maxSelectable] of the current selection session; not shown if the session is missing or unlimited.
     */
    fun showAdminLimitDialog(activity: FragmentActivity) {
        val max = ChannelMemberSelectionManager.session.value?.maxSelectable ?: return
        AlertDialogFragment.newInstance(
            titleRes = 0,
            contentStr = getStr(
                R.string.channel_profile_manage_admin_count_limit_exceeded_toast, max,
            ),
            negativeRes = null,
            positiveRes = R.string.universal_ok_button,
        ).show(activity.supportFragmentManager, AlertDialogFragment.TAG)
    }

    /**
     * Generic popup for exceeding the single batch operation limit (remove members / block / remove from blocklist, also shared by ContactAdapter add members).
     * Single "Got it" button; [maxCount] fills in the limit in the text.
     */
    fun showBatchMemberCountLimitDialog(activity: FragmentActivity, maxCount: Int) {
        AlertDialogFragment.newInstance(
            titleRes = 0,
            contentStr = getStr(
                R.string.universal_batch_member_count_limit_popup_content, maxCount,
            ),
            negativeRes = null,
            positiveRes = R.string.universal_i_got_it_button,
        ).show(activity.supportFragmentManager, AlertDialogFragment.TAG)
    }

    /**
     * Unified dispatch entry when a toggle exceeds a limit; picks the text by which limit was hit (future "limit reached" cases should be added here):
     * - Total limit hit [ChannelMemberSelectionManager.Session.maxSelectable] (includes preselected; currently only for adding admins)
     *   -> admin-specific text [showAdminLimitDialog];
     * - New-selection limit hit [ChannelMemberSelectionManager.Session.maxNewSelectable] (excludes preselected; all batch scenarios)
     *   -> generic single-batch limit text [showBatchMemberCountLimitDialog].
     *
     * If both are hit, the total limit (more specific) takes precedence. Nothing is shown if the session is missing or no limit is hit.
     */
    fun showSelectionLimitDialog(activity: FragmentActivity) {
        val session = ChannelMemberSelectionManager.session.value ?: return
        val maxSelectable = session.maxSelectable
        if (maxSelectable != null && session.selectedItems.size >= maxSelectable) {
            showAdminLimitDialog(activity)
            return
        }
        val maxNewSelectable = session.maxNewSelectable
        val newCount = (session.selectedItems.keys - session.preselectedPubkeys).size
        if (maxNewSelectable != null && newCount >= maxNewSelectable) {
            showBatchMemberCountLimitDialog(activity, maxNewSelectable)
        }
    }

    fun submit(activity: FragmentActivity) {
        val session = ChannelMemberSelectionManager.session.value ?: return
        if (session.selectedItems.isEmpty()) return
        when (session.action) {
            RouterMap.Contact.Channel.MemberEdit.Action.REMOVE_MEMBER -> {
                confirmAndRemove(activity, session.channelId, session.pubkeys)
            }

            RouterMap.Contact.Channel.MemberEdit.Action.ADD_ADMIN -> {
                val newPubkeys = session.selectedItems.keys - session.preselectedPubkeys
                // The Done button is already disabled based on "non-preselected selections"; this is only a defensive fallback, no Toast.
                if (newPubkeys.isEmpty()) return
                doAppointAdmins(activity, session.channelId, newPubkeys.toList())
            }

            RouterMap.Contact.Channel.MemberEdit.Action.BLACKLIST_MEMBER -> {
                confirmAndBlacklist(activity, session.channelId, session.pubkeys)
            }

            RouterMap.Contact.Channel.MemberEdit.Action.REMOVE_BLACKLIST -> {
                confirmAndRemoveBlacklist(activity, session.channelId, session.pubkeys)
            }

            RouterMap.Contact.Channel.MemberEdit.Action.TRANSFER_OWNER -> {
                val target = session.selectedItems.values.firstOrNull() ?: return
                val name = target.name
                val content =
                    getStr(R.string.channel_transfer_invite_new_owner_confirm_popup_content, name)
                activity.supportFragmentManager.setFragmentResultListener(
                    AlertDialogFragment.REQUEST_KEY, activity
                ) { _, bundle ->
                    if (bundle.getBoolean(AlertDialogFragment.RESULT_IS_POSITIVE_KEY)) {
                        activity.lifecycleScope.launch {
                            activity.showLoadingDialog()
                            ChannelRepository.channelOwnerTransfer(
                                session.channelId, ChannelOwnerTransferReq(target.pubkey)
                            ).catchApiHttpException {
                                Toaster.show(ApiError.convert(it).message)
                                activity.dismissLoadingDialog()
                            }.collect { res ->
                                CoroutineEventBus.tryPostSticky(
                                    ChannelOwnerTransferEvent(
                                        ChannelOwnerTransferCache.addCache(listOf(res))
                                    )
                                )
                                activity.finish()
                            }
                        }
                    }
                }
                AlertDialogFragment.newInstance(
                    0, content, io.mosavi.android.base.R.string.universal_cancel_button,
                    R.string.universal_ok_button
                ).show(activity.supportFragmentManager, AlertDialogFragment.TAG)
            }

            else -> {
                L.w("[member-edit] submit unsupported action=${session.action}")
            }
        }
    }

    private fun confirmAndRemove(
        activity: FragmentActivity,
        channelId: String,
        pubkeys: List<String>,
    ) {
        activity.supportFragmentManager.setFragmentResultListener(
            RemoveAlertFragment.REQUEST_KEY, activity,
        ) { _, bundle ->
            if (bundle.getBoolean(RemoveAlertFragment.IS_DONE)) {
                doRemove(activity, channelId, pubkeys)
            }
        }
        RemoveAlertFragment
            .newInstance(R.string.channel_member_list_remove_confirm_popup_content)
            .show(activity.supportFragmentManager, RemoveAlertFragment.TAG)
    }

    private fun doRemove(
        activity: FragmentActivity,
        channelId: String,
        pubkeys: List<String>,
    ) {
        val loadingHost = activity as? BaseRootActivity
        loadingHost?.showLoadingDialog(isCanCancel = false)
        activity.lifecycleScope.launch {
            ChannelRepository.removeMembers(channelId, RemoveMembersRequest(pubkeys))
                .catchApiHttpException { e ->
                    loadingHost?.dismissLoadingDialog()
                    Toaster.show(ApiError.convert(e).message)
                }
                .collect { res ->
                    ChannelManager.saveChannelMetadata(res.metadata)
                    loadingHost?.dismissLoadingDialog()
                    L.i("[member-edit] remove succeeded=${res.succeeded.size} failed=${res.failed.size}")
                    ChannelMemberSelectionManager.end()
                    CoroutineEventBus.tryPost(ChannelMemberChangedEvent(channelId))
                }
        }
    }

    /**
     * Confirmation popup before blocking (title "Block" + consequences); on confirm calls [doBlacklist] to submit `POST /v1/channels/{channelId}/blacklist`.
     */
    private fun confirmAndBlacklist(
        activity: FragmentActivity,
        channelId: String,
        pubkeys: List<String>,
    ) {
        activity.supportFragmentManager.setFragmentResultListener(
            AlertDialogFragment.REQUEST_KEY, activity,
        ) { _, bundle ->
            if (bundle.getBoolean(AlertDialogFragment.RESULT_IS_POSITIVE_KEY)) {
                doBlacklist(activity, channelId, pubkeys)
            }
        }
        ChannelHelper.showBlockMemberDialog(activity.supportFragmentManager)
    }

    private fun doBlacklist(
        activity: FragmentActivity,
        channelId: String,
        pubkeys: List<String>,
    ) {
        val loadingHost = activity as? BaseRootActivity
        loadingHost?.showLoadingDialog(isCanCancel = false)
        activity.lifecycleScope.launch {
            ChannelRepository.addBlacklist(channelId, AddBlacklistRequest(pubkeys))
                .catchApiHttpException { e ->
                    loadingHost?.dismissLoadingDialog()
                    Toaster.show(ApiError.convert(e).message)
                }
                .collect { res ->
                    loadingHost?.dismissLoadingDialog()
                    L.i("[member-edit] blacklist succeeded=${res.succeeded.size} failed=${res.failed.size}")
                    ChannelMemberSelectionManager.end()
                    CoroutineEventBus.tryPost(ChannelMemberChangedEvent(channelId))
                }
        }
    }

    /**
     * Confirmation popup before removing from the blocklist; on confirm calls [doRemoveBlacklist] to submit `POST /v1/channels/{channelId}/blacklist/remove`.
     */
    private fun confirmAndRemoveBlacklist(
        activity: FragmentActivity,
        channelId: String,
        pubkeys: List<String>,
    ) {
        activity.supportFragmentManager.setFragmentResultListener(
            AlertDialogFragment.REQUEST_KEY, activity,
        ) { _, bundle ->
            if (bundle.getBoolean(AlertDialogFragment.RESULT_IS_POSITIVE_KEY)) {
                doRemoveBlacklist(activity, channelId, pubkeys)
            }
        }
        AlertDialogFragment.newInstance(
            titleRes = 0,
            contentRes = R.string.channel_profile_manage_ban_list_remove_popup_content,
            negativeRes = io.mosavi.android.base.R.string.universal_cancel_button,
            positiveRes = R.string.universal_ok_button,
        ).show(activity.supportFragmentManager, AlertDialogFragment.TAG)
    }

    private fun doRemoveBlacklist(
        activity: FragmentActivity,
        channelId: String,
        pubkeys: List<String>,
    ) {
        val loadingHost = activity as? BaseRootActivity
        loadingHost?.showLoadingDialog(isCanCancel = false)
        activity.lifecycleScope.launch {
            ChannelRepository.removeBlacklist(channelId, RemoveBlacklistRequest(pubkeys))
                .catchApiHttpException { e ->
                    loadingHost?.dismissLoadingDialog()
                    Toaster.show(ApiError.convert(e).message)
                }
                .collect {
                    loadingHost?.dismissLoadingDialog()
                    L.i("[member-edit] remove blacklist count=${pubkeys.size}")
                    ChannelMemberSelectionManager.end()
                    CoroutineEventBus.tryPost(ChannelMemberChangedEvent(channelId))
                }
        }
    }

    private fun doAppointAdmins(
        activity: FragmentActivity,
        channelId: String,
        pubkeys: List<String>,
    ) {
        val loadingHost = activity as? BaseRootActivity
        loadingHost?.showLoadingDialog(isCanCancel = false)
        activity.lifecycleScope.launch {
            ChannelRepository.appointAdmins(channelId, AppointAdminsRequest(pubkeys))
                .catchApiHttpException { e ->
                    loadingHost?.dismissLoadingDialog()
                    Toaster.show(ApiError.convert(e).message)
                }
                .collect { res ->
                    loadingHost?.dismissLoadingDialog()
                    L.i("[member-edit] appoint admins succeeded=${res.succeeded.size} failed=${res.failed.size}")
                    // Persist the local role immediately instead of waiting for the WS UPDATE_METADATA round trip
                    res.succeeded.forEach {
                        ChannelMemberRepo.instance.updateRole(channelId, it, ChannelMemberRole.ADMIN.value)
                    }
                    ChannelMemberSelectionManager.end()
                    CoroutineEventBus.tryPost(ChannelMemberChangedEvent(channelId))
                }
        }
    }
}
