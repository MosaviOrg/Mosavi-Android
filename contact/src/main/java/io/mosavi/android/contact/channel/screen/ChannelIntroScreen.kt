package io.mosavi.android.contact.channel.screen

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.mosavi.android.base.compose.ext.throttleClick
import io.mosavi.android.base.compose.theme.MossColors
import io.mosavi.android.base.compose.widget.MossPreviewColumn
import io.mosavi.android.base.compose.widget.NegativeButton
import io.mosavi.android.base.compose.widget.ToolbarWidget
import io.mosavi.android.contact.R

@Composable
fun ChannelIntroScreen(
    onBackClick: () -> Unit,
    onCreateClick: () -> Unit,
) {
    val textColor = MossColors.textSecondary
    val bgContainerColor = MossColors.containerBg

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bgContainerColor)
            .windowInsetsPadding(WindowInsets.navigationBars)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MossColors.pageBg)
        ) {
            Spacer(
                modifier = Modifier.height(
                    WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
                )
            )
            ToolbarWidget(
                titleRes = R.string.channel_create_channel_guide_title,
                onBackClick = onBackClick,
            )
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(modifier = Modifier.height(80.dp))

            Image(
                painter = painterResource(io.mosavi.android.resource.R.drawable.ic_channel_intro),
                contentDescription = null,
                modifier = Modifier.size(width = 240.dp, height = 232.dp),
            )

            Spacer(modifier = Modifier.height(60.dp))
            val desc = stringResource(R.string.channel_create_channel_guide_feature_desc)
            val features = remember(desc) {
                desc.split("\n").mapNotNull { it.trim().takeIf(String::isNotEmpty) }
            }
            Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                features.forEach { feature ->
                    Row {
                        Text(
                            text = "•",
                            color = textColor,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            lineHeight = 24.sp,
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = feature,
                            color = textColor,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            lineHeight = 24.sp,
                        )
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(bgContainerColor),
        ) {
            NegativeButton(
                titleRes = R.string.channel_create_channel_guide_create_btn,
                onClick = throttleClick { onCreateClick() },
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
@Preview
private fun PreviewChannelIntroScreen() {
    MossPreviewColumn {
        ChannelIntroScreen(onBackClick = {}, onCreateClick = {})
    }
}
