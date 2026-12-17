package io.mosavi.android.contact.settings

import android.content.Intent
import android.os.Bundle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import io.mosavi.android.base.fragment.BaseVMBottomSheetFragment
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.vm.createFragmentViewModel
import io.mosavi.android.contact.databinding.FragmentDeleteContactPopupBinding
import io.mosavi.android.contact.settings.vm.DeleteContactVM
import io.mosavi.android.sdk.model.UiState
import com.xiaojinzi.component.anno.AttrValueAutowiredAnno
import com.xiaojinzi.component.impl.Router
import kotlinx.coroutines.launch

class DeletePopUpFragment :
    BaseVMBottomSheetFragment<DeleteContactVM, FragmentDeleteContactPopupBinding>() {

    @AttrValueAutowiredAnno
    var pubkey: String? = null

    companion object {
        const val TAG = "DeleteContactPopUpFragment"
        fun newInstance(pubkey: String) = DeletePopUpFragment().apply {
            arguments = Bundle().apply {
                putString("pubkey", pubkey)
            }
        }
    }

    override fun obtainViewModel(): DeleteContactVM {
        return createFragmentViewModel<DeleteContactVM>().value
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
                            Router.with(context)
                                .addIntentFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
                                .host(RouterMap.App.HOST).path(RouterMap.App.PATH)
                                .forward()
                        }

                        is UiState.Error -> {
                            dismissLoadingDialog()
                        }

                        else -> {}
                    }
                }
            }
        }

        binding.btnCancel.setOnClickListener {
            dismiss()
        }
        pubkey?.let { p ->
            viewModel.loadDelete(this, p)
            binding.btnDelete.setOnClickListener {
                viewModel.deleteContact(p)
            }
        }

    }

    override fun obtainViewBinding(): FragmentDeleteContactPopupBinding {
        return FragmentDeleteContactPopupBinding.inflate(layoutInflater)
    }

}