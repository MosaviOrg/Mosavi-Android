package io.mosavi.android.contact.channel.widget

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.mosavi.android.base.compose.ext.noRippleClickable
import io.mosavi.android.base.compose.theme.MossColors
import io.mosavi.android.base.manager.ChannelMemberSelectionManager.SelectedMember
import io.mosavi.android.contact.R

/**
 * Fixed bottom bar shared by ChannelMemberEdit / the embedded ChannelMemberSearch:
 * horizontal selected avatars + Done(N) submit button; the button is grayed out and disabled when nothing is selected.
 *
 * Avatars scroll horizontally via LazyRow once they exceed the visible width; no truncation ("+N").
 */
@Composable
fun ChannelMemberEditBottomBar(
    selectedItems: List<SelectedMember>,
    onDoneClick: () -> Unit,
    onItemClick: (SelectedMember) -> Unit,
    modifier: Modifier = Modifier,
    preselectedPubkeys: Set<String> = emptySet(),
) {
    // Only "non-preselected" new selections count: preselected items (e.g. existing admins) are shown locked in the list above and aren't counted in the bottom bar.
    val effectiveItems = selectedItems.filter { it.pubkey !in preselectedPubkeys }
    val enabled = effectiveItems.isNotEmpty()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(MossColors.secondaryContainerBg)
            .navigationBarsPadding()
            .height(54.dp)
            .padding(horizontal = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LazyRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items(items = effectiveItems, key = { it.pubkey }) { item ->
                SelectedAvatar(
                    picture = item.avatar,
                    onClick = { onItemClick(item) },
                )
            }
        }
        Box(
            modifier = Modifier
                .padding(start = 8.dp)
                .height(30.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(if (enabled) MossColors.brand else MossColors.brandDisabled)
                .clickable(enabled = enabled, onClick = onDoneClick)
                .padding(horizontal = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stringResource(R.string.universal_done_button) + "(${effectiveItems.size})",
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

/**
 * Selected member avatar item: 38dp avatar + [io.mosavi.android.resource.R.drawable.ic_select_contact_delete] at the top right
 * delete icon (matching recycler_item_avatar.xml). Tapping the whole item triggers [onClick] to deselect.
 */
@Composable
private fun SelectedAvatar(picture: String?, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(38.dp)
            .noRippleClickable(onClick = onClick),
    ) {
        ChannelMemberAvatar(
            picture = picture,
            defaultRes = io.mosavi.android.resource.R.drawable.ic_avatar_default,
        )
        Icon(
            painter = painterResource(
                io.mosavi.android.resource.R.drawable.ic_select_contact_delete,
            ),
            contentDescription = null,
            tint = Color.Unspecified,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 2.dp, end = 2.dp)
                .size(10.dp),
        )
    }
}
