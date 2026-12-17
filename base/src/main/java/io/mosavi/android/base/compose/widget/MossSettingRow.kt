package io.mosavi.android.base.compose.widget

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.mosavi.android.base.compose.ext.throttleClick
import io.mosavi.android.base.compose.theme.MossColors
import io.mosavi.android.resource.R

@Composable
fun MossSettingToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    desc: String? = null,
    showDivider: Boolean = false,
) {
    val dividerColor = MossColors.componentStroke
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(if (isPressed) MossColors.containerActiveBg else MossColors.containerBg)
            .toggleable(
                value = checked,
                interactionSource = interactionSource,
                indication = null,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            )
            .dividerBottom(dividerColor, showDivider)
            .heightIn(min = 54.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = title,
                color = MossColors.textPrimary,
                fontSize = 16.sp,
                lineHeight = 20.sp,
            )
            if (!desc.isNullOrBlank()) {
                Text(
                    text = desc,
                    color = MossColors.textPlaceholder,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Normal,
                    lineHeight = 18.sp,
                )
            }
        }
        MossSwitch(
            checked = checked,
            onCheckedChange = null,
        )
    }
}

@Composable
fun MossSettingNavRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    desc: String? = null,
    descColor: Color = MossColors.textPlaceholder,
    showDivider: Boolean = false,
) {
    val dividerColor = MossColors.componentStroke
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(if (isPressed) MossColors.containerActiveBg else MossColors.containerBg)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = throttleClick { onClick() },
            )
            .dividerBottom(dividerColor, showDivider)
            .heightIn(min = 54.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = title,
            color = MossColors.textPrimary,
            fontSize = 16.sp,
            lineHeight = 24.sp,
            modifier = Modifier.weight(1f),
        )
        if (!desc.isNullOrBlank()) {
            Text(
                text = desc,
                color = descColor,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                textAlign = TextAlign.End,
            )
        }
        Icon(
            painter = painterResource(R.drawable.ic_arrow_right_gray),
            contentDescription = null,
            tint = Color.Unspecified,
            modifier = Modifier.size(24.dp),
        )
    }
}

@Composable
fun MossSettingNormalRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showDivider: Boolean = false,
    textColor: Color = MossColors.textPrimary,
) {
    val dividerColor = MossColors.componentStroke
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(if (isPressed) MossColors.containerActiveBg else MossColors.containerBg)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = throttleClick { onClick() },
            )
            .dividerBottom(dividerColor, showDivider)
            .height(54.dp)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            color = textColor,
            fontSize = 16.sp,
            lineHeight = 24.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private fun Modifier.dividerBottom(color: Color, show: Boolean): Modifier =
    if (!show) {
        this
    } else {
        drawBehind {
            val strokeWidthPx = 0.3.dp.toPx().coerceAtLeast(1f)
            drawLine(
                color = color,
                start = Offset(16.dp.toPx(), size.height - strokeWidthPx / 2f),
                end = Offset(size.width, size.height - strokeWidthPx / 2f),
                strokeWidth = strokeWidthPx,
            )
        }
    }

@Preview
@Composable
private fun PreviewMossSettingToggleRow() {
    MossSettingToggleRow(
        title = "Public channel searchable",
        desc = "When enabled, it can be found by searching in Explore",
        checked = true,
        onCheckedChange = {},
        showDivider = true,
    )
}

@Preview
@Composable
private fun PreviewMossSettingNavRow() {
    MossSettingNavRow(
        title = "Transfer channel",
        onClick = {},
        showDivider = true,
    )
}

@Preview
@Composable
private fun PreviewMossSettingNomalRow() {
    MossSettingNormalRow(
        title = "Transfer channel",
        onClick = {},
        showDivider = true,
    )
}

