package io.mosavi.android.home.widget

import android.content.Context
import android.util.AttributeSet
import android.view.Gravity
import android.view.LayoutInflater
import android.widget.LinearLayout
import androidx.core.view.updateLayoutParams
import io.mosavi.android.base.util.dp2px
import io.mosavi.android.base.util.gone
import io.mosavi.android.base.util.visible
import io.mosavi.android.home.databinding.LayoutMessageStateViewBinding
import io.mosavi.android.resource.LottieAssetNames
import io.mosavi.android.resource.R
import io.mosavi.android.sdk.nostr.model.MessageSendState
import io.mosavi.android.sdk.util.TimeUtils

class MessageStateView(context: Context, attrs: AttributeSet? = null) :
    LinearLayout(context, attrs) {

    private var binding: LayoutMessageStateViewBinding =
        LayoutMessageStateViewBinding.inflate(LayoutInflater.from(context), this)
    private var state = MessageSendState.SUCCESS

    init {
        orientation = VERTICAL
    }

    fun setContent(
        state: Int?, time: Long?, disappearing: Boolean, burnProgress: Double, isSelf: Boolean
    ) {
        val layoutParams = binding.conversationState.layoutParams as LayoutParams
        layoutParams.height = 20.dp2px()
        layoutParams.width = 20.dp2px()
        if (isSelf) {
            layoutParams.gravity = Gravity.END
        } else {
            layoutParams.gravity = Gravity.START
        }
        val s = MessageSendState.valueOf(state)
        this.state = s
        when (s) {
            MessageSendState.SUCCESS -> {
                if (disappearing) {
                    binding.conversationState.cancelAnimation()
                    binding.conversationState.setAnimation(LottieAssetNames.MESSAGE_COUNTDOWN_LOADING)
                    binding.conversationState.visible()
                    binding.conversationState.progress = burnProgress.toFloat()
                } else {
                    binding.conversationState.gone()
                    binding.conversationState.cancelAnimation()
                }
            }

            MessageSendState.PENDING -> {
                binding.conversationState.setImageResource(0)
                binding.conversationState.visible()
                binding.conversationState.setAnimation(LottieAssetNames.SEND_MSG_LOADING)
                binding.conversationState.playAnimation()
            }

            MessageSendState.FAILED -> {
                binding.conversationState.setImageResource(R.drawable.ic_conversation_msg_error)
                binding.conversationState.visible()
                binding.conversationState.cancelAnimation()
            }
        }
        binding.conversationTime.text = (TimeUtils.messageTime(time))
    }

    fun updateBurnProgress(
        burnProgress: Double,
    ) {
        binding.conversationState.cancelAnimation()
        binding.conversationState.setAnimation(LottieAssetNames.MESSAGE_COUNTDOWN_LOADING)
        binding.conversationState.visible()
        binding.conversationState.progress = burnProgress.toFloat()
    }

    fun setRecallContent(state: Int?, burnProgress: Double) {
        val s = MessageSendState.valueOf(state)
        binding.conversationTime.gone()
        val layoutParams = binding.conversationState.layoutParams
        layoutParams.height = 14.dp2px()
        layoutParams.width = 14.dp2px()
        this.state = s
        if (this.state == MessageSendState.SUCCESS) {
            binding.conversationState.cancelAnimation()
            binding.conversationState.setAnimation(LottieAssetNames.MESSAGE_COUNTDOWN_LOADING)
            binding.conversationState.visible()
            binding.conversationState.progress = burnProgress.toFloat()
        }
    }

    fun setVoiceReceivedContent(showRed: Boolean, time: Long?) {
        if (showRed) {
            binding.conversationState.updateLayoutParams<LayoutParams> {
                width = 6.dp2px()
                height = 6.dp2px()
                setMargins(0, 0, 0, 4.dp2px())
            }
            binding.conversationState.setImageResource(R.drawable.bg_voice_listened)
        }
        binding.conversationState.visible(showRed)
        binding.conversationTime.text = (TimeUtils.messageTime(time))
    }

    fun setGroupNotificationContent(progress: Double) {
        binding.conversationState.cancelAnimation()
        binding.conversationTime.gone()
        val layoutParams = binding.conversationState.layoutParams
        layoutParams.height = 14.dp2px()
        layoutParams.width = 14.dp2px()
        binding.conversationState.setAnimation(LottieAssetNames.MESSAGE_COUNTDOWN_LOADING)
        binding.conversationState.visible()
        binding.conversationState.progress = progress.toFloat()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (state == MessageSendState.PENDING) {
            binding.conversationState.playAnimation()
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        binding.conversationState.cancelAnimation()
    }

}