package io.mosavi.android.contact.channel

import android.content.Intent
import android.os.Bundle
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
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
import coil3.compose.AsyncImage
import io.mosavi.android.base.activity.BaseComposeVMActivity
import io.mosavi.android.base.compose.ext.throttleClick
import io.mosavi.android.base.compose.theme.MossColors
import io.mosavi.android.base.compose.widget.MossPreviewColumn
import io.mosavi.android.base.compose.widget.NegativeButton
import io.mosavi.android.base.compose.widget.ToolbarWidget
import io.mosavi.android.base.manager.RouterCheckInterceptor
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.vm.createViewModel
import io.mosavi.android.contact.R
import io.mosavi.android.contact.channel.vm.ChannelJoinVM
import io.mosavi.android.contact.model.JoinMode
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.model.res.ChannelMetadataRes
import com.hjq.toast.Toaster
import com.xiaojinzi.component.anno.AttrValueAutowiredAnno
import com.xiaojinzi.component.anno.RouterAnno
import com.xiaojinzi.component.impl.Router
import kotlinx.coroutines.launch

@RouterAnno(
    host = RouterMap.Contact.Channel.HOST,
    interceptorNames = [RouterCheckInterceptor.CHANNEL_INFO_INTERCEPTOR]
)
class ChannelJoinActivity : BaseComposeVMActivity<ChannelJoinVM>() {

    @AttrValueAutowiredAnno
    var metadata: ChannelMetadataRes? = null

    private var channelMetadata by mutableStateOf<ChannelMetadataRes?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        channelMetadata = metadata
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.CREATED) {
                viewModel.uiSharedState.collect { state ->
                    when (state) {
                        is UiState.Loading -> showLoadingDialog()
                        is UiState.Success -> {
                            dismissLoadingDialog()
                            goConversation(state.data)
                        }

                        is UiState.Error -> {
                            dismissLoadingDialog()
                            state.e.message?.let { Toaster.show(it) }
                        }

                        UiState.Default -> Unit
                    }
                }
            }
        }
    }

    private fun goConversation(id: String) {
        Router.with(this).host(RouterMap.Conversation.HOST).path(RouterMap.Conversation.Detail.PATH)
            .addIntentFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putString(RouterMap.Conversation.Detail.Params.PUBKEY, id).putInt(
                RouterMap.Conversation.Detail.Params.TYPE,
                RouterMap.Conversation.Detail.Type.CHANNEL,
            ).forward {
                finish()
            }
    }

    override fun obtainViewModel(): ChannelJoinVM {
        return createViewModel<ChannelJoinVM>().value
    }

    @Composable
    override fun backgroundColor(): Color = MossColors.containerBg

    @Composable
    override fun ColumnScope.RenderContent() {
        ChannelJoinScreen(
            avatarUrl = channelMetadata?.avatar,
            name = channelMetadata?.name ?: "",
            subscriberCount = channelMetadata?.memberCount ?: 0,
            description = channelMetadata?.description,
            onBackClick = { finish() },
            onJoinClick = { mode ->
                val id = channelMetadata?.channelId ?: return@ChannelJoinScreen
                viewModel.joinChannel(id, mode)
            },
        )
    }
}

@Composable
@Preview
private fun PreviewChannelJoinScreen() {
    MossPreviewColumn(backgroundColor = MossColors.containerBg) {
        ChannelJoinScreen(
            avatarUrl = null,
            name = "Channel Chat",
            subscriberCount = 19999,
            description = "Internet resource sharing. Internet resource sharing. Internet resource sharing. Internet resource sharing. Internet resource sharing.",
            onBackClick = {},
            onJoinClick = {},
        )
    }
}

@Composable
private fun ColumnScope.ChannelJoinScreen(
    avatarUrl: String?,
    name: String,
    subscriberCount: Int,
    description: String?,
    onBackClick: () -> Unit,
    onJoinClick: (mode: JoinMode) -> Unit,
) {
    val textPrimary = MossColors.textPrimary
    val textSecondary = MossColors.textSecondary
    val textPlaceholder = MossColors.textPlaceholder

    var selectedMode by remember { mutableStateOf(JoinMode.Public) }

    ToolbarWidget(onBackClick = onBackClick)

    Column(
        modifier = Modifier
            .weight(1f)
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(modifier = Modifier.height(45.dp))

        ChannelAvatar(avatarUrl = avatarUrl)

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = name,
            color = textPrimary,
            fontSize = 24.sp,
            fontWeight = FontWeight.SemiBold,
            lineHeight = 32.sp,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = getStr(
                R.string.channel_share_link_landing_page_member_count,
                subscriberCount.toString()
            ),
            color = textPlaceholder,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            lineHeight = 20.sp,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )

        if (!description.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(28.dp))

            Text(
                text = description,
                color = textSecondary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Normal,
                lineHeight = 20.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(280.dp),
            )
        }

        Spacer(modifier = Modifier.height(32.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            JoinModeOption(
                iconRes = io.mosavi.android.resource.R.drawable.ic_channel_join_public,
                title = stringResource(R.string.channel_preview_page_join_option_public_title),
                desc = stringResource(R.string.channel_preview_page_join_option_public_desc),
                selected = selectedMode == JoinMode.Public,
                onClick = { selectedMode = JoinMode.Public },
            )
            JoinModeOption(
                iconRes = io.mosavi.android.resource.R.drawable.ic_channel_join_stealth,
                title = stringResource(R.string.channel_preview_page_join_option_invisible_title),
                desc = stringResource(R.string.channel_preview_page_join_option_invisible_desc),
                selected = selectedMode == JoinMode.Stealth,
                onClick = { selectedMode = JoinMode.Stealth },
            )
        }
    }

    NegativeButton(
        R.string.channel_preview_page_join_channel_btn,
        onClick = throttleClick { onJoinClick(selectedMode) }
    )
    Spacer(
        modifier = Modifier
            .fillMaxWidth()
            .height(24.dp)
            .background(MossColors.containerBg)
    )
}

@Composable
private fun ChannelAvatar(avatarUrl: String?) {
    Box(
        modifier = Modifier
            .size(80.dp)
            .clip(RoundedCornerShape(4.dp)),
        contentAlignment = Alignment.Center,
    ) {
        if (avatarUrl.isNullOrBlank()) {
            Image(
                painter = painterResource(
                    io.mosavi.android.resource.R.drawable.ic_channel_default
                ),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(80.dp),
            )
        } else {
            AsyncImage(
                model = avatarUrl,
                contentDescription = "channel avatar",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(80.dp)
                    .clip(RoundedCornerShape(4.dp)),
            )
        }
    }
}

@Composable
private fun JoinModeOption(
    iconRes: Int,
    title: String,
    desc: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(6.dp)
    val bgColor = if (selected) MossColors.bgSelect else MossColors.secondaryContainerBg
    val borderColor = MossColors.brand4
    val titleColor = if (selected) MossColors.brand else MossColors.textSecondary
    val descColor = if (selected) MossColors.textSecondary else MossColors.textPlaceholder
    val iconTint = if (selected) MossColors.brand else MossColors.textSecondary
    val interactionSource = remember { MutableInteractionSource() }

    val baseModifier = Modifier
        .fillMaxWidth()
        .clip(shape)
        .background(bgColor)
    val borderedModifier = if (selected) {
        baseModifier.border(width = 1.dp, color = borderColor, shape = shape)
    } else {
        baseModifier
    }
    Column(
        modifier = borderedModifier
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .padding(start = 20.dp, top = 20.dp, end = 10.dp, bottom = 10.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(end = 10.dp, bottom = 10.dp)
        ) {
            Image(
                painter = painterResource(iconRes),
                contentDescription = null,
                colorFilter = ColorFilter.tint(iconTint),
                modifier = Modifier.size(28.dp),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.padding(top = 5.dp)) {
                Text(
                    text = title,
                    color = titleColor,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    lineHeight = 20.sp,
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = desc,
                    color = descColor,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Normal,
                    lineHeight = 16.sp,
                )
            }
        }
        Image(
            painter = painterResource(
                if (selected) {
                    io.mosavi.android.resource.R.drawable.ic_select_contact_selected
                } else {
                    io.mosavi.android.resource.R.drawable.ic_select_contact_normal
                }
            ),
            contentDescription = null,
            modifier = Modifier
                .align(Alignment.End)
                .size(18.dp),
        )
    }
}
