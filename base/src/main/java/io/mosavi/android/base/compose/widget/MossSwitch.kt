package io.mosavi.android.base.compose.widget

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import io.mosavi.android.base.compose.theme.MossColors

private val TrackWidth = 52.dp
private val TrackHeight = 24.dp
private val ThumbSize = 24.dp
private val ThumbBorderWidth = 1.dp

@Composable
fun MossSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val checkedTrackColor = MossColors.brand7
    val uncheckedTrackColor = MossColors.secondaryContainerBg
    val thumbColor = MossColors.white1
    val thumbBorderColor = MossColors.gray1

    val trackColor by animateColorAsState(
        targetValue = if (checked) checkedTrackColor else uncheckedTrackColor,
        label = "MossSwitchTrackColor",
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) TrackWidth - ThumbSize else 0.dp,
        label = "MossSwitchThumbOffset",
    )

    val interactionSource = remember { MutableInteractionSource() }
    val toggleModifier = if (onCheckedChange != null) {
        Modifier.toggleable(
            value = checked,
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled,
            role = Role.Switch,
            onValueChange = onCheckedChange,
        )
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .size(width = TrackWidth, height = TrackHeight)
            .clip(RoundedCornerShape(TrackHeight / 2))
            .then(toggleModifier)
            .background(trackColor),
    ) {
        Box(
            modifier = Modifier
                .size(ThumbSize)
                .offset(x = thumbOffset)
                .clip(CircleShape)
                .background(thumbColor)
                .border(ThumbBorderWidth, thumbBorderColor, CircleShape),
        )
    }
}

@Preview
@Composable
private fun PreviewMossSwitchOn() {
    MossSwitch(checked = true, onCheckedChange = {})
}

@Preview
@Composable
private fun PreviewMossSwitchOff() {
    MossSwitch(checked = false, onCheckedChange = {})
}
