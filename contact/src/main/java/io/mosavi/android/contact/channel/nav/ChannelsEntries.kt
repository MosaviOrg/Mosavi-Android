package io.mosavi.android.contact.channel.nav

import android.content.Intent
import androidx.activity.compose.LocalActivity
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
import io.mosavi.android.base.compose.nav.Navigator
import io.mosavi.android.base.eventbus.CoroutineEventBus
import io.mosavi.android.base.manager.ChannelRoute
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.model.ChannelOwnerTransferUnreadEvent
import io.mosavi.android.contact.channel.ChannelNotificationActivity
import io.mosavi.android.contact.channel.screen.ChannelsScreen
import io.mosavi.android.contact.channel.vm.ChannelsVM
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.schema.ChannelMetadata
import io.mosavi.android.search.SearchActivity
import com.xiaojinzi.component.impl.Router

/**
 * Registers the Nav3 entries for the channel list flow.
 *
 * Caller: [io.mosavi.android.contact.ContactModuleNav.register].
 */
internal fun EntryProviderScope<NavKey>.installChannelsEntries(navigator: Navigator) {
    entry<ChannelRoute.Channels> {
        ChannelsEntry(navigator)
    }
}

@Composable
private fun ChannelsEntry(navigator: Navigator) {
    val activity = LocalActivity.current
    val vm: ChannelsVM = viewModel()

    var channels by remember { mutableStateOf<List<ChannelMetadata>>(emptyList()) }
    var notificationCount by remember { mutableStateOf(0) }

    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(vm, lifecycleOwner) {
        vm.loadData(lifecycleOwner)
    }

    LaunchedEffect(vm) {
        vm.uiSharedState.collect { state ->
            if (state is UiState.Success) {
                channels = state.data
            }
        }
    }

    LaunchedEffect(vm) {
        CoroutineEventBus.subscribeSticky(ChannelOwnerTransferUnreadEvent::class)
            .collect { event ->
                notificationCount = event.unreadCount
            }
    }

    ChannelsScreen(
        channels = channels,
        notificationCount = notificationCount,
        onBackClick = {
            if (!navigator.back()) activity?.finish()
        },
        onNotificationClick = {
            val host = activity ?: return@ChannelsScreen
            host.startActivity(ChannelNotificationActivity.intent(host))
        },
        onChannelClick = { channel ->
            val host = activity ?: return@ChannelsScreen
            Router.with(host)
                .host(RouterMap.Conversation.HOST)
                .path(RouterMap.Conversation.Detail.PATH)
                .addIntentFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putString(RouterMap.Conversation.Detail.Params.PUBKEY, channel.id)
                .putInt(
                    RouterMap.Conversation.Detail.Params.TYPE,
                    RouterMap.Conversation.Detail.Type.CHANNEL,
                )
                .forward()
        },
        onSearchClick = {
            val host = activity ?: return@ChannelsScreen
            host.startActivity(SearchActivity.intentBySavedChannel(host))
        }
    )
}