package io.mosavi.android.home.widget

import android.content.Context
import android.util.AttributeSet
import android.view.LayoutInflater
import androidx.constraintlayout.widget.ConstraintLayout
import io.mosavi.android.base.util.avatarGroup
import io.mosavi.android.base.util.dp2px
import io.mosavi.android.home.R
import io.mosavi.android.home.databinding.LayoutForwardGroupCardBinding
import io.mosavi.android.home.databinding.LayoutMessageGroupCardViewBinding
import io.mosavi.android.sdk.model.getStr

class MessageGroupCardView(context: Context, attrs: AttributeSet? = null) :
    ConstraintLayout(context, attrs) {
    private val inflater = LayoutInflater.from(context)
    private var paddingHor = 10.dp2px()
    private var paddingVer = 8.dp2px()

    init {
        setPadding(paddingHor, paddingVer, paddingHor, paddingVer)
    }

    fun setGroupContent(senderName: String?, groupName: String?, avatar: String?) {
        removeAllViews()
        setBackgroundResource(io.mosavi.android.resource.R.drawable.bg_container_radius)
        val groupBinding = LayoutMessageGroupCardViewBinding.inflate(inflater, this)
        groupBinding.groupCardAvatar.avatarGroup(avatar)
        groupBinding.groupCardInfo.text =
            "\"$senderName\" ${getStr(R.string.group_invitation_sender)} \"$groupName\", ${
                getStr(R.string.group_invitation_prompt_action)
            }"
    }

    fun setForwardGroupContent(senderName: String?, groupName: String?, avatar: String?) {
        removeAllViews()
        setBackgroundResource(io.mosavi.android.resource.R.drawable.bg_forward_container_radius)
        val shareGroupBinding = LayoutForwardGroupCardBinding.inflate(inflater, this)
        shareGroupBinding.groupCardAvatar.avatarGroup(avatar)
        shareGroupBinding.groupCardInfo.text =
            "\"$senderName\" ${getStr(R.string.group_invitation_sender)} \"$groupName\", ${
                getStr(R.string.group_invitation_prompt_action)
            }"
    }
}