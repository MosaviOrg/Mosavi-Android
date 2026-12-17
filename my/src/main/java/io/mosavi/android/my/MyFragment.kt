package io.mosavi.android.my

import android.os.Bundle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import io.mosavi.android.base.fragment.BaseLazyVMFragment
import io.mosavi.android.base.util.avatar
import io.mosavi.android.base.util.dp2px
import io.mosavi.android.base.vm.createFragmentViewModel
import io.mosavi.android.my.databinding.FragmentMyBinding
import io.mosavi.android.my.profile.MyProfileActivity
import io.mosavi.android.my.settings.FeedbackActivity
import io.mosavi.android.my.settings.SettingsActivity
import io.mosavi.android.sdk.cache.FileCacheManager
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.toolkit.qr.QRCodeActivity
import com.xiaojinzi.component.anno.AttrValueAutowiredAnno
import kotlinx.coroutines.launch
import java.io.File

class MyFragment : BaseLazyVMFragment<MyVM, FragmentMyBinding>() {


    @AttrValueAutowiredAnno
    var insets: IntArray? = null

    override fun obtainViewBinding(): FragmentMyBinding {
        val b = FragmentMyBinding.inflate(layoutInflater)
        insets = arguments?.getIntArray("insets")
        b.myProfile.setPadding(0, (insets?.getOrNull(1) ?: 0).plus(44.dp2px()), 0, 8.dp2px())
        return b
    }

    companion object {
        fun newInstance(insets: IntArray): MyFragment {
            return MyFragment().apply {
                arguments = Bundle().apply {
                    putIntArray("insets", insets)
                }
            }
        }
    }

    override fun obtainViewModel(): MyVM {
        return createFragmentViewModel<MyVM>().value
    }

    override fun loadData() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.CREATED) {
                viewModel.uiSharedState.collect {
                    when (it) {
                        is UiState.Loading -> {
                            showLoadingDialog()
                        }

                        is UiState.Success -> {
                            dismissLoadingDialog()
                            // Show your just-uploaded avatar instantly via the local file mapping; same logic as MyProfileActivity
                            val localAvatar = FileCacheManager.getLocalPath(it.data.picture ?: "")
                                ?.let(::File)?.takeIf { f -> f.exists() && f.length() > 0 }
                            binding.myAvatar.avatar(it.data.pubkey, localAvatar ?: it.data.picture)
                            binding.myUsername.text = it.data.getShowName()
                            binding.myBio.text = it.data.about
                            binding.myPubkeyText.text = it.data.getNpub()
                            binding.myPubkeyCopy.setContent(it.data.getNpub())
                        }

                        is UiState.Error -> {

                        }

                        else -> {}
                    }
                }
            }
        }
        viewModel.loadUser(this)
        binding.myProfile.setOnClickListener { _ ->
            activity?.let { a ->
                startActivity(MyProfileActivity.intent(a))
            }
        }
        binding.myQrCode.setOnClickListener {
            activity?.let { a ->
                startActivity(QRCodeActivity.intent(a, QRCodeActivity.EXTRA_TYPE_USER))
            }
        }
        binding.mySettings.setItem(
            R.string.settings_preferences_menu,
            titleDrawable = io.mosavi.android.resource.R.drawable.ic_my_settings
        )
        binding.mySettings.setOnClickListener {
            activity?.let { a ->
                startActivity(SettingsActivity.intent(a))
            }
        }
        binding.myFeedback.setItem(
            R.string.settings_feedback,
            titleDrawable = io.mosavi.android.resource.R.drawable.ic_settings_feedback
        )
        binding.myFeedback.setOnClickListener {
            activity?.let { a ->
                startActivity(FeedbackActivity.intent(a))
            }
        }
    }
}