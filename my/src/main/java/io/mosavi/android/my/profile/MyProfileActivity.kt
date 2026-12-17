package io.mosavi.android.my.profile

import android.content.Context
import android.content.Intent
import android.content.res.Resources
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import io.mosavi.android.base.activity.BaseVMActivity
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.util.Intents
import io.mosavi.android.base.util.avatar
import io.mosavi.android.base.vm.createViewModel
import io.mosavi.android.media_preview.AvatarPreviewActivity
import io.mosavi.android.my.R
import io.mosavi.android.my.databinding.ActivityMyProfileBinding
import io.mosavi.android.my.profile.vm.MyProfileVM
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.cache.FileCacheManager
import io.mosavi.android.sdk.model.MossError
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.nostr.model.AccountMetadata
import io.mosavi.android.sdk.nostr.model.Gender
import com.hjq.toast.Toaster
import kotlinx.coroutines.launch
import java.io.File

class MyProfileActivity : BaseVMActivity<MyProfileVM, ActivityMyProfileBinding>() {

    companion object {
        fun intent(context: Context): Intent {
            return Intents.Builder().setClass(context, MyProfileActivity::class.java).toIntent()
        }
    }

    override fun obtainViewModel(): MyProfileVM {
        return createViewModel<MyProfileVM>().value
    }

    override fun loadData() {
        var avatarUrl: String? = ""
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.CREATED) {
                viewModel.uiSharedState.collect {
                    when (it) {
                        is UiState.Loading -> {
                        }

                        is UiState.Success -> {
                            binding.myProfileToolbar.initToolbar(R.string.profile_title) {
                                onBackPressedDispatcher.onBackPressed()
                            }
                            binding.myProfileUsername.setItem(
                                R.string.user_name_title, it.data.getShowName()
                            )
                            avatarUrl = it.data.picture
                            // Your just-uploaded avatar has the original file on this device (AvatarPreviewVM already wrote the URL -> local path mapping),
                            // so load the local file first for instant display instead of a cold load from the URL; fall back to the URL if there is no mapping
                            val localAvatar = FileCacheManager.getLocalPath(it.data.picture ?: "")
                                ?.let(::File)?.takeIf { f -> f.exists() && f.length() > 0 }
                            binding.myProfilePhoto.avatar(
                                it.data.pubkey, localAvatar ?: it.data.picture
                            )
                            binding.myProfileGender.setItem(
                                R.string.gender_title,
                                if (it.data.gender == Gender.female.name) R.string.gender_option_she else if (it.data.gender == Gender.male.name) R.string.gender_option_he else Resources.ID_NULL
                            )
                            binding.myProfileBio.setItem(R.string.description_title, it.data.about)
                            binding.myProfileRegion.setItem(R.string.region_title, it.data.location)
                        }

                        is UiState.Error -> {
                            if (it.e is MossError.InternalError) {
                                Toaster.show(R.string.toast_network_error)
                            } else {
                                Toaster.show(it.e.message ?: "")
                            }
                        }

                        else -> {}
                    }
                }
            }
        }
        viewModel.loadUser(this)
        val nameResult =
            registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
                when (result.resultCode) {
                    RESULT_OK -> {
                        result.data?.getStringExtra(RouterMap.My.ProfileInputEdit.Params.CONTENT)
                            ?.let {
                                viewModel.updateUser(userToAccount(name = it))
                            }
                    }
                }
            }
        binding.myProfileUsername.setOnClickListener {
            nameResult.launch(
                ProfileInputEditActivity.intent(
                    this, R.string.user_name_tips, binding.myProfileUsername.getContent()
                )
            )
        }
        val bioResult =
            registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
                when (result.resultCode) {
                    RESULT_OK -> {
                        result.data?.getStringExtra(RouterMap.My.ProfileInputEdit.Params.CONTENT)
                            ?.let {
                                viewModel.updateUser(userToAccount(about = it))
                            }
                    }
                }
            }
        binding.myProfileBio.setOnClickListener {
            bioResult.launch(
                ProfileInputEditActivity.intent(
                    this, R.string.description_tips, binding.myProfileBio.getContent()
                )
            )
        }
        binding.myProfileGender.setOnClickListener {
            val user = UserManager.getCurrentUserProfile()
            val genderFragment = GenderFragment.newInstance(user?.gender ?: "")
            genderFragment.show(supportFragmentManager, GenderFragment.TAG)
            val key = GenderFragment.REQUEST_KEY
            supportFragmentManager.setFragmentResultListener(
                key, this
            ) { requestKey, result ->
                if (requestKey == key) {
                    var gender = ""
                    result.getString(GenderFragment.ARGS_GENDER)?.let {
                        gender = it
                    }
                    viewModel.updateUser(userToAccount(gender = gender))
                }
            }
        }
        val regionResult =
            registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
                when (result.resultCode) {
                    RESULT_OK -> {
                        result.data?.getStringExtra(RouterMap.My.ProfileInputEdit.Params.CONTENT)
                            ?.let {
                                viewModel.updateUser(userToAccount(location = it))
                            }
                    }
                }
            }
        binding.myProfileRegion.setOnClickListener {
            regionResult.launch(
                ProfileInputEditActivity.intent(
                    this, R.string.region_tips, binding.myProfileRegion.getContent()
                )
            )
        }
        val avatarResult =
            registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
                when (result.resultCode) {
                    RESULT_OK -> {
                        result.data?.getStringExtra(AvatarPreviewActivity.ARGS_URL)?.let {
                            viewModel.updateUser(userToAccount(picture = it))
                        }
                    }
                }
            }
        binding.myProfilePhotoContainer.setOnClickListener {
            if (MossSDK.hasCallingRoom()) {
                Toaster.show(R.string.video_call_toast_feature_block)
                return@setOnClickListener
            }
            avatarResult.launch(
                AvatarPreviewActivity.intent(this, avatarUrl)
            )
        }
    }

    override fun obtainViewBinding(): ActivityMyProfileBinding {
        return ActivityMyProfileBinding.inflate(layoutInflater)
    }

    private fun userToAccount(
        name: String? = null,
        about: String? = null,
        picture: String? = null,
        location: String? = null,
        gender: String? = null,
    ): AccountMetadata? {
        UserManager.getCurrentUserProfile()?.let {
            val account = AccountMetadata(
                name = name ?: it.name,
                displayName = name ?: it.displayName,
                about = about ?: it.about,
                picture = picture ?: it.picture,
                location = location ?: it.location,
                gender = gender ?: it.gender,
                website = it.website,
                banner = it.banner,
            )
            return account
        } ?: run { return null }
    }

}