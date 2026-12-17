package io.mosavi.android.base.compose.widget

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.mosavi.android.base.R
import io.mosavi.android.base.compose.ext.throttleClick
import io.mosavi.android.base.compose.theme.MossColors
import io.mosavi.android.base.util.getDimensionPixelSizeByAttr
import io.mosavi.android.base.util.px2dp

@Composable
fun ToolbarWidget(@StringRes titleRes: Int = 0, onBackClick: () -> Unit) {
    ToolbarScaffold(titleRes = titleRes, onBackClick = onBackClick) {
        // Right placeholder, same width as the left IconButton, keeps the title visually centered
        Spacer(modifier = Modifier.width(48.dp))
    }
}

@Composable
fun ToolbarWidget(
    @StringRes titleRes: Int = 0,
    @DrawableRes rightRes: Int,
    badge: Boolean = false,
    onBackClick: () -> Unit,
    onRightClick: () -> Unit,
) {
    ToolbarScaffold(titleRes = titleRes, onBackClick = onBackClick) {
        Box {
            IconButton(
                onClick = throttleClick { onRightClick() },
            ) {
                Icon(
                    painter = painterResource(rightRes),
                    contentDescription = "",
                    tint = MossColors.textSecondary,
                )
            }
            if (badge) {
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .offset(x = 8.dp, y = (-8).dp)
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(MossColors.error),
                )
            }
        }
    }
}

@Composable
private fun ToolbarScaffold(
    @StringRes titleRes: Int,
    onBackClick: () -> Unit,
    trailing: @Composable RowScope.() -> Unit,
) {
    val actionBarHeight =
        LocalContext.current.getDimensionPixelSizeByAttr(android.R.attr.actionBarSize).px2dp().dp
    val textColor = MossColors.textSecondary
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(actionBarHeight),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBackClick) {
            Icon(
                painter = painterResource(io.mosavi.android.resource.R.drawable.ic_back),
                contentDescription = "back",
                tint = textColor,
            )
        }
        if (titleRes != 0) {
            Text(
                text = stringResource(titleRes),
                color = textColor,
                fontSize = 18.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
        } else {
            Spacer(modifier = Modifier.weight(1f))
        }
        trailing()
    }
}

@Preview(showBackground = true, backgroundColor = 0xFFEDEDED)
@Composable
private fun PreviewToolbarWidgetWithTitle() {
    ToolbarWidget(
        titleRes = R.string.universal_done_button,
        onBackClick = {},
    )
}

@Preview(showBackground = true, backgroundColor = 0xFFEDEDED)
@Composable
private fun PreviewToolbarWidgetWithoutTitle() {
    ToolbarWidget(onBackClick = {})
}


@Preview(showBackground = true, backgroundColor = 0xFFEDEDED)
@Composable
private fun PreviewToolbarRightWidget() {
    ToolbarWidget(
        titleRes = R.string.universal_done_button,
        rightRes = io.mosavi.android.resource.R.drawable.ic_menu_group_notices,
        badge = true,
        onBackClick = {},
        onRightClick = {})
}
