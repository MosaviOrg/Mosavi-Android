package io.mosavi.android.my.settings

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.core.graphics.Insets
import androidx.fragment.app.commit
import io.mosavi.android.base.activity.BaseActivity
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.util.Intents
import io.mosavi.android.base.util.dp2px
import io.mosavi.android.my.R
import io.mosavi.android.my.databinding.ActivityTextSizeBinding
import io.mosavi.android.service_interface.conversation.ConversationService
import com.xiaojinzi.component.impl.service.service

class TextSizeActivity : BaseActivity<ActivityTextSizeBinding>() {

    companion object {
        fun intent(context: Context): Intent {
            return Intents.Builder().setClass(context, TextSizeActivity::class.java).toIntent()
        }
    }

    private var conversationService: ConversationService? = null

    override fun obtainViewBinding(): ActivityTextSizeBinding {
        return ActivityTextSizeBinding.inflate(layoutInflater)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding.textSizeToolbar.setConfirmEnable(true)
        val uts = UserManager.getCurrentUserProfile()?.textSize ?: 0f
        val curStep = if (uts > 0) {
            (uts - 14) / 2f
        } else {
            1f
        }
        var curTextSize = getCurTextSize(curStep)
        binding.textSizeToolbar.initToolbar(R.string.settings_text_size_title, {
            onBackPressedDispatcher.onBackPressed()
        }, {
            UserManager.getCurrentUserProfile()?.let {
                it.textSize = curTextSize
                UserManager.saveCurrentUser(it)
            }
            onBackPressedDispatcher.onBackPressed()
        })
        conversationService = ConversationService::class.service()
        conversationService?.let {
            supportFragmentManager.commit(true) {
                replace(
                    binding.textSizeConversionContainer.id,
                    it.getTextSizeExampleConversationFragment()
                )
            }
        }

        binding.textSizeSlider.value = curStep
        binding.textSizeSlider.addOnChangeListener { _, value, _ ->
            curTextSize = getCurTextSize(value)
            conversationService?.renderTextSizeConversation(curTextSize)
        }
    }

    private fun getCurTextSize(curStep: Float) = 14 + (curStep * 2)

    override fun getEdge(systemBars: Insets): Insets {
        binding.textSizeBottom.setPadding(0, 0, 0, systemBars.bottom + 48.dp2px().toInt())
        return super.getEdge(Insets.of(systemBars.left, systemBars.top, systemBars.right, 0))
    }

    override fun onDestroy() {
        super.onDestroy()
        conversationService?.onDestroy()
    }
}