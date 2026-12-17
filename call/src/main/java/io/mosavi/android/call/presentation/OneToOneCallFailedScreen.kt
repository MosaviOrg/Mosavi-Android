package io.mosavi.android.call.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.mosavi.android.base.compose.theme.MossColors
import io.mosavi.android.call.R
import io.mosavi.android.resource.R as ResourceR

/**
 * 1:1 call failed page: peer avatar and name, failure reason, "Hang up" and "Call again".
 *
 * The session has already ended; the page only renders the result and holds no call resources. Avatar and name are in the same position as on the call page (top 214),
 * so switching from "calling" does not jump. The host defines both buttons: hang up closes the page, call again makes the VM start the same call again
 * (same contact, same call type, rerunning permission, network and busy checks, without reusing the failed call).
 */
@Composable
internal fun OneToOneCallFailedScreen(
    peerName: String,
    peerAvatar: String?,
    message: String,
    onClose: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    CallBackground(backgroundUrl = peerAvatar) {
        Box(modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(top = 214.dp, start = 16.dp, end = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                ParticipantAvatar(
                    peerName,
                    peerAvatar,
                    Modifier.size(88.dp),
                    shape = RoundedCornerShape(8.dp),
                )
                Text(
                    text = peerName,
                    color = MossColors.white1,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
            Text(
                text = message,
                color = MossColors.white1.copy(alpha = 0.7f),
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(top = 486.dp, start = 16.dp, end = 16.dp),
            )
            // Bottom margin reuses the call page control area's 113dp: the design says 126dp, and the 13dp difference is the same as on the incoming design;
            // the call page already aligns both states to the in-call state, and the failure page follows so the buttons do not jump on switching
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 113.dp),
                horizontalArrangement = Arrangement.spacedBy(46.dp),
            ) {
                CallControl(R.drawable.ic_call_failed_close, onClose, 72.dp)
                // The full image matching the design (#49C265 circle + white phone) already exists in the library; reuse it
                CallControl(ResourceR.drawable.ic_conversation_call_enable, onRetry, 72.dp)
            }
        }
    }
}

@Preview
@Composable
private fun OneToOneCallFailedScreenPreview() {
    OneToOneCallFailedScreen(
        peerName = "Bert Pullman",
        peerAvatar = null,
        message = "Call timed out, please try again",
        onClose = {},
        onRetry = {},
    )
}
