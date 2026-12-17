package io.mosavi.android.contact.channel.widget

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.mosavi.android.base.compose.theme.MossColors

/**
 * Shared empty state for channel pages: illustration (ic_channel_empty) + 40dp spacing + hint text.
 *
 * The content is **vertically centered within the container and then shifted up** (see `offset` below; it sits visually higher rather than dead center).
 * Shared by the channel member list / edit selection / blocklist / search pages to avoid maintaining duplicate empty states.
 * Differences in size / background / system bar insets are provided by the caller via [modifier] (e.g. `fillMaxSize` or `weight` + background color).
 *
 * @param text empty-state hint text.
 */
@Composable
fun ChannelEmptyState(
    text: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        Column(
            // Shift the whole block up by 100dp from vertical center.
            modifier = Modifier.offset(y = (-100).dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Image(
                painter = painterResource(io.mosavi.android.resource.R.drawable.ic_channel_empty),
                contentDescription = null,
                modifier = Modifier.size(140.dp),
            )
            Spacer(modifier = Modifier.height(40.dp))
            Text(
                text = text,
                color = MossColors.textPlaceholder,
                fontSize = 16.sp,
                lineHeight = 20.sp,
            )
        }
    }
}
