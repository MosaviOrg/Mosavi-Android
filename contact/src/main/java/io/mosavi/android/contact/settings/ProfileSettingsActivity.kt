package io.mosavi.android.contact.settings

import android.content.Context
import android.content.Intent
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import io.mosavi.android.base.activity.BaseVMActivity
import io.mosavi.android.base.util.Intents
import io.mosavi.android.base.util.visible
import io.mosavi.android.base.vm.createViewModel
import io.mosavi.android.contact.R
import io.mosavi.android.contact.databinding.ActivityProfileSettingsBinding
import io.mosavi.android.contact.settings.vm.ProfileSettingsVM
import io.mosavi.android.sdk.model.UiState
import com.xiaojinzi.component.anno.AttrValueAutowiredAnno
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class ProfileSettingsActivity :
    BaseVMActivity<ProfileSettingsVM, ActivityProfileSettingsBinding>() {
    @AttrValueAutowiredAnno
    var pubkey: String? = null

    @AttrValueAutowiredAnno
    var isFriend: Boolean = false

    @AttrValueAutowiredAnno
    var friendName: String? = null

    companion object {
        fun intent(
            context: Context,
            pubkey: String,
            isFriend: Boolean,
            friendName: String?,
        ): Intent {
            return Intents.Builder().setClass(context, ProfileSettingsActivity::class.java)
                .toIntent().apply {
                    putExtra("pubkey", pubkey)
                    putExtra("isFriend", isFriend)
                    putExtra("friendName", friendName)
                }
        }
    }

    override fun obtainViewModel(): ProfileSettingsVM {
        return createViewModel<ProfileSettingsVM>().value
    }

    override fun loadData() {
        binding.profileSettingsToolbar.initToolbar(R.string.profile_settings_title, false) {
            onBackPressedDispatcher.onBackPressed()
        }
        binding.profileSettingsToolbar.setFontBold(true)
        binding.civEditContact.setItem(R.string.edit_contacts_title)
        binding.civEditContact.setTitleFontBold(true)
        binding.civEditContact.setBackgroundColor(getColor(io.mosavi.android.resource.R.color.bg_color_container))

        binding.civEditContact.setOnClickListener {
            pubkey?.let { key ->
                startActivity(EditContactActivity.intent(this, key, friendName, isFriend))
            }
        }

        binding.civReport.setItem(R.string.report_button)
        binding.civReport.setTitleFontBold(true)
        binding.civReport.setBackgroundColor(getColor(io.mosavi.android.resource.R.color.bg_color_container))

        binding.civShareContact.setItem(R.string.profile_settings_share_contact)
        binding.civShareContact.setTitleFontBold(true)
//        binding.civShareContact.visible(isFriend)

        binding.btnDeleteContact.visible(isFriend)
        binding.btnDeleteContact.setOnClickListener {
            pubkey?.let { p ->
                val popUpFragment = DeletePopUpFragment.newInstance(p)
                popUpFragment.show(supportFragmentManager, DeletePopUpFragment.TAG)
            }
        }
        var blockPopUpFragment: BlockPopUpFragment? = null
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.CREATED) {
                viewModel.uiSharedState.collectLatest {
                    when (it) {
                        UiState.Default -> {}
                        is UiState.Error -> {
                            dismissLoadingDialog()
                        }

                        is UiState.Loading -> {
                            showLoadingDialog()
                        }

                        is UiState.Success -> {
                            blockPopUpFragment?.dismiss()
                            binding.svBlock.isChecked = it.data
                            pubkey?.let { p ->
                                binding.svBlock.setOnCheckedChangeListener { _, isChecked ->
                                    if (it.data != isChecked) {
                                        if (isChecked) {
                                            blockPopUpFragment = BlockPopUpFragment.newInstance(p)
                                            blockPopUpFragment?.show(
                                                supportFragmentManager, BlockPopUpFragment.TAG
                                            )
                                            supportFragmentManager.setFragmentResultListener(
                                                BlockPopUpFragment.REQUEST_KEY,
                                                this@ProfileSettingsActivity
                                            ) { requestKey, result ->
                                                if (requestKey == BlockPopUpFragment.REQUEST_KEY) {
                                                    val r = result.getBoolean(
                                                        BlockPopUpFragment.ARGS_IS_BLOCK
                                                    )
                                                    binding.svBlock.isChecked = r
                                                }
                                            }
                                        } else {
                                            viewModel.updateBlock(p, false)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        pubkey?.let { p ->
            viewModel.load(this, p)
        }
    }

    override fun obtainViewBinding(): ActivityProfileSettingsBinding {
        return ActivityProfileSettingsBinding.inflate(layoutInflater)
    }
}