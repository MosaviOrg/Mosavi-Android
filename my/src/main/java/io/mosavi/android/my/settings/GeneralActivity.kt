package io.mosavi.android.my.settings

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import io.mosavi.android.base.activity.BaseActivity
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.ui.UIMode
import io.mosavi.android.base.util.Intents
import io.mosavi.android.my.R
import io.mosavi.android.my.databinding.ActivityGeneralBinding
import io.mosavi.android.sdk.model.req.account.User
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.Language

class GeneralActivity : BaseActivity<ActivityGeneralBinding>() {

    companion object {
        fun intent(context: Context): Intent {
            return Intents.Builder().setClass(context, GeneralActivity::class.java).toIntent()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        init()
    }

    private fun init() {
        var user = UserManager.getCurrentUserProfile()
        if (null != user) {
            binding.mySettingsGeneralLanguage.setContent(user.gender)
            binding.mySettingsGeneralDarkMode.setContent(user.uiMode)
            binding.btnSwitch.isChecked = user.isSendButtonVisible ?: true
        } else {
            L.e("user not logon.")
        }

        binding.mySettingsGeneral.initToolbar(R.string.settings_general) {
            onBackPressedDispatcher.onBackPressed()
        }

        binding.mySettingsGeneralLanguage.setItem(
            R.string.settings_language_title, Language.getCurrentLanguage().name
        )
        binding.mySettingsGeneralDarkMode.setItem(R.string.settings_dark_mode_title)
        binding.mySettingsGeneralDarkMode.setOnClickListener {
            startActivity(DarkModeActivity.intent(this))
        }
        showDarkMode(user)
        val themeResult =
            registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
                user = UserManager.getCurrentUserProfile()
                showDarkMode(user)
            }
        binding.mySettingsGeneralDarkMode.setOnClickListener {
            themeResult.launch(DarkModeActivity.intent(this))
        }
        binding.mySettingsGeneralTextSize.setItem(R.string.settings_text_size_title)
        val nameResult =
            registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
                when (result.resultCode) {
                    RESULT_OK -> {
                        val language = result.data?.getStringExtra("language")
                        val d = LocaleListCompat.forLanguageTags(language)
                        L.d("currentLanguage : " + d.toLanguageTags())
                        AppCompatDelegate.setApplicationLocales(d)
                    }
                }
            }
        binding.mySettingsGeneralLanguage.setOnClickListener {
            nameResult.launch(LanguageActivity.intent(this))
        }
        binding.mySettingsGeneralTextSize.setOnClickListener {
            startActivity(TextSizeActivity.intent(this))
        }
        binding.btnSwitch.setOnCheckedChangeListener { buttonView, isChecked ->
            user?.let {
                it.isSendButtonVisible = isChecked
                UserManager.saveCurrentUser(it)
            }
        }
    }

    private fun showDarkMode(u: User?) {
        u?.let {
            when (it.uiMode) {
                UIMode.Auto.name -> {
                    binding.mySettingsGeneralDarkMode.setContent(R.string.settings_dark_mode_automatic)
                }

                UIMode.Day.name -> {
                    binding.mySettingsGeneralDarkMode.setContent(R.string.settings_dark_mode_disabled)
                }

                UIMode.Night.name -> {
                    binding.mySettingsGeneralDarkMode.setContent(R.string.settings_dark_mode_enabled)
                }
            }
        }
    }

    override fun obtainViewBinding(): ActivityGeneralBinding {
        return ActivityGeneralBinding.inflate(layoutInflater)
    }

}