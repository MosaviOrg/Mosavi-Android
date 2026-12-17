package io.mosavi.android.my.settings

import android.content.Context
import android.content.Intent
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import io.mosavi.android.base.activity.BaseVMActivity
import io.mosavi.android.base.util.Intents
import io.mosavi.android.base.util.ToasterExt
import io.mosavi.android.base.util.invisible
import io.mosavi.android.base.util.visible
import io.mosavi.android.base.vm.createViewModel
import io.mosavi.android.my.R
import io.mosavi.android.my.databinding.ActivityAboutBinding
import io.mosavi.android.my.settings.vm.AboutVM
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.toolkit.upgrade.AppUpgradeDialogFragment
import kotlinx.coroutines.launch


class AboutActivity : BaseVMActivity<AboutVM, ActivityAboutBinding>() {

    companion object {
        fun intent(context: Context): Intent {
            return Intents.Builder().setClass(context, AboutActivity::class.java).toIntent()
        }
    }

    override fun obtainViewModel() = createViewModel<AboutVM>().value

    override fun loadData() {
        binding.tvVersions.text =
            "${getString(R.string.settings_about_v_info_v_title)} ${MossSDK.appVersionName}"
        binding.aboutToolbar.initToolbar("") {
            finish()
        }
        binding.aboutToolbar.hideDivider()
        // Always English and not localized, so Crowdin over-the-air strings cannot override the license notice
        // (AGPL-3.0 section 0 "Appropriate Legal Notices": copyright, license and where to get the source).
        binding.tvAboutCopyright.text =
            "Copyright (C) 2026 Mosavi. Licensed under the GNU AGPL v3.0, " +
                "with an additional permission under section 7.\n" +
                "Source code: https://github.com/MosaviOrg/Mosavi-Android"
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.CREATED) {
                viewModel.uiSharedState.collect { result ->
                    when (result) {
                        is UiState.Success -> {
                            if (result.data.apkUrl.isNullOrEmpty()) {
                                binding.tvUpdateNew.invisible()
                                binding.tvVersionUpdate.setOnClickListener {
                                    ToasterExt.appLatestVersion()
                                }
                            } else {
                                binding.tvUpdateNew.visible()
                                binding.tvVersionUpdate.setOnClickListener {
                                    AppUpgradeDialogFragment.newInstance(result.data, true)
                                        ?.showNow(
                                            supportFragmentManager,
                                            AppUpgradeDialogFragment.TAG
                                        )
                                }
                            }
                        }

                        is UiState.Error -> {}
                        else -> {}
                    }
                }
            }
        }
        viewModel.checkUpdate()
    }

    override fun obtainViewBinding(): ActivityAboutBinding {
        return ActivityAboutBinding.inflate(layoutInflater)
    }
}