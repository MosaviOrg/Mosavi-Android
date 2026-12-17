package io.mosavi.android.my.settings

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import io.mosavi.android.base.activity.BaseActivity
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.ui.UIMode
import io.mosavi.android.base.util.Intents
import io.mosavi.android.base.util.gone
import io.mosavi.android.base.util.setAppTheme
import io.mosavi.android.base.util.visible
import io.mosavi.android.my.R
import io.mosavi.android.my.databinding.ActivityDarkModeBinding
import io.mosavi.android.sdk.model.req.account.User

class DarkModeActivity : BaseActivity<ActivityDarkModeBinding>() {

    companion object {
        fun intent(context: Context): Intent {
            return Intents.Builder().setClass(context, DarkModeActivity::class.java).toIntent()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        init()
    }

    private fun init() {
        binding.mySettingsGeneralDarkMode.initToolbar(R.string.settings_dark_mode_title) {
            onBackPressedDispatcher.onBackPressed()
        }
        UserManager.getCurrentUserProfile()?.let { u ->
            showMode(u)
            binding.tvDarkMode.setOnClickListener {
                showDarkMode(u)
                saveMode(u)
            }
            binding.tvLightMode.setOnClickListener {
                showLightMode(u)
                saveMode(u)
            }
            binding.btnSwitch.setOnClickListener { _ ->
                u.uiMode = if (binding.btnSwitch.isChecked) {
                    UIMode.Auto.name
                } else {
                    val currentNightMode =
                        resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
                    when (currentNightMode) {
                        Configuration.UI_MODE_NIGHT_NO -> {
                            UIMode.Day.name
                        }

                        Configuration.UI_MODE_NIGHT_YES -> {
                            UIMode.Night.name
                        }

                        else -> {
                            UIMode.Day.name
                        }
                    }
                }
                showMode(u)
                saveMode(u)
            }
        }
    }

    private fun saveMode(u: User) {
        UserManager.saveCurrentUser(u)
        setAppTheme(u.uiMode)
    }

    private fun showMode(it: User) {
        when (it.uiMode) {
            UIMode.Auto.name -> {
                binding.btnSwitch.isChecked = true
                binding.llModeSelector.gone()
            }

            UIMode.Day.name -> {
                binding.llModeSelector.visible()
                binding.btnSwitch.isChecked = false
                showLightMode(it)
            }

            UIMode.Night.name -> {
                binding.llModeSelector.visible()
                binding.btnSwitch.isChecked = false
                showDarkMode(it)
            }
        }
    }

    override fun obtainViewBinding(): ActivityDarkModeBinding {
        return ActivityDarkModeBinding.inflate(layoutInflater)
    }

    private fun showLightMode(user: User) {
        user.uiMode = UIMode.Day.name
        binding.tvLightMode.isSelected = true
        binding.tvDarkMode.isSelected = false
        binding.tvLightMode.setCompoundDrawablesRelativeWithIntrinsicBounds(
            0, 0, io.mosavi.android.resource.R.drawable.ic_selected_brand, 0
        )
        binding.tvDarkMode.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, 0, 0)
    }

    private fun showDarkMode(user: User) {
        user.uiMode = UIMode.Night.name
        binding.tvLightMode.isSelected = false
        binding.tvDarkMode.isSelected = true
        binding.tvDarkMode.setCompoundDrawablesRelativeWithIntrinsicBounds(
            0, 0, io.mosavi.android.resource.R.drawable.ic_selected_brand, 0
        )
        binding.tvLightMode.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, 0, 0)
    }
}