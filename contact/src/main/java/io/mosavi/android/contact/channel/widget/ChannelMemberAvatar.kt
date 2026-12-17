package io.mosavi.android.contact.channel.widget

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade

/**
 * Channel member / admin avatar (38dp + 3dp corner radius). Shared by the channel member list, search results, admin list, and the bottom selected bar.
 *
 * Shows [defaultRes] when [picture] is empty; otherwise loads via Coil, **using [defaultRes] for both the loading placeholder and the failure fallback**
 * (the previously scattered implementations had no failure fallback, leaving the avatar blank when loading failed).
 *
 * @param defaultRes placeholder / failure fallback image, defaulting to the rectangular member avatar; the bottom selected bar keeps [ic_avatar_default] so it passes it explicitly.
 */
@Composable
fun ChannelMemberAvatar(
    picture: String?,
    modifier: Modifier = Modifier,
    @DrawableRes defaultRes: Int =
        io.mosavi.android.resource.R.drawable.ic_avatar_default_rectangle,
) {
    val avatarModifier = modifier
        .size(38.dp)
        .clip(RoundedCornerShape(3.dp))
    if (picture.isNullOrEmpty()) {
        Image(
            painter = painterResource(defaultRes),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = avatarModifier,
        )
    } else {
        AsyncImage(
            model = ImageRequest.Builder(LocalContext.current)
                .data(picture)
                .crossfade(true)
                .build(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            placeholder = painterResource(defaultRes),
            error = painterResource(defaultRes),
            modifier = avatarModifier,
        )
    }
}
