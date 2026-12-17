package io.mosavi.android.home.conversation

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.lifecycle.lifecycleScope
import com.drake.spannable.movement.ClickableMovementMethod
import com.drake.spannable.replaceSpan
import com.drake.spannable.span.HighlightSpan
import io.mosavi.android.base.activity.BaseActivity
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.util.Intents
import io.mosavi.android.base.util.RegexUtil
import io.mosavi.android.base.util.catchDBException
import io.mosavi.android.home.databinding.ActivityConversationTextPreviewBinding
import io.mosavi.android.home.util.ConversationUtils
import io.mosavi.android.resource.R
import io.mosavi.android.sdk.repo.normal.ConversationRepo
import io.mosavi.android.sdk.util.L
import io.mosavi.android.toolkit.web.util.ChromeUtils
import com.xiaojinzi.component.anno.AttrValueAutowiredAnno
import kotlinx.coroutines.launch

class ConversationTextPreviewActivity : BaseActivity<ActivityConversationTextPreviewBinding>() {

    @AttrValueAutowiredAnno
    var pubkey: String? = null

    companion object {
        fun intent(context: Context, pubkey: String?): Intent {
            return Intents.Builder().setClass(context, ConversationTextPreviewActivity::class.java)
                .add("pubkey", pubkey).toIntent()
        }
    }

    override fun obtainViewBinding(): ActivityConversationTextPreviewBinding {
        return ActivityConversationTextPreviewBinding.inflate(layoutInflater)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycleScope.launch {
            ConversationRepo.instance.queryConversation(pubkey)
                .catchDBException { e ->
                    L.e(e)
                }.collect { item ->
                    val plaintext = if (ConversationUtils.isUnsupportedMessageType(item?.type)) {
                        getString(io.mosavi.android.sdk.R.string.chat_upgrade_required_to_view_message_placeholder)
                    } else {
                        item?.plaintext
                    }
                    plaintext?.let { txt ->
                        var result: CharSequence = txt
                        result = result.replaceSpan(RegexUtil.url.toRegex()) {
                            val url = it.value
                            HighlightSpan(getColor(R.color.friend_color3)) {
                                ChromeUtils.tryOpenShareUrl(
                                    this@ConversationTextPreviewActivity,
                                    url
                                )
                            }
                        }
                        val textSize = UserManager.getCurrentUserProfile()?.textSize
                            ?: resources.getDimension(R.dimen.font_body_large)
                        binding.textPreview.textSize = textSize + 2
                        binding.textPreview.text = result
                        binding.textPreview.movementMethod = ClickableMovementMethod()
                    }
                }
        }
        binding.previewRoot.setOnClickListener {
            finish()
        }
    }

}