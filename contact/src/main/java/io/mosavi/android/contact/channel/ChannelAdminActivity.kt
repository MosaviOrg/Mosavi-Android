package io.mosavi.android.contact.channel

import android.os.Bundle
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import io.mosavi.android.base.activity.BaseComposeVMActivity
import io.mosavi.android.base.compose.ext.noRippleClickable
import io.mosavi.android.base.compose.theme.MossColors
import io.mosavi.android.base.compose.widget.MossPreviewColumn
import io.mosavi.android.base.compose.widget.ToolbarWidget
import io.mosavi.android.base.data.ChannelRepository
import io.mosavi.android.base.eventbus.CoroutineEventBus
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.model.eventbus.ChannelMemberChangedEvent
import io.mosavi.android.base.util.ToasterExt
import io.mosavi.android.base.util.catchApiHttpException
import io.mosavi.android.base.vm.createViewModel
import io.mosavi.android.contact.R
import io.mosavi.android.contact.channel.vm.ChannelAdminVM
import io.mosavi.android.contact.channel.widget.ChannelMemberAvatar
import io.mosavi.android.sdk.model.ApiError
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.req.RevokeAdminsRequest
import io.mosavi.android.sdk.model.res.ChannelMemberRes
import io.mosavi.android.sdk.model.res.ChannelMemberRoleRes
import io.mosavi.android.sdk.model.schema.ChannelMemberRole
import io.mosavi.android.sdk.repo.normal.ChannelMemberRepo
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.RemoteConfigUtils
import com.hjq.toast.Toaster
import com.xiaojinzi.component.anno.AttrValueAutowiredAnno
import com.xiaojinzi.component.anno.RouterAnno
import com.xiaojinzi.component.impl.Router
import kotlinx.coroutines.launch

@RouterAnno(path = RouterMap.Contact.Channel.Admin.PATH)
class ChannelAdminActivity : BaseComposeVMActivity<ChannelAdminVM>() {

    @AttrValueAutowiredAnno
    var channelId: String? = null

    private var admins by mutableStateOf<List<ChannelMemberRes>>(emptyList())
    private var isOwner by mutableStateOf(false)

    override fun obtainViewModel(): ChannelAdminVM = createViewModel<ChannelAdminVM>().value

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val cid = channelId
        if (cid.isNullOrEmpty()) {
            finish()
            return
        }
        val mePubkey = UserManager.getCurrentUserProfile()?.pubkey
        isOwner = mePubkey != null &&
                ChannelMemberRepo.instance.query(cid, mePubkey)?.role ==
                ChannelMemberRole.OWNER.value
        observeViewModel()
        registerRevokeResultListener(cid)
        viewModel.start(cid)
    }

    private fun registerRevokeResultListener(channelId: String) {
        supportFragmentManager.setFragmentResultListener(
            RevokeChannelAdminFragment.REQUEST_KEY, this,
        ) { _, bundle ->
            if (!bundle.getBoolean(RevokeChannelAdminFragment.IS_CONFIRMED)) return@setFragmentResultListener
            val pubkey = bundle.getString(RevokeChannelAdminFragment.RESULT_PUBKEY).orEmpty()
            if (pubkey.isEmpty()) return@setFragmentResultListener
            doRevokeAdmin(channelId, pubkey)
        }
    }

    private fun observeViewModel() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.CREATED) {
                viewModel.uiSharedState.collect { state ->
                    if (state is UiState.Success) admins = state.data
                }
            }
        }
        // Refresh the list after member changes such as adding/removing admins: the edit page sends the event while this page is STOPPED beneath it,
        // so collect with a long-lived launch (CoroutineEventBus replay=0, so nothing is missed).
        lifecycleScope.launch {
            CoroutineEventBus.subscribe(ChannelMemberChangedEvent::class).collect { event ->
                if (event.channelId == channelId) viewModel.refresh()
            }
        }
    }

    @Composable
    override fun ColumnScope.RenderContent() {
        ChannelAdminScreen(
            admins = admins,
            isOwner = isOwner,
            onBackClick = { finish() },
            onMemberClick = { openProfile(it.pubkey) },
            onRemoveClick = ::onRemoveAdmin,
            onAddMemberClick = ::openAddAdmin,
        )
    }

    private fun openProfile(pubkey: String) {
        val pk = pubkey.takeIf { it.isNotEmpty() } ?: return
        Router.with(this)
            .host(RouterMap.Contact.HOST)
            .path(RouterMap.Contact.Profile.PATH)
            .putString(RouterMap.Contact.Profile.Params.PUBKEY, pk)
            .putInt(
                RouterMap.Contact.Profile.Params.TYPE,
                RouterMap.Contact.Profile.Type.NORMAL,
            )
            .forward()
    }

    private fun onRemoveAdmin(member: ChannelMemberRes) {
        val pubkey = member.pubkey.takeIf { it.isNotEmpty() } ?: return
        val name = member.getShowName()
        RevokeChannelAdminFragment
            .newInstance(pubkey = pubkey, name = name)
            .show(supportFragmentManager, RevokeChannelAdminFragment.TAG)
    }

    private fun doRevokeAdmin(channelId: String, pubkey: String) {
        showLoadingDialog(isCanCancel = false)
        lifecycleScope.launch {
            ChannelRepository.revokeAdmins(channelId, RevokeAdminsRequest(listOf(pubkey)))
                .catchApiHttpException { e ->
                    dismissLoadingDialog()
                    Toaster.show(ApiError.convert(e).message)
                }
                .collect { res ->
                    dismissLoadingDialog()
                    L.i("[channel-admin] revoke admins succeeded=${res.succeeded.size} failed=${res.failed.size}")
                    if (res.succeeded.isNotEmpty()) {
                        ToasterExt.showCustomContent(getString(R.string.group_manage_admin_removed_toast))
                    }
                    // Persist the local role immediately instead of waiting for the WS UPDATE_METADATA round trip
                    res.succeeded.forEach {
                        ChannelMemberRepo.instance.updateRole(channelId, it, ChannelMemberRole.NORMAL.value)
                    }
                    // This page subscribes to the event and refreshes itself; the member list and blocklist pages refresh too
                    CoroutineEventBus.tryPost(ChannelMemberChangedEvent(channelId))
                }
        }
    }

    private fun openAddAdmin() {
        val cid = channelId ?: return
        Router.with(this)
            .host(RouterMap.Contact.HOST)
            .path(RouterMap.Contact.Channel.MemberEdit.PATH)
            .putString(RouterMap.Contact.Channel.MemberEdit.Params.CHANNEL_ID, cid)
            .putString(
                RouterMap.Contact.Channel.MemberEdit.Params.ACTION,
                RouterMap.Contact.Channel.MemberEdit.Action.ADD_ADMIN,
            )
            .forward()
    }
}

@Preview
@Composable
private fun PreviewChannelAdminScreenWithAdmins() {
    val sample = listOf(
        ChannelMemberRes(
            alias = "APena Norma",
            channelId = "preview",
            isHidden = false,
            joinedAt = 0,
            pubkey = "admin1",
            role = ChannelMemberRoleRes.ADMIN,
        ),
        ChannelMemberRes(
            alias = "APena Norma 2",
            channelId = "preview",
            isHidden = false,
            joinedAt = 0,
            pubkey = "admin2",
            role = ChannelMemberRoleRes.ADMIN,
        ),
    )
    MossPreviewColumn {
        ChannelAdminScreen(
            admins = sample,
            isOwner = true,
            onBackClick = {},
            onMemberClick = {},
            onRemoveClick = {},
            onAddMemberClick = {},
        )
    }
}

@Preview
@Composable
private fun PreviewChannelAdminScreenEmptyOwner() {
    MossPreviewColumn {
        ChannelAdminScreen(
            admins = emptyList(),
            isOwner = true,
            onBackClick = {},
            onMemberClick = {},
            onRemoveClick = {},
            onAddMemberClick = {},
        )
    }
}

@Composable
private fun ColumnScope.ChannelAdminScreen(
    admins: List<ChannelMemberRes>,
    isOwner: Boolean,
    onBackClick: () -> Unit,
    onMemberClick: (ChannelMemberRes) -> Unit,
    onRemoveClick: (ChannelMemberRes) -> Unit,
    onAddMemberClick: () -> Unit,
) {
    val maxAdminCount = RemoteConfigUtils.getChatConfig().channelAdminMaxCount
    // When the admin count reaches/exceeds the limit, the "Add Members" entry stays as the first list item but becomes a non-clickable hint.
    val canAddMore = admins.size < maxAdminCount
    ToolbarWidget(onBackClick = onBackClick)
    Text(
        text = stringResource(R.string.channel_profile_manage_admin_menu),
        color = MossColors.textSecondary,
        fontSize = 18.sp,
        fontWeight = FontWeight.SemiBold,
        lineHeight = 26.sp,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(modifier = Modifier.height(16.dp))
    TipsSection()
    Spacer(modifier = Modifier.height(32.dp))
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = 35.dp, bottom = 40.dp, end = 35.dp),
    ) {
        if (isOwner) {
            item(key = "add_admin_entry") {
                AddMemberRow(
                    enabled = canAddMore,
                    maxAdminCount = maxAdminCount,
                    // Only when no admins follow is the add entry the last item, which needs the bottom edge
                    showBottomDivider = admins.isEmpty(),
                    onClick = onAddMemberClick,
                )
            }
        }
        adminRows(
            admins = admins,
            isOwner = isOwner,
            onMemberClick = onMemberClick,
            onRemoveClick = onRemoveClick,
        )
    }
}

@Composable
private fun TipsSection() {
    val tipsText = stringResource(
        R.string.channel_profile_manage_admin_permissions_and_limit_tips,
        RemoteConfigUtils.getChatConfig().channelAdminMaxCount.toString(),
    )
    val tips = remember(tipsText) { tipsText.split("\n") }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 32.dp, top = 16.dp, end = 32.dp, bottom = 16.dp),
    ) {
        tips.forEachIndexed { index, line ->
            if (index > 0) Spacer(modifier = Modifier.height(8.dp))
            BulletText(text = line)
        }
    }
}

@Composable
private fun BulletText(text: String) {
    Row(verticalAlignment = Alignment.Top) {
        Text(
            text = stringResource(io.mosavi.android.base.R.string.universal_bullet),
            color = MossColors.textSecondary,
            fontSize = 14.sp,
            lineHeight = 18.sp,
            modifier = Modifier.width(14.dp),
        )
        Text(
            text = text,
            color = MossColors.textSecondary,
            fontSize = 14.sp,
            lineHeight = 18.sp,
            modifier = Modifier.weight(1f),
        )
    }
}

private fun LazyListScope.adminRows(
    admins: List<ChannelMemberRes>,
    isOwner: Boolean,
    onMemberClick: (ChannelMemberRes) -> Unit,
    onRemoveClick: (ChannelMemberRes) -> Unit,
) {
    itemsIndexed(items = admins, key = { _, it -> "admin_${it.pubkey}" }) { index, member ->
        AdminRow(
            member = member,
            isOwner = isOwner,
            showBottomDivider = index == admins.lastIndex,
            onClick = { onMemberClick(member) },
            onRemoveClick = { onRemoveClick(member) },
        )
    }
}

@Composable
private fun AdminRow(
    member: ChannelMemberRes,
    isOwner: Boolean,
    showBottomDivider: Boolean,
    onClick: () -> Unit,
    onRemoveClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .noRippleClickable(onClick = onClick),
    ) {
        HorizontalDivider(
            thickness = 1.dp,
            color = MossColors.componentStroke,
            modifier = Modifier.align(Alignment.TopStart),
        )
        Row(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ChannelMemberAvatar(member.avatar)
            Spacer(modifier = Modifier.width(16.dp))
            Text(
                text = member.getShowName(),
                color = MossColors.textSecondary,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                lineHeight = 20.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (isOwner) {
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.group_manage_admin_remove_btn),
                    color = colorResource(io.mosavi.android.resource.R.color.text_color_moments),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Normal,
                    lineHeight = 18.sp,
                    modifier = Modifier.noRippleClickable(onClick = onRemoveClick),
                )
            }
        }
        if (showBottomDivider) {
            HorizontalDivider(
                thickness = 1.dp,
                color = MossColors.componentStroke,
                modifier = Modifier.align(Alignment.BottomStart),
            )
        }
    }
}

@Composable
private fun AddMemberRow(
    enabled: Boolean,
    maxAdminCount: Int,
    showBottomDivider: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(54.dp)
            // When the limit is reached the entry is not clickable and is shown only as a hint
            .let { if (enabled) it.noRippleClickable(onClick = onClick) else it },
    ) {
        HorizontalDivider(
            thickness = 1.dp,
            color = MossColors.componentStroke,
            modifier = Modifier.align(Alignment.TopStart),
        )
        Row(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = painterResource(
                    if (enabled) {
                        io.mosavi.android.resource.R.drawable.ic_channel_member_add
                    } else {
                        io.mosavi.android.resource.R.drawable.icon_add_member_disabled
                    },
                ),
                contentDescription = null,
                tint = Color.Unspecified,
                modifier = Modifier.size(24.dp),
            )
            Spacer(modifier = Modifier.width(22.dp))
            Text(
                text = if (enabled) {
                    stringResource(R.string.channel_profile_manage_admin_add_member)
                } else {
                    stringResource(
                        R.string.channel_profile_manage_admin_limit_reached_tip,
                        maxAdminCount.toString(),
                    )
                },
                color = if (enabled) MossColors.textSecondary else MossColors.textDisabled,
                fontSize = 14.sp,
                fontWeight = FontWeight.Normal,
                lineHeight = 18.sp,
            )
        }
        if (showBottomDivider) {
            HorizontalDivider(
                thickness = 1.dp,
                color = MossColors.componentStroke,
                modifier = Modifier.align(Alignment.BottomStart),
            )
        }
    }
}
