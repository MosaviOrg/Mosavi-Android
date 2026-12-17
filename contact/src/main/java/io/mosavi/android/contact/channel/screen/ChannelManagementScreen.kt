package io.mosavi.android.contact.channel.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import io.mosavi.android.base.compose.theme.MossColors
import io.mosavi.android.base.compose.widget.MossPreviewColumn
import io.mosavi.android.base.compose.widget.MossSettingNavRow
import io.mosavi.android.base.compose.widget.MossSettingNormalRow
import io.mosavi.android.base.compose.widget.MossSettingToggleRow
import io.mosavi.android.base.compose.widget.ToolbarWidget
import io.mosavi.android.contact.R

@Composable
fun ChannelManagementScreen(
    isOwner: Boolean,
    publicSearchable: Boolean,
    muteAll: Boolean,
    transferPending: Boolean,
    onPublicSearchableChange: (Boolean) -> Unit,
    onMuteAllChange: (Boolean) -> Unit,
    onBackClick: () -> Unit,
    onTransferClick: () -> Unit,
    onAdminClick: () -> Unit,
    onBlocklistClick: () -> Unit,
    onDismissClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MossColors.pageBg)
            .windowInsetsPadding(WindowInsets.statusBars),
    ) {
        ToolbarWidget(
            titleRes = R.string.channel_profile_manage_page_title,
            onBackClick = onBackClick,
        )
        MossSettingToggleRow(
            title = stringResource(R.string.channel_profile_manage_public_search_switch_label),
            desc = stringResource(R.string.channel_profile_manage_public_search_switch_desc),
            checked = publicSearchable,
            onCheckedChange = onPublicSearchableChange,
        )
        Spacer(modifier = Modifier.height(8.dp))

        if (isOwner) {

            Column {
                MossSettingNavRow(
                    title = stringResource(R.string.channel_transfer_ownership_transfer_menu),
                    desc = if (transferPending) {
                        stringResource(R.string.group_transfer_ownership_menu_status_awaiting_recipient_confirmation)
                    } else {
                        null
                    },
                    descColor = colorResource(io.mosavi.android.resource.R.color.friend_color3),
                    onClick = onTransferClick,
                    showDivider = true,
                )
                MossSettingNavRow(
                    title = stringResource(R.string.channel_profile_manage_admin_menu),
                    onClick = onAdminClick,
                )
            }
        } else {
            MossSettingNavRow(
                title = stringResource(R.string.channel_profile_manage_admin_menu),
                onClick = onAdminClick,
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        Column {
            MossSettingToggleRow(
                title = stringResource(R.string.channel_profile_manage_mute_all_members_switch_label),
                checked = muteAll,
                onCheckedChange = onMuteAllChange,
                showDivider = true,
            )
            MossSettingNavRow(
                title = stringResource(R.string.channel_profile_manage_ban_menu),
                onClick = onBlocklistClick,
            )
        }
        if (isOwner) {
            Spacer(modifier = Modifier.height(8.dp))
            MossSettingNormalRow(
                title = stringResource(R.string.channel_profile_manage_dissolve_channel_btn),
                onClick = onDismissClick,
                textColor = MossColors.error,
            )
        }

    }
}

@Preview
@Composable
private fun PreviewChannelManagementScreen() {
    MossPreviewColumn {
        ChannelManagementScreen(
            isOwner = true,
            publicSearchable = false,
            muteAll = false,
            transferPending = true,
            onPublicSearchableChange = {},
            onMuteAllChange = {},
            onBackClick = {},
            onTransferClick = {},
            onAdminClick = {},
            onBlocklistClick = {},
            onDismissClick = {},
        )
    }
}

@Preview
@Composable
private fun PreviewChannelAdminManagementScreen() {
    MossPreviewColumn {
        ChannelManagementScreen(
            isOwner = false,
            publicSearchable = false,
            muteAll = false,
            transferPending = false,
            onPublicSearchableChange = {},
            onMuteAllChange = {},
            onBackClick = {},
            onTransferClick = {},
            onAdminClick = {},
            onBlocklistClick = {},
            onDismissClick = {},
        )
    }
}
