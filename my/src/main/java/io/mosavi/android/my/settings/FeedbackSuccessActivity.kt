package io.mosavi.android.my.settings

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.core.graphics.Insets
import com.flyjingfish.openimagelib.utils.ScreenUtils
import io.mosavi.android.base.activity.BaseActivity
import io.mosavi.android.base.util.Intents
import io.mosavi.android.base.util.dp2px
import io.mosavi.android.my.R
import io.mosavi.android.my.databinding.ActivityFeedbackSuccessBinding
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.util.Language
import io.mosavi.android.toolkit.web.WebActivity

class FeedbackSuccessActivity : BaseActivity<ActivityFeedbackSuccessBinding>() {

    companion object {
        fun intent(context: Context): Intent {
            return Intents.Builder()
                .setClass(context, FeedbackSuccessActivity::class.java)
                .toIntent()
        }
    }

    override fun obtainViewBinding(): ActivityFeedbackSuccessBinding {
        return ActivityFeedbackSuccessBinding.inflate(layoutInflater)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding.toolbar.setBackIcon(
            io.mosavi.android.resource.R.drawable.ic_back_close
        )
        binding.toolbar.initToolbar(R.string.settings_feedback) {
            onBackPressedDispatcher.onBackPressed()
        }
        val pd = (ScreenUtils.getScreenWidth(this) * 0.21f).toInt()
        val vd = 16.dp2px()
        binding.feedbackSuccessDesc.setPadding(pd, vd, pd, vd)
        binding.buttonNormalQuestion.setOnClickListener {
            startActivity(
                WebActivity.intent(
                    this,
                    "${MossSDK.BASE_URL}/QA/${Language.getExportLanguage()}"
                )
            )
        }
        binding.textClose.setOnClickListener {
            onBackPressedDispatcher.onBackPressed()
        }
    }

    override fun getEdge(systemBars: Insets): Insets {
        return Insets.of(systemBars.left, systemBars.top, systemBars.right, 0)
    }
}