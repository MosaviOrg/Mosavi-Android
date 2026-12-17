package io.mosavi.android.my.settings.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.mosavi.android.base.compose.theme.MossColors
import io.mosavi.android.base.compose.widget.MossPreviewColumn
import io.mosavi.android.base.compose.widget.MossSwitch
import io.mosavi.android.base.compose.widget.ToolbarWidget
import io.mosavi.android.my.R

@Composable
fun ChannelPrivacyScreen(
    requireConsent: Boolean,
    onRequireConsentChange: (Boolean) -> Unit,
    onBackClick: () -> Unit,
) {
    val containerBg = MossColors.containerBg
    val strokeColor = MossColors.componentStroke
    val textPrimary = MossColors.textPrimary
    val textPlaceholder = MossColors.textPlaceholder

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MossColors.pageBg)
            .windowInsetsPadding(WindowInsets.statusBars),
    ) {
        ToolbarWidget(
            titleRes = R.string.settings_privacy_channel_privacy_settings_title,
            onBackClick = onBackClick,
        )

        RequireConsentRow(
            checked = requireConsent,
            onCheckedChange = onRequireConsentChange,
            label = stringResource(R.string.settings_privacy_channel_privacy_invite_to_channel_need_my_approval_label),
            containerColor = containerBg,
            labelColor = textPrimary,
        )
        HorizontalDivider(thickness = 0.3.dp, color = strokeColor)

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = stringResource(R.string.settings_privacy_channel_privacy_invite_to_channel_need_my_approval_desc),
            color = textPlaceholder,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
        )
    }
}

@Composable
private fun RequireConsentRow(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    label: String,
    containerColor: Color,
    labelColor: Color,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .background(containerColor)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            color = labelColor,
            fontSize = 16.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
        )
        MossSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.padding(start = 16.dp)
        )
    }
}

@Preview
@Composable
private fun PreviewChannelPrivacyScreenOn() {
    MossPreviewColumn {
        ChannelPrivacyScreen(
            requireConsent = true,
            onRequireConsentChange = {},
            onBackClick = {},
        )
    }
}

@Preview
@Composable
private fun PreviewChannelPrivacyScreenOff() {
    MossPreviewColumn {
        ChannelPrivacyScreen(
            requireConsent = false,
            onRequireConsentChange = {},
            onBackClick = {},
        )
    }
}
