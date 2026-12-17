package io.mosavi.android.my.settings

import android.content.Context
import android.content.Intent
import android.os.Bundle
import com.drake.brv.utils.divider
import com.drake.brv.utils.linear
import com.drake.brv.utils.setup
import io.mosavi.android.base.activity.BaseActivity
import io.mosavi.android.base.model.SelectWrapper
import io.mosavi.android.base.util.Intents
import io.mosavi.android.base.util.visible
import io.mosavi.android.my.R
import io.mosavi.android.my.databinding.ActivityLanguageBinding
import io.mosavi.android.my.databinding.RecyclerItemLanguageBinding
import io.mosavi.android.sdk.util.Language

class LanguageActivity : BaseActivity<ActivityLanguageBinding>() {

    companion object {
        fun intent(context: Context): Intent {
            return Intents.Builder().setClass(context, LanguageActivity::class.java).toIntent()
        }
    }

    override fun obtainViewBinding(): ActivityLanguageBinding {
        return ActivityLanguageBinding.inflate(layoutInflater)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        var currentLanguage = Language.getCurrentLanguage().value
        val selectWrappers = Language.getLanguages().map {
            SelectWrapper(it, it.value == currentLanguage)
        }
        binding.languageToolbar.initToolbar(R.string.settings_language_title, {
            onBackPressedDispatcher.onBackPressed()
        }, {
            setResult(RESULT_OK, Intent().putExtra("language", currentLanguage))
            onBackPressedDispatcher.onBackPressed()
        })
        binding.languageToolbar.setConfirmEnable(true)

        binding.languageRecycler.linear()
            .divider(io.mosavi.android.resource.R.drawable.bg_middle_divider).setup {
                addType<SelectWrapper<Language>>(R.layout.recycler_item_language)
                onBind {
                    val m = getModel<SelectWrapper<Language>>()
                    val binding = getBinding<RecyclerItemLanguageBinding>()
                    binding.languageName.text = m.data.name
                    binding.languageSelected.visible(m.isSelected)
                }
                onClick(R.id.language_item) {
                    val m = getModel<SelectWrapper<Language>>()
                    selectWrappers.forEach {
                        currentLanguage = m.data.value
                        it.isSelected = it.data.value == m.data.value
                    }
                    adapter.notifyDataSetChanged()
                }
            }.models = selectWrappers
    }

}