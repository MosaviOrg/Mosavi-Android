package io.mosavi.android.my.profile

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.annotation.StringRes
import androidx.core.widget.addTextChangedListener
import io.mosavi.android.base.activity.BaseActivity
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.util.Intents
import io.mosavi.android.base.util.RegexUtil
import io.mosavi.android.base.util.nameFilters
import io.mosavi.android.base.util.visible
import io.mosavi.android.my.R
import io.mosavi.android.my.databinding.ActivityProfileInputEditBinding
import io.mosavi.android.sdk.util.UrlUtils.isWebsocketUrl
import com.hjq.toast.Toaster
import com.xiaojinzi.component.anno.AttrValueAutowiredAnno
import com.xiaojinzi.component.anno.RouterAnno

@RouterAnno(path = RouterMap.My.ProfileInputEdit.PATH)
class ProfileInputEditActivity : BaseActivity<ActivityProfileInputEditBinding>() {

    @AttrValueAutowiredAnno
    var content: String? = null

    @AttrValueAutowiredAnno
    var title: Int? = null

    companion object {
        fun intent(context: Context, @StringRes title: Int, content: String): Intent {
            return Intents.Builder().setClass(context, ProfileInputEditActivity::class.java)
                .add("title", title).add("content", content).toIntent()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title?.let {
            binding.profileEditToolbar.initToolbar(it, false, {
                onBackPressedDispatcher.onBackPressed()
            }, {
                var content = binding.profileEditInput.text.toString()
                if (title == R.string.user_name_tips) {
                    if (RegexUtil.containsForbiddenNameVariant(binding.profileEditInput.text.toString())) {
                        Toaster.show(io.mosavi.android.resource.R.string.universal_name_cannot_contain_mosavi)
                        return@initToolbar
                    }
                    content = content.trim()
                }
                setResult(
                    RESULT_OK, intent.putExtra(
                        RouterMap.My.ProfileInputEdit.Params.CONTENT,
                        content
                    )
                )
                onBackPressedDispatcher.onBackPressed()
            })
        }
        binding.profileEditInput.setText(content)
        binding.profileEditToolbar.setConfirmEnable(true)
        if (title == R.string.user_name_tips) {
            binding.profileEditInput.nameFilters()
            binding.profileEditInput.addTextChangedListener {
                val txt = it.toString().trim()
                binding.profileEditToolbar.setConfirmEnable(txt.isNotEmpty())
                binding.profileEditError.visible(txt.isEmpty())
            }
        } else if (title == R.string.relays_add_relay_title) {
            binding.profileEditInput.addTextChangedListener {
                binding.profileEditToolbar.setConfirmEnable(it.toString().isNotEmpty())
                binding.profileEditError.setText(R.string.relays_add_error)
                binding.profileEditError.visible(!it.toString().isWebsocketUrl())
            }
        }
    }

    override fun obtainViewBinding(): ActivityProfileInputEditBinding {
        return ActivityProfileInputEditBinding.inflate(layoutInflater)
    }

}