package io.mosavi.android.contact.channel.vm

import androidx.lifecycle.viewModelScope
import io.mosavi.android.base.data.ChannelRepository
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.util.catchApiHttpException
import io.mosavi.android.base.vm.BaseVM
import io.mosavi.android.contact.R
import io.mosavi.android.sdk.model.ApiError
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.model.req.DeleteChannelNoticesReq
import io.mosavi.android.sdk.model.res.ChannelNoticeItem
import io.mosavi.android.sdk.model.res.ChannelOwnerTransferStatus
import io.mosavi.android.sdk.nostr.data.utils.EncodingUtils
import io.mosavi.android.sdk.repo.normal.ChannelMetadataRepo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ChannelNotificationVM : BaseVM<List<Any>>() {

    private val _uiDeleteSharedState = MutableSharedFlow<UiState<String?>>(1)

    val uiDeleteSharedState: SharedFlow<UiState<String?>> = _uiDeleteSharedState

    /**
     * `GET /v1/channels/notices`: Fetch the channel notification list.
     *
     * After reading, the server advances the read watermark and clears the badge across devices; no client-side compensation is needed.
     * Emits `List<ChannelNoticeItem>` on success; emits `UiState.Error` on failure.
     */
    fun loadData() {
        viewModelScope.launch {
            _uiSharedState.emit(UiState.Loading())
            ChannelRepository.channelNotices()
                .catchApiHttpException {
                    _uiSharedState.emit(UiState.Error(ApiError.convert(it)))
                }
                .collect { res ->
                    val mpk = UserManager.getCurrentUserProfile()?.pubkey
                    withContext(Dispatchers.IO) {
                        res.notices.forEach { i -> convertNotices(mpk, i) }
                    }
                    _uiSharedState.emit(UiState.Success(res.notices))
                }
        }
    }

    /**
     * `POST /v1/channels/removeNotices`: Delete channel notifications.
     *
     * Clears all when `id == null`; deletes the given one when `id != null`. Emits the current id on success -
     * the Activity uses `data == null` to distinguish "clear list" from "remove single item".
     */
    fun deleteChannelNotification(id: String?) {
        viewModelScope.launch {
            _uiDeleteSharedState.emit(UiState.Loading())
            val req = if (id == null) {
                DeleteChannelNoticesReq()
            } else {
                DeleteChannelNoticesReq(listOf(id))
            }
            ChannelRepository.deleteChannelNotices(req)
                .catchApiHttpException {
                    _uiDeleteSharedState.emit(UiState.Error(ApiError.convert(it)))
                }
                .collect { _ ->
                    _uiDeleteSharedState.emit(UiState.Success(id))
                }
        }
    }

    fun convertNotices(mpk: String?, i: ChannelNoticeItem) {
        val gm = ChannelMetadataRepo.instance.query(i.content.channelId)
        i.content.channelName =
            gm?.channelName() ?: EncodingUtils.pubkeyShortKey(i.content.channelId)
        i.content.channelAvatar = gm?.picture
        var statusTxtId: Int
        if (i.content.fromOwnerPubkey == mpk) {
            i.content.hint = getStr(
                R.string.contacts_tab_channel_notices_channel_transfer_notice_content_initiator,
                i.content.toName ?: ""
            )
            statusTxtId =
                when (i.content.status) {
                    ChannelOwnerTransferStatus.PENDING -> {
                        R.string.contacts_tab_group_notices_group_transfer_status_pending_initiator
                    }

                    ChannelOwnerTransferStatus.EXPIRED -> {
                        R.string.contacts_tab_group_notices_group_transfer_status_expired
                    }

                    ChannelOwnerTransferStatus.ACCEPTED -> {
                        R.string.contacts_tab_group_notices_group_transfer_status_accepted_initiator
                    }

                    ChannelOwnerTransferStatus.REJECTED -> {
                        R.string.contacts_tab_group_notices_group_transfer_status_declined_initiator
                    }

                    ChannelOwnerTransferStatus.CANCELED -> {
                        R.string.contacts_tab_group_notices_group_transfer_status_withdrawn_initiator
                    }

                    null -> 0
                }
        } else {
            i.content.hint = getStr(
                R.string.contacts_tab_channel_notices_channel_transfer_notice_content_recipient,
                i.content.fromName ?: ""
            )
            statusTxtId =
                when (i.content.status) {
                    ChannelOwnerTransferStatus.PENDING -> {
                        R.string.contacts_tab_group_notices_group_transfer_status_pending_recipient
                    }

                    ChannelOwnerTransferStatus.EXPIRED -> {
                        R.string.contacts_tab_group_notices_group_transfer_status_expired
                    }

                    ChannelOwnerTransferStatus.ACCEPTED -> {
                        R.string.contacts_tab_group_notices_group_transfer_status_accepted_recipient

                    }

                    ChannelOwnerTransferStatus.REJECTED -> {
                        R.string.contacts_tab_group_notices_group_transfer_status_declined_recipient

                    }

                    ChannelOwnerTransferStatus.CANCELED -> {
                        R.string.contacts_tab_group_notices_group_transfer_status_withdrawn_recipient
                    }

                    null -> 0
                }
        }
        i.content.statusTxt = getStr(statusTxtId)
    }


}
