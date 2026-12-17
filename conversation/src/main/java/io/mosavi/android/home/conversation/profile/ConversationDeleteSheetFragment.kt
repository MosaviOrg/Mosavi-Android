package io.mosavi.android.home.conversation.profile

import android.content.Intent
import android.os.Bundle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import io.mosavi.android.base.fragment.BaseVMBottomSheetFragment
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.vm.createFragmentViewModel
import io.mosavi.android.home.conversation.profile.vm.ConversationDeleteVM
import io.mosavi.android.home.databinding.FragmentSheetCoversationDeleteBinding
import io.mosavi.android.sdk.model.UiState
import com.xiaojinzi.component.anno.AttrValueAutowiredAnno
import com.xiaojinzi.component.impl.Router
import kotlinx.coroutines.launch

/**
 * Clear chat history
 */
class ConversationDeleteSheetFragment :
    BaseVMBottomSheetFragment<ConversationDeleteVM, FragmentSheetCoversationDeleteBinding>() {


    @AttrValueAutowiredAnno
    var pubkey: String? = null

    companion object {
        const val TAG = "ConversationDeleteSheetFragment"
        fun newInstance(pubkey: String) = ConversationDeleteSheetFragment().apply {
            arguments = Bundle().apply {
                putString("pubkey", pubkey)
            }
        }
    }

    override fun obtainViewModel(): ConversationDeleteVM {
        return createFragmentViewModel<ConversationDeleteVM>().value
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
                            Router.with(activity)
                                .host(RouterMap.App.HOST)
                                .path(RouterMap.App.PATH)
                                .addIntentFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
                                .forward {
                                    dismissAllowingStateLoss()
                                }
                        }

                        is UiState.Error -> {

                        }

                        else -> {}
                    }
                }
            }
        }
        binding.btnDelete.setOnClickListener {
            pubkey?.let { p ->
                viewModel.deleteConversationRoom(p)
            }
        }
        binding.btnCancel.setOnClickListener {
            dismiss()
        }
        viewModel.load(pubkey, this)
    }

    override fun obtainViewBinding(): FragmentSheetCoversationDeleteBinding {
        return FragmentSheetCoversationDeleteBinding.inflate(layoutInflater)
    }
}