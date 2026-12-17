package io.mosavi.android.contact.channel.widget

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.mosavi.android.contact.R
import io.mosavi.android.sdk.model.res.ChannelMemberRoleRes

/**
 * Inline role indicator for channel members: owner / admin show a colored badge; invisible regular members show the invisible indicator; nothing otherwise.
 * Shared by the member list [ChannelMemberItem] and search results so both show the same indicator.
 *
 * When shown it includes a leading 4dp gap (as a sibling in the containing Row); otherwise nothing is rendered.
 */
@Composable
fun ChannelMemberRoleBadge(
    role: ChannelMemberRoleRes,
    isHidden: Boolean,
) {
    when (role) {
        ChannelMemberRoleRes.OWNER -> {
            Spacer(modifier = Modifier.width(4.dp))
            RoleBadge(
                iconRes = io.mosavi.android.resource.R.drawable.ic_member_role_owner,
                containerColor = colorResource(io.mosavi.android.resource.R.color.channel_member_role_owner_bg),
                text = stringResource(R.string.channel_member_role_badge_owner),
            )
        }

        ChannelMemberRoleRes.ADMIN -> {
            Spacer(modifier = Modifier.width(4.dp))
            RoleBadge(
                iconRes = io.mosavi.android.resource.R.drawable.ic_member_role_admin,
                containerColor = colorResource(io.mosavi.android.resource.R.color.channel_member_role_admin_bg),
                text = stringResource(R.string.channel_member_role_badge_admin),
            )
        }

        ChannelMemberRoleRes.MEMBER -> if (isHidden) {
            Spacer(modifier = Modifier.width(4.dp))
            Icon(
                painter = painterResource(
                    io.mosavi.android.resource.R.drawable.ic_channel_role_hidden,
                ),
                contentDescription = null,
                tint = Color.Unspecified,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** Inline role badge for owner / admin: rounded colored pill + 12dp icon + 10sp white text, matching the Figma design. */
@Composable
private fun RoleBadge(
    @DrawableRes iconRes: Int,
    containerColor: Color,
    text: String,
) {
    Row(
        modifier = Modifier
            .height(18.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(containerColor)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = Color.Unspecified,
            modifier = Modifier.size(12.dp),
        )
        Text(
            text = text,
            color = Color.White,
            fontSize = 10.sp,
            lineHeight = 12.sp,
        )
    }
}
