package io.mosavi.android.contact.channel.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import io.mosavi.android.base.compose.theme.MossColors
import io.mosavi.android.base.compose.widget.MossEmptyView
import io.mosavi.android.base.compose.widget.MossPreviewColumn
import io.mosavi.android.base.compose.widget.MossSearchBar
import io.mosavi.android.base.compose.widget.ToolbarWidget
import io.mosavi.android.contact.R
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.model.schema.ChannelMetadata

@Composable
fun ChannelsScreen(
    channels: List<ChannelMetadata>,
    notificationCount: Int,
    onBackClick: () -> Unit,
    onNotificationClick: () -> Unit,
    onChannelClick: (ChannelMetadata) -> Unit,
    onSearchClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MossColors.pageBg)
            .windowInsetsPadding(WindowInsets.statusBars),
    ) {
        var query by remember { mutableStateOf("") }
        val filtered = remember(channels, query) {
            if (query.isBlank()) {
                channels
            } else {
                channels.filter {
                    val name = it.remark?.takeIf { r -> r.isNotEmpty() } ?: it.name
                    name.contains(query, ignoreCase = true)
                }
            }
        }
        ToolbarWidget(
            titleRes = R.string.channel_terms_channel_titlecase,
            rightRes = io.mosavi.android.resource.R.drawable.ic_menu_group_notices,
            badge = notificationCount > 0,
            onBackClick = onBackClick,
            onRightClick = onNotificationClick,
        )
        MossSearchBar(stringResource(R.string.universal_search), onSearchClick)
        ChannelList(
            channels = filtered,
            onChannelClick = onChannelClick,
        )
    }
}

@Composable
private fun ChannelList(
    channels: List<ChannelMetadata>,
    onChannelClick: (ChannelMetadata) -> Unit,
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MossColors.pageBg)
    ) {
        items(items = channels, key = { it.id }) { channel ->
            ChannelRow(
                channel = channel,
                showDivider = channel !== channels.last(),
                onClick = { onChannelClick(channel) },
            )
        }
        if (channels.isNotEmpty()) {
            item(key = "channel_total") {
                ChannelTotal(
                    size = channels.size,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                )
            }
        } else {
            item(key = "channel_empty") {
                MossEmptyView(
                    text = stringResource(R.string.empty_list_contact_saved_channel),
                    modifier = Modifier
                        .fillParentMaxSize()
                        .background(MossColors.containerBg),
                )
            }
        }
    }
}

@Composable
private fun ChannelRow(
    channel: ChannelMetadata,
    showDivider: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .background(MossColors.containerBg)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(),
                onClick = onClick,
            ),
    ) {
        Row(
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AsyncImage(
                model = channel.picture,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                placeholder = painterResource(
                    io.mosavi.android.resource.R.drawable.ic_channel_default,
                ),
                error = painterResource(
                    io.mosavi.android.resource.R.drawable.ic_channel_default,
                ),
                fallback = painterResource(
                    io.mosavi.android.resource.R.drawable.ic_channel_default,
                ),
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(3.dp)),
            )
            Spacer(modifier = Modifier.width(16.dp))
            ChannelName(
                channel = channel,
                modifier = Modifier.weight(1f),
            )
        }
        if (showDivider) {
            HorizontalDivider(
                thickness = 0.3.dp,
                color = MossColors.componentStroke,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 70.dp),
            )
        }
    }
}

@Composable
private fun ChannelName(
    channel: ChannelMetadata,
    modifier: Modifier = Modifier,
) {
    val showName = channel.remark?.takeIf { it.isNotEmpty() } ?: channel.name
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = showName,
            color = MossColors.textSecondary,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            lineHeight = 20.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Text(
            text = " (${channel.memberCount})",
            color = MossColors.textPlaceholder,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            lineHeight = 20.sp,
            maxLines = 1,
        )
    }
}

@Composable
private fun ChannelTotal(
    size: Int, modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = getStr(R.string.channel_terms_channel_count_text, size.toString()),
            color = MossColors.textPlaceholder,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            lineHeight = 20.sp,
            maxLines = 1,
        )
    }
}

@Composable
@Preview
private fun PreviewChannelsScreen() {
    val sample = listOf(
        ChannelMetadata().apply {
            id = "1"
            name = "ChannelName"
            memberCount = 6
        },
        ChannelMetadata().apply {
            id = "2"
            name = "ChannelAAAPena Norma AAA Hello World"
            memberCount = 200
        },
    )
    MossPreviewColumn {
        ChannelsScreen(
            channels = sample,
            notificationCount = 1,
            onBackClick = {},
            onNotificationClick = {},
            onChannelClick = {},
            onSearchClick = {},
        )
    }
}