package io.mosavi.android.contact.channel.nav

import android.app.Activity
import android.content.Intent
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import io.mosavi.android.base.compose.nav.Navigator
import io.mosavi.android.base.ktx.isForbiddenNameBlocked
import io.mosavi.android.base.manager.ChannelRoute
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.util.dismissLoadingDialog
import io.mosavi.android.base.util.showLoadingDialog
import io.mosavi.android.contact.R
import io.mosavi.android.contact.channel.screen.ChannelCreateScreen
import io.mosavi.android.contact.channel.screen.ChannelDetailType
import io.mosavi.android.contact.channel.screen.ChannelIntroScreen
import io.mosavi.android.contact.channel.vm.ChannelCreateVM
import io.mosavi.android.media_preview.AvatarPreviewActivity
import io.mosavi.android.media_preview.SelectPhotoBottomSheetFragment
import io.mosavi.android.sdk.kv.MossKV
import io.mosavi.android.sdk.kv.MossKVKeys
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.schema.ChannelMetadata
import com.hjq.toast.Toaster
import com.xiaojinzi.component.impl.Router
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Registers the Nav3 entries for the channel create / edit flow.
 *
 * Caller: [io.mosavi.android.contact.ContactModuleNav.register].
 */
internal fun EntryProviderScope<NavKey>.installChannelCreateEntries(navigator: Navigator) {
    entry<ChannelRoute.Intro> {
        IntroEntry(navigator)
    }
    entry<ChannelRoute.CreateOrDetail> { key ->
        CreateEntry(key, navigator)
    }
}

@Composable
private fun IntroEntry(navigator: Navigator) {
    val activity = LocalActivity.current
    ChannelIntroScreen(
        onBackClick = { activity?.finish() },
        onCreateClick = { navigator.go(ChannelRoute.CreateOrDetail()) },
    )
}

@Composable
private fun CreateEntry(key: ChannelRoute.CreateOrDetail, navigator: Navigator) {
    val activity = LocalActivity.current
    val vm: ChannelCreateVM = viewModel()

    var avatarPath by rememberSaveable { mutableStateOf<String?>(null) }

    val metadataState by produceState(
        initialValue = ChannelMetadataState(
            isLoaded = !key.isModify,
            channel = null,
        ),
        key.isModify,
        key.channelId,
    ) {
        val cid = key.channelId
        value = if (key.isModify && cid != null) {
            ChannelMetadataState(
                isLoaded = true,
                channel = withContext(Dispatchers.IO) {
                    val c = vm.getChannelMetadata(cid)
                    avatarPath = c?.picture
                    return@withContext c
                },
            )
        } else {
            ChannelMetadataState(
                isLoaded = true,
                channel = null,
            )
        }
    }

    LaunchedEffect(key.isModify, metadataState, activity) {
        if (key.isModify && metadataState.isLoaded && metadataState.channel == null) {
            if (!navigator.back()) {
                activity?.finish()
            }
        }
    }

    if (key.isModify && !metadataState.isLoaded) {
        return
    }

    if (key.isModify && metadataState.channel == null) {
        return
    }

    LaunchedEffect(vm) {
        vm.uiAvatarSharedState.collect { state ->
            when (state) {
                is UiState.Loading -> activity?.showLoadingDialog()
                is UiState.Success -> {
                    activity?.dismissLoadingDialog()
                    avatarPath = state.data
                }

                is UiState.Error -> {
                    activity?.dismissLoadingDialog()
                    avatarPath = null
                }

                else -> Unit
            }
        }
    }

    LaunchedEffect(vm) {
        vm.uiSharedState.collect { state ->
            when (state) {
                is UiState.Loading -> activity?.showLoadingDialog()
                is UiState.Success -> {
                    activity?.dismissLoadingDialog()
                    if (key.isModify) {
                        activity?.finish()
                    } else {
                        navigateAfterCreate(activity, state.data)
                    }
                }

                is UiState.Error -> {
                    activity?.dismissLoadingDialog()
                    Toaster.show(state.e.message)
                }

                else -> Unit
            }
        }
    }

    val fa = activity as? FragmentActivity
    DisposableEffect(fa) {
        if (fa == null) return@DisposableEffect onDispose { }
        fa.supportFragmentManager.setFragmentResultListener(
            SelectPhotoBottomSheetFragment.REQUEST_KEY,
            fa,
        ) { requestKey, result ->
            if (requestKey == SelectPhotoBottomSheetFragment.REQUEST_KEY) {
                result.getStringArrayList(SelectPhotoBottomSheetFragment.ARGS_FILE_PATHS)
                    ?.getOrNull(0)?.let { path -> vm.uploadAvatar(path) }
            }
        }
        onDispose {
            fa.supportFragmentManager.clearFragmentResultListener(
                SelectPhotoBottomSheetFragment.REQUEST_KEY,
            )
        }
    }

    // Render as read-only DETAIL first and switch to EDIT once permission is confirmed, so users without permission never briefly see an editable UI before the async result returns.
    val detailType by produceState(
        initialValue = if (key.isModify) ChannelDetailType.DETAIL else ChannelDetailType.CREATE,
        key.channelId,
        key.isModify,
    ) {
        if (key.isModify) {
            val canEdit = withContext(Dispatchers.IO) { vm.canEditChannel(key.channelId) }
            value = if (canEdit) ChannelDetailType.EDIT else ChannelDetailType.DETAIL
        }
    }
    val avatarPreviewLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.getStringExtra(AvatarPreviewActivity.ARGS_URL)?.let {
                avatarPath = it
            }
        }
    }
    ChannelCreateScreen(
        detailType = detailType,
        initialName = metadataState.channel?.name.orEmpty(),
        initialIntro = metadataState.channel?.introduction,
        avatarPath = avatarPath,
        onBackClick = {
            if (!navigator.back()) activity?.finish()
        },
        onConfirm = { name, intro ->
            val cid = key.channelId
            if (name.isForbiddenNameBlocked() || intro?.isForbiddenNameBlocked() == true) {
                return@ChannelCreateScreen
            }
            if (key.isModify && cid != null) {
                vm.modifyChannel(cid, name, avatarPath, intro)
            } else {
                vm.createChannel(name, avatarPath, intro)
            }
        },
        onAvatarClick = {
            if (key.isModify) {
                val host = activity ?: return@ChannelCreateScreen
                avatarPreviewLauncher.launch(
                    AvatarPreviewActivity.intent(
                        context = host,
                        url = avatarPath?.takeIf(String::isNotBlank)
                            ?: "android.resource://${host.packageName}/" +
                            io.mosavi.android.resource.R.drawable.ic_save_default_channel,
                        isSelf = detailType == ChannelDetailType.EDIT,
                        showMoreMenu = detailType == ChannelDetailType.EDIT,
                    ),
                )
                return@ChannelCreateScreen
            }
            val host = fa ?: return@ChannelCreateScreen
            SelectPhotoBottomSheetFragment.newInstance(
                selectType = SelectPhotoBottomSheetFragment.ALL,
                isCropImage = true,
            ).show(host.supportFragmentManager, SelectPhotoBottomSheetFragment.TAG)
        },
    )
}

private fun navigateAfterCreate(host: Activity?, channelId: String) {
    Router.with(host)
        .host(RouterMap.Conversation.HOST)
        .path(RouterMap.Conversation.Detail.PATH)
        .addIntentFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
        .putString(RouterMap.Conversation.Detail.Params.PUBKEY, channelId)
        .putInt(
            RouterMap.Conversation.Detail.Params.TYPE,
            RouterMap.Conversation.Detail.Type.CHANNEL,
        )
        .forward {
            Router.with(host)
                .host(RouterMap.Contact.HOST)
                .path(RouterMap.Contact.Select.PATH)
                .putInt(
                    RouterMap.Contact.Select.Params.TYPE,
                    RouterMap.Contact.Select.Type.SELECT_MULTI,
                )
                .putString(RouterMap.Contact.Select.Params.GROUP_ID, channelId)
                .putString(
                    RouterMap.Contact.Select.Params.ACTION,
                    RouterMap.Contact.Select.SelectAction.CHANNEL_ADD_MEMBER,
                )
                .forward {
                    Toaster.show(R.string.channel_create_channel_success_toast)
                    MossKV.getSecretKV()
                        .putBoolean(MossKVKeys.ALREADY_CREATED_CHANNEL_KEY, true)
                    host?.setResult(Activity.RESULT_OK)
                    host?.finish()
                }
        }
}

private data class ChannelMetadataState(
    val isLoaded: Boolean,
    val channel: ChannelMetadata?,
)
