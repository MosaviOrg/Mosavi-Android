package io.mosavi.android.call.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.mosavi.android.base.compose.theme.MossColors
import io.mosavi.android.call.R
import io.mosavi.android.resource.R as ResourceR

/** Group incoming call screen. */
@Composable
fun GroupIncomingCallScreen(
    inviterName: String,
    inviterAvatar: String? = null,
    memberHint: String,
    /** Other people being called in the group; draw as many as the backend returns. */
    members: List<CallParticipant> = emptyList(),
    onAccept: () -> Unit,
    onDecline: () -> Unit,
    onEnterPictureInPicture: () -> Unit,
    /** Accept tapped, join not finished: the answer button spins and no longer responds to taps, like 1:1. */
    isAccepting: Boolean = false,
    /** PiP window: shares one PiP with the in-room screen, showing the waiting-to-answer look while ringing. */
    isInPipMode: Boolean = false,
    modifier: Modifier = Modifier,
) {
    if (isInPipMode) {
        // Not joined yet, so the local microphone and camera are not publishing; both status dots are gray
        // (matching legacy IncomingCallFragment's CallPip("", audioOff = true, cameraOff = true))
        GroupCallPip(
            participant = CallParticipant(inviterName, inviterName, avatar = inviterAvatar),
            duration = stringResource(R.string.video_call_float_waiting),
            isMuted = true,
            isVideoEnabled = false,
            modifier = modifier,
        )
        return
    }
    CallBackground(backgroundUrl = inviterAvatar) {
        Column(
            modifier = modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            ParticipantAvatar(
                inviterName,
                inviterAvatar,
                Modifier.padding(top = 196.dp).size(120.dp),
                shape = RoundedCornerShape(8.dp),
            )
            Text(
                text = inviterName,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp, start = 16.dp, end = 16.dp),
                color = MossColors.white1,
                fontSize = 28.sp,
                lineHeight = 36.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(R.string.group_call_float_call_request_desc),
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp, start = 16.dp, end = 16.dp),
                color = MossColors.white1,
                fontSize = 16.sp,
                lineHeight = 20.sp,
                textAlign = TextAlign.Center,
            )
            MemberAvatars(memberHint, members)
            Row(
                modifier = Modifier.weight(1f).fillMaxWidth().padding(bottom = 37.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.Bottom,
            ) {
                CallControl(ResourceR.drawable.ic_conversation_call_disable, onDecline, 70.dp)
                AcceptButton(70.dp, isAccepting, onAccept)
            }
        }
        // PiP entry in the top-left, matching legacy group_call_pip_enter (on the Activity layer; the incoming screen has it too)
        CallControl(
            ResourceR.drawable.ic_conversation_call_pip,
            onEnterPictureInPicture,
            56.dp,
            Modifier.statusBarsPadding(),
            contentScale = ContentScale.None,
        )
    }
}

/**
 * Member area: 306dp wide, a hint line + up to 5 40dp avatars per row,
 * 2dp horizontal spacing, 6dp row spacing, partial rows centered. The count comes from the backend and is not truncated.
 */
@Composable
private fun MemberAvatars(hint: String, members: List<CallParticipant>) {
    Column(
        modifier = Modifier.width(306.dp).padding(top = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text(
            text = hint,
            modifier = Modifier.fillMaxWidth(),
            color = MEMBER_HINT_COLOR,
            fontSize = 14.sp,
            lineHeight = 18.sp,
            textAlign = TextAlign.Center,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            maxItemsInEachRow = 5,
        ) {
            members.forEach {
                ParticipantAvatar(
                    it.name,
                    it.avatar,
                    Modifier.size(40.dp),
                    shape = RoundedCornerShape(8.dp),
                )
            }
        }
    }
}

/** Night Font Wh2: 55% white; base has no matching token. */
private val MEMBER_HINT_COLOR = Color(0x8CFFFFFF)

@Preview(name = "Group incoming · PiP", showBackground = true, widthDp = 70, heightDp = 130)
@Composable
private fun GroupIncomingCallPipPreview() {
    GroupIncomingCallScreen(
        inviterName = "Bert Pullman",
        memberHint = "",
        onAccept = {},
        onDecline = {},
        onEnterPictureInPicture = {},
        isInPipMode = true,
    )
}

@Preview(name = "Group incoming", showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun GroupIncomingCallScreenPreview() {
    GroupIncomingCallScreen(
        inviterName = "Bert Pullman",
        memberHint = "14 other(s) in the GroupName group call:",
        members = List(14) { CallParticipant(id = "$it", name = "M$it") },
        onAccept = {},
        onDecline = {},
        onEnterPictureInPicture = {},
    )
}
