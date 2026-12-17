package io.mosavi.android.contact.settings

import android.content.DialogInterface
import android.os.Bundle
import androidx.fragment.app.setFragmentResult
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import io.mosavi.android.base.fragment.BaseVMBottomSheetFragment
import io.mosavi.android.base.vm.createFragmentViewModel
import io.mosavi.android.contact.databinding.FragmentBlockContactPopupBinding
import io.mosavi.android.contact.settings.vm.BlockVM
import io.mosavi.android.sdk.model.UiState
import com.xiaojinzi.component.anno.AttrValueAutowiredAnno
import kotlinx.coroutines.launch

class BlockPopUpFragment : BaseVMBottomSheetFragment<BlockVM, FragmentBlockContactPopupBinding>() {

    @AttrValueAutowiredAnno
    var pubkey: String? = null

    var isBlock = false

    companion object {
        const val TAG = "BlockPopUpFragment"
        const val REQUEST_KEY = "block_pop_up_request"
        const val ARGS_IS_BLOCK = "is_block"
        fun newInstance(pubkey: String) = BlockPopUpFragment().apply {
            arguments = Bundle().apply {
                putString("pubkey", pubkey)
            }
        }
    }

    override fun obtainViewModel(): BlockVM {
        return createFragmentViewModel<BlockVM>().value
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
            binding.btnBlock.setOnClickListener {
                isBlock = true
                viewModel.block(p, isBlock)
            }
        }
    }

    override fun onDismiss(dialog: DialogInterface) {
        super.onDismiss(dialog)
        setFragmentResult(REQUEST_KEY, Bundle().apply { putBoolean(ARGS_IS_BLOCK, isBlock) })
    }

    override fun obtainViewBinding(): FragmentBlockContactPopupBinding {
        return FragmentBlockContactPopupBinding.inflate(layoutInflater)
    }
}