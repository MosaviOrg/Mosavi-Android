package io.mosavi.android.call.presentation

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.mosavi.android.base.compose.theme.MossColors
import io.mosavi.android.call.R
import io.mosavi.android.call.media.AudioDeviceId
import io.mosavi.android.base.R as BaseR
import io.mosavi.android.resource.R as ResourceR

/**
 * Device selection sheet shown after tapping the speaker button.
 *
 * Not shown when only the earpiece and speaker exist; it switches directly (see [nextAudioDevice]).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AudioDeviceSheet(
    devices: List<String>,
    activeDeviceId: String?,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
    /** Max height of the sheet, computed by the caller from "space left below the main view"; with many devices the list scrolls. */
    maxHeight: Dp = Dp.Unspecified,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp),
        containerColor = MossColors.containerBg,
        // The default 32% black scrim covers the whole screen and dims the people in the call above; the current device is shown by the trailing check mark,
        // so no mask is needed for focus; remove it
        scrimColor = Color.Transparent,
        dragHandle = null,
    ) {
        Column(Modifier.heightIn(max = maxHeight)) {
            Column(
                Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(top = 10.dp),
            ) {
                devices.forEachIndexed { index, deviceId ->
                    AudioDeviceRow(deviceId, isActive = deviceId == activeDeviceId) { onSelect(deviceId) }
                    if (index != devices.lastIndex) {
                        HorizontalDivider(thickness = 0.3.dp, color = MossColors.componentStroke)
                    }
                }
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .background(colorResource(ResourceR.color.bg_color_button_background)),
            )
            SheetRow(onClick = onDismiss) {
                SheetText(stringResource(BaseR.string.universal_cancel_button))
            }
        }
    }
}

@Composable
private fun AudioDeviceRow(deviceId: String, isActive: Boolean, onClick: () -> Unit) {
    SheetRow(onClick) {
        Image(painterResource(audioDeviceIcon(deviceId)), contentDescription = null)
        SheetText(stringResource(audioDeviceLabel(deviceId)))
        if (isActive) {
            Image(painterResource(ResourceR.drawable.ic_selected), contentDescription = null)
        }
    }
}

/** One row is 48dp: 12dp top/bottom + 24dp icon, content centered, 4dp spacing between elements. */
@Composable
private fun SheetRow(onClick: () -> Unit, content: @Composable () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        content()
    }
}

@Composable
private fun SheetText(text: String) {
    Text(
        text = text,
        color = MossColors.textPrimary,
        fontSize = 16.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.SemiBold,
    )
}

@DrawableRes
private fun audioDeviceIcon(deviceId: String): Int = when (deviceId) {
    AudioDeviceId.SPEAKERPHONE -> ResourceR.drawable.ic_call_audio_speaker
    AudioDeviceId.EARPIECE -> ResourceR.drawable.ic_call_audio_earpiece
    AudioDeviceId.BLUETOOTH -> ResourceR.drawable.ic_call_audio_bluetooth
    else -> ResourceR.drawable.ic_call_audio_other_device
}

@StringRes
private fun audioDeviceLabel(deviceId: String): Int = when (deviceId) {
    AudioDeviceId.SPEAKERPHONE -> R.string.video_call_speaker_on
    AudioDeviceId.EARPIECE -> R.string.video_call_earpiece
    AudioDeviceId.BLUETOOTH -> R.string.video_call_bluetooth
    AudioDeviceId.WIRED -> R.string.video_call_wired_headset
    else -> R.string.video_call_other_device
}

/** In-call speaker button icon: follows the current device (matching legacy CallActionAdapter.applyAudioDevice). */
@DrawableRes
internal fun speakerButtonIcon(activeDeviceId: String?): Int = when (activeDeviceId) {
    AudioDeviceId.SPEAKERPHONE -> ResourceR.drawable.ic_conversation_call_speaker_enable
    AudioDeviceId.BLUETOOTH -> ResourceR.drawable.ic_conversation_call_bluetooth
    else -> ResourceR.drawable.ic_conversation_call_earpiece
}

/**
 * With only earpiece + speaker a tap switches to the other one and returns the target device; otherwise returns null and defers to [AudioDeviceSheet].
 * Matches legacy CallActionAdapter.isEarpieceSpeakerOnly().
 */
internal fun nextAudioDevice(devices: List<String>, activeDeviceId: String?): String? {
    val isEarpieceSpeakerOnly = devices.size == 2 &&
        devices.contains(AudioDeviceId.SPEAKERPHONE) &&
        devices.contains(AudioDeviceId.EARPIECE)
    if (!isEarpieceSpeakerOnly) return null
    return devices.firstOrNull { it != activeDeviceId } ?: AudioDeviceId.SPEAKERPHONE
}

@Preview(name = "Audio device selection", showBackground = true)
@Composable
private fun AudioDeviceSheetPreview() {
    Column(Modifier.background(MossColors.containerBg).padding(top = 10.dp)) {
        val devices = listOf(
            AudioDeviceId.EARPIECE,
            AudioDeviceId.SPEAKERPHONE,
            AudioDeviceId.BLUETOOTH,
            "USB",
        )
        devices.forEachIndexed { index, deviceId ->
            AudioDeviceRow(deviceId, isActive = deviceId == AudioDeviceId.BLUETOOTH) {}
            if (index != devices.lastIndex) {
                HorizontalDivider(thickness = 0.3.dp, color = MossColors.componentStroke)
            }
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(8.dp)
                .background(colorResource(ResourceR.color.bg_color_button_background)),
        )
        SheetRow(onClick = {}) {
            SheetText(stringResource(BaseR.string.universal_cancel_button))
        }
    }
}
