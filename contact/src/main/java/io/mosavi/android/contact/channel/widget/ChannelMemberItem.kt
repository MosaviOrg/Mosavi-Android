package io.mosavi.android.contact.channel.widget

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.mosavi.android.base.compose.ext.noRippleClickable
import io.mosavi.android.base.compose.theme.MossColors
import io.mosavi.android.contact.R
import io.mosavi.android.sdk.model.res.ChannelMemberRes
import io.mosavi.android.sdk.nostr.data.utils.EncodingUtils

@Composable
fun ChannelMemberItem(
    member: ChannelMemberRes,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showRoleIcon: Boolean = true,
    selectable: Boolean = false,
    isSelected: Boolean = false,
    enabled: Boolean = true,
    onProfileClick: (() -> Unit)? = null,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(54.dp)
            .background(MossColors.containerBg)
            .noRippleClickable(enabled = enabled, onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .alpha(if (enabled) 1f else DISABLED_ALPHA),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selectable) {
                Icon(
                    painter = painterResource(
                        if (isSelected) {
                            io.mosavi.android.resource.R.drawable.ic_select_contact_selected
                        } else {
                            io.mosavi.android.resource.R.drawable.ic_select_contact_normal
                        },
                    ),
                    contentDescription = null,
                    tint = Color.Unspecified,
                    modifier = Modifier.size(19.dp),
                )
                Spacer(modifier = Modifier.width(16.dp))
            }
            ChannelMemberAvatar(member.avatar)
            Spacer(modifier = Modifier.width(16.dp))
            // Name + role badge share the first line (badge follows the name, vertically centered in the row); alias goes on the second line;
            // the block takes the flexible middle area and the profile icon is pinned to the far right (matching Figma 35361:78865).
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = member.name?.takeIf { it.isNotEmpty() }
                            ?: EncodingUtils.pubkeyShortKey(member.pubkey),
                        color = MossColors.textSecondary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        lineHeight = 20.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        // When the name is short the badge follows it; when long the name is ellipsized first and the badge stays visible.
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (showRoleIcon) {
                        ChannelMemberRoleBadge(role = member.role, isHidden = member.isHidden)
                    }
                }
                val alias = member.alias
                if (!alias.isNullOrEmpty()) {
                    Text(
                        text = "${stringResource(R.string.universal_alias)}: $alias",
                        color = MossColors.textPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Normal,
                        lineHeight = 16.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (onProfileClick != null) {
                Spacer(modifier = Modifier.width(8.dp))
                Icon(
                    painter = painterResource(
                        io.mosavi.android.resource.R.drawable.ic_select_user_profile,
                    ),
                    contentDescription = null,
                    tint = Color.Unspecified,
                    modifier = Modifier
                        .size(24.dp)
                        .noRippleClickable(onClick = onProfileClick),
                )
            }
        }
        HorizontalDivider(
            thickness = 0.3.dp,
            color = MossColors.componentStroke,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = if (selectable) 70.dp else 16.dp),
        )
    }
}

private const val DISABLED_ALPHA = 0.3f
