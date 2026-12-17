package io.mosavi.android.contact.channel.nav

import android.content.Intent
import androidx.activity.compose.LocalActivity
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import io.mosavi.android.base.cache.ChannelOwnerTransferCache
import io.mosavi.android.base.compose.nav.Navigator
import io.mosavi.android.base.eventbus.CoroutineEventBus
import io.mosavi.android.base.manager.ChannelRoute
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.model.eventbus.ChannelOwnerTransferEvent
import io.mosavi.android.base.ui.fragment.GroupLeaveFragment
import io.mosavi.android.base.util.dismissLoadingDialog
import io.mosavi.android.base.util.showLoadingDialog
import io.mosavi.android.contact.channel.screen.ChannelManagementScreen
import io.mosavi.android.contact.channel.vm.ChannelManagementVM
import io.mosavi.android.sdk.model.DBError
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.res.ChannelOwnerTransferStatus
import io.mosavi.android.sdk.nostr.model.ConversationRoomType
import com.xiaojinzi.component.impl.Router

/**
 * Registers the Nav3 entries for the channel management page.
 *
 * Caller: [io.mosavi.android.contact.ContactModuleNav.register].
 */
internal fun EntryProviderScope<NavKey>.installChannelManagementEntries(navigator: Navigator) {
    entry<ChannelRoute.Management> { key ->
        ChannelManagementEntry(key, navigator)
    }
}

@Composable
private fun ChannelManagementEntry(key: ChannelRoute.Management, navigator: Navigator) {
    val activity = LocalActivity.current
    val vm: ChannelManagementVM = viewModel()

    var publicSearchable by remember { mutableStateOf(false) }
    var muteAll by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var isOwner by remember { mutableStateOf(false) }
    var transferPending by remember { mutableStateOf(false) }

    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(vm, lifecycleOwner, key.channelId) {
        vm.loadData(lifecycleOwner, key.channelId)
    }

    LaunchedEffect(vm, activity) {
        vm.uiSharedState.collect { state ->
            when (state) {
                is UiState.Loading -> activity?.showLoadingDialog()
                is UiState.Success -> {
                    activity?.dismissLoadingDialog()
                    publicSearchable = state.data.metadata.publicSearchEnabled
                    muteAll = state.data.metadata.allMuted
                    name = state.data.metadata.channelName()
                    isOwner =
                        state.data.owner?.pubkey == UserManager.getCurrentUserProfile()?.pubkey
                }

                is UiState.Error -> {
                    if (state.e is DBError.NotFoundError) {
                        Router.with(activity).addIntentFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
                            .host(RouterMap.App.HOST).path(RouterMap.App.PATH).forward()
                    } else {
                        activity?.dismissLoadingDialog()
                    }
                }

                UiState.Default -> Unit
            }
        }
    }

    LaunchedEffect(vm, activity, navigator) {
        vm.disbandEvent.collect { state ->
            when (state) {
                is UiState.Loading -> activity?.showLoadingDialog()
                is UiState.Success -> {
                    activity?.dismissLoadingDialog()
                    Router.with(activity)
                        .host(RouterMap.App.HOST)
                        .path(RouterMap.App.PATH)
                        .addIntentFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
                        .forward()
                }

                is UiState.Error -> activity?.dismissLoadingDialog()

                UiState.Default -> Unit
            }
        }
    }

    LaunchedEffect(key.channelId) {
        transferPending = ChannelOwnerTransferCache.getChannelApply(key.channelId)?.let {
            it.status == ChannelOwnerTransferStatus.PENDING && it.applyId.isNotEmpty()
        } ?: false
        CoroutineEventBus.subscribeSticky(ChannelOwnerTransferEvent::class).collect { event ->
            transferPending = false
            event.items.forEach { i ->
                if (i.channelId == key.channelId) {
                    when (i.status) {
                        ChannelOwnerTransferStatus.ACCEPTED ->
                            if (transferPending && !navigator.back()) activity?.finish()

                        ChannelOwnerTransferStatus.PENDING ->
                            transferPending = i.applyId.isNotEmpty()

                        else -> transferPending = false
                    }
                }
            }
        }
    }

    ChannelManagementScreen(
        isOwner = isOwner,
        publicSearchable = publicSearchable,
        muteAll = muteAll,
        transferPending = transferPending,
        onPublicSearchableChange = { vm.updateChannelCanSearch(key.channelId, it) },
        onMuteAllChange = { vm.updateAllMute(key.channelId, it) },
        onBackClick = {
            if (!navigator.back()) activity?.finish()
        },
        onTransferClick = {
            val host = activity ?: return@ChannelManagementScreen
            if (transferPending) {
                Router.with(host)
                    .host(RouterMap.Contact.HOST)
                    .path(RouterMap.Contact.Channel.Transfer.PATH)
                    .putString(RouterMap.Contact.Channel.Params.CHANNEL_ID, key.channelId)
                    .forward()
            } else {
                Router.with(host)
                    .host(RouterMap.Contact.HOST)
                    .path(RouterMap.Contact.Channel.MemberEdit.PATH)
                    .putString(
                        RouterMap.Contact.Channel.MemberEdit.Params.CHANNEL_ID,
                        key.channelId
                    )
                    .putString(
                        RouterMap.Contact.Channel.MemberEdit.Params.ACTION,
                        RouterMap.Contact.Channel.MemberEdit.Action.TRANSFER_OWNER,
                    )
                    .forward()
            }
        },
        onAdminClick = {
            val host = activity ?: return@ChannelManagementScreen
            Router.with(host)
                .host(RouterMap.Contact.HOST)
                .path(RouterMap.Contact.Channel.Admin.PATH)
                .putString(RouterMap.Contact.Channel.Params.CHANNEL_ID, key.channelId)
                .forward()
        },
        onBlocklistClick = {
            val host = activity ?: return@ChannelManagementScreen
            Router.with(host)
                .host(RouterMap.Contact.HOST)
                .path(RouterMap.Contact.Channel.Blacklist.PATH)
                .putString(RouterMap.Contact.Channel.Blacklist.Params.CHANNEL_ID, key.channelId)
                .forward()
        },
        onDismissClick = {
            if (activity is AppCompatActivity) {
                GroupLeaveFragment.newInstance(
                    name, GroupLeaveFragment.TYPE_DISBAND, ConversationRoomType.CHANNEL
                ).show(activity.supportFragmentManager, GroupLeaveFragment.TAG)
                activity.supportFragmentManager.setFragmentResultListener(
                    GroupLeaveFragment.REQUEST_KEY, lifecycleOwner
                ) { _, bundle ->
                    if (bundle.getBoolean(GroupLeaveFragment.IS_LEAVE)) {
                        vm.disbandChannel(key.channelId)
                    }
                }
            }
        },
    )
}
