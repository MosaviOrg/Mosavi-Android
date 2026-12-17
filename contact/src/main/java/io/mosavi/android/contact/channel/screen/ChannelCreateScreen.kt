package io.mosavi.android.contact.channel.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import io.mosavi.android.base.compose.ext.dismissKeyboardOnTap
import io.mosavi.android.base.compose.ext.throttleClick
import io.mosavi.android.base.compose.theme.MossColors
import io.mosavi.android.base.compose.widget.MossPreviewColumn
import io.mosavi.android.base.compose.widget.NegativeButton
import io.mosavi.android.base.compose.widget.ToolbarWidget
import io.mosavi.android.base.util.MessageUtil
import io.mosavi.android.base.util.TextUtils
import io.mosavi.android.contact.R

enum class ChannelDetailType {
    CREATE, EDIT, DETAIL
}

@Composable
fun ChannelCreateScreen(
    detailType: ChannelDetailType,
    initialName: String,
    initialIntro: String?,
    avatarPath: String?,
    onBackClick: () -> Unit,
    onConfirm: (name: String, intro: String?) -> Unit,
    onAvatarClick: () -> Unit,
) {
    val bgContainerColor = MossColors.containerBg
    val strokeColor = MossColors.componentStroke
    val textPrimary = MossColors.textPrimary
    val textSecondary = MossColors.textSecondary
    val textPlaceholder = MossColors.textPlaceholder
    var channelName by rememberSaveable(initialName) { mutableStateOf(initialName) }
    var channelIntro by rememberSaveable(initialIntro) { mutableStateOf(initialIntro) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bgContainerColor)
            .dismissKeyboardOnTap()
            .windowInsetsPadding(WindowInsets.systemBars)
    ) {
        ToolbarWidget(onBackClick = onBackClick)

        Spacer(modifier = Modifier.height(45.dp))

        Text(
            text = when (detailType) {
                ChannelDetailType.CREATE -> stringResource(R.string.channel_create_channel_page_title)
                ChannelDetailType.EDIT -> stringResource(R.string.channel_profile_info_edit_page_title)
                ChannelDetailType.DETAIL -> stringResource(R.string.channel_profile_info_entry_label)
            },
            color = textPrimary,
            fontSize = 24.sp,
            fontWeight = FontWeight.SemiBold,
            lineHeight = 32.sp,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextUtils.EllipsisEnd,
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(modifier = Modifier.height(11.dp))

        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            ChannelAvatar(
                detailType = detailType,
                avatarPath = avatarPath,
                onClick = onAvatarClick,
            )
        }

        Spacer(modifier = Modifier.height(23.dp))

        Column(modifier = Modifier.padding(horizontal = 30.5.dp)) {
            FormRow(
                detailType = detailType,
                label = stringResource(R.string.channel_create_channel_name_input_label) + "*",
                value = channelName,
                onValueChange = { channelName = MessageUtil.subGrapheme(it, 32) },
                hint = stringResource(R.string.channel_create_channel_name_input_hint),
                maxLine = 1,
                labelColor = textPrimary,
                textColor = textSecondary,
                placeholderColor = textPlaceholder,
            )
            HorizontalDivider(thickness = 0.3.dp, color = strokeColor)
            FormRow(
                detailType = detailType,
                label = stringResource(R.string.channel_create_channel_desc_input_label),
                value = channelIntro ?: "",
                onValueChange = { channelIntro = MessageUtil.subGrapheme(it, 120) },
                hint = if (detailType == ChannelDetailType.DETAIL) "" else stringResource(R.string.channel_create_channel_desc_input_hint),
                maxLine = 6,
                labelColor = textPrimary,
                textColor = textSecondary,
                placeholderColor = textPlaceholder,
            )
            HorizontalDivider(thickness = 0.3.dp, color = strokeColor)
        }

        Spacer(modifier = Modifier.weight(1f))

        if (detailType != ChannelDetailType.DETAIL) {
            NegativeButton(
                titleRes = if (detailType == ChannelDetailType.EDIT) R.string.universal_done_button else R.string.group_create_button,
                enabled = channelName.isNotBlank(),
                onClick = throttleClick { onConfirm(channelName, channelIntro) },
            )
        }

        Spacer(
            modifier = Modifier
                .fillMaxWidth()
                .height(24.dp)
                .background(bgContainerColor),
        )
    }
}

@Composable
private fun ChannelAvatar(
    detailType: ChannelDetailType,
    avatarPath: String?,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(80.dp)
            .clip(RoundedCornerShape(4.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (avatarPath.isNullOrBlank()) {
            Icon(
                painter = painterResource(
                    io.mosavi.android.resource.R.drawable.ic_channel_default,
                ),
                contentDescription = null,
                tint = Color.Unspecified,
                modifier = Modifier.size(80.dp),
            )
        } else {
            AsyncImage(
                model = avatarPath,
                contentDescription = "channel avatar",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(80.dp)
                    .clip(RoundedCornerShape(4.dp)),
            )
        }
        if (detailType != ChannelDetailType.DETAIL) {
            Icon(
                painter = painterResource(
                    io.mosavi.android.resource.R.drawable.ic_select_img_hint,
                ),
                contentDescription = "change avatar",
                tint = Color.Unspecified,
                modifier = Modifier
                    .size(24.dp)
                    .padding(4.dp)
                    .align(Alignment.BottomEnd),
            )
        }
    }
}

@Composable
private fun FormRow(
    detailType: ChannelDetailType,
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    hint: String,
    maxLine: Int,
    labelColor: Color,
    textColor: Color,
    placeholderColor: Color,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 5.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            color = labelColor,
            fontSize = 16.sp,
            overflow = TextOverflow.MiddleEllipsis,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.width(80.dp),
        )
        Spacer(modifier = Modifier.width(24.dp))
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = maxLine == 1,
            maxLines = maxLine,
            textStyle = TextStyle(
                color = textColor,
                fontSize = 16.sp,
                fontWeight = FontWeight.Normal,
            ),
            enabled = detailType != ChannelDetailType.DETAIL,
            cursorBrush = SolidColor(MossColors.brand),
            modifier = Modifier.fillMaxWidth(),
            decorationBox = { innerTextField ->
                Box(contentAlignment = Alignment.TopStart) {
                    if (value.isEmpty()) {
                        Text(
                            text = hint,
                            color = placeholderColor,
                            fontSize = 16.sp,
                        )
                    }
                    innerTextField()
                }
            },
        )
    }
}

@Composable
@Preview
private fun PreviewChannelCreateScreen() {
    MossPreviewColumn {
        ChannelCreateScreen(
            detailType = ChannelDetailType.CREATE,
            initialName = "",
            initialIntro = "",
            avatarPath = null,
            onBackClick = {},
            onConfirm = { _, _ -> },
            onAvatarClick = {},
        )
    }
}
