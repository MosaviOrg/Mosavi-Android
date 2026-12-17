package io.mosavi.android.home.widget

import android.content.Context
import android.util.AttributeSet
import android.view.LayoutInflater
import androidx.constraintlayout.widget.ConstraintLayout
import io.mosavi.android.base.util.avatar
import io.mosavi.android.base.util.avatarChannel
import io.mosavi.android.base.util.dp2px
import io.mosavi.android.home.R
import io.mosavi.android.home.databinding.LayoutForwardMessageAccountBinding
import io.mosavi.android.home.databinding.LayoutMessageContactCardViewBinding

class MessageContactCardView(context: Context, attrs: AttributeSet? = null) :
    ConstraintLayout(context, attrs) {
    private val inflater = LayoutInflater.from(context)


    private var paddingHor = 10.dp2px()
    private var paddingVer = 8.dp2px()

    init {
        setPadding(paddingHor, paddingVer, paddingHor, paddingVer)
    }

    fun setContent(pubkey: String?, name: String?, avatar: String?) {
        removeAllViews()
        setBackgroundResource(io.mosavi.android.resource.R.drawable.bg_container_radius)
        val binding =
            LayoutMessageContactCardViewBinding.inflate(inflater, this)
        binding.contactCardAvatar.avatar(pubkey, avatar)
        binding.contactCardName.text = name
        binding.contactCardPubkey.setText(R.string.message_tag_contact)
    }

    fun setForwardCardContent(pubkey: String?, name: String?, avatar: String?) {
        removeAllViews()
        setBackgroundResource(io.mosavi.android.resource.R.drawable.bg_forward_container_radius)
        val shareGroupBinding = LayoutForwardMessageAccountBinding.inflate(inflater, this)
        shareGroupBinding.ivAccountAvatar.avatar(pubkey, avatar)
        shareGroupBinding.tvAccountName.text = name
        shareGroupBinding.tvAccountType.setText(R.string.message_tag_contact)
    }

    fun setChannelContent(name: String?, picture: String?) {
        removeAllViews()
        setBackgroundResource(io.mosavi.android.resource.R.drawable.bg_container_radius)
        val binding = LayoutMessageContactCardViewBinding.inflate(inflater, this)
        binding.contactCardAvatar.avatarChannel(picture)
        binding.contactCardName.text = name
        binding.contactCardPubkey.setText(R.string.message_tag_channel_card_desc)
    }

}