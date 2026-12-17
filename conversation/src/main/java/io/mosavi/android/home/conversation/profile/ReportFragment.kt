package io.mosavi.android.home.conversation.profile

import android.os.Bundle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import io.mosavi.android.base.fragment.BaseVMBottomSheetFragment
import io.mosavi.android.base.util.ToasterExt
import io.mosavi.android.base.vm.createFragmentViewModel
import io.mosavi.android.home.R
import io.mosavi.android.home.conversation.profile.vm.ReportVM
import io.mosavi.android.home.databinding.FragmentReportBinding
import io.mosavi.android.home.model.ReportType
import io.mosavi.android.sdk.model.UiState
import com.hjq.toast.Toaster
import com.xiaojinzi.component.anno.AttrValueAutowiredAnno
import kotlinx.coroutines.launch

class ReportBottomSheetFragment : BaseVMBottomSheetFragment<ReportVM, FragmentReportBinding>() {

    @AttrValueAutowiredAnno
    var pubkey: String? = null

    @AttrValueAutowiredAnno
    var type: String? = null

    companion object {
        const val TAG = "ReportBottomSheetFragment"
        fun newInstance(pubkey: String?, type: String) = ReportBottomSheetFragment().apply {
            arguments = Bundle().apply {
                putString("pubkey", pubkey)
                putString("type", type)
            }
        }
    }

    override fun obtainViewModel(): ReportVM {
        return createFragmentViewModel<ReportVM>().value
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
                            dismiss()
                            ToasterExt.done()
                        }

                        is UiState.Error -> {
                            dismissLoadingDialog()
                            Toaster.show(R.string.toast_network_error)
                            dismiss()
                        }

                        else -> {}
                    }
                }
            }
        }
        val title = when (type) {
            ReportType.contact.name -> {
                R.string.chat_details_report_spam_popup_desc
            }

            ReportType.group.name -> {
                R.string.group_details_report_spam_popup_desc
            }

            ReportType.channel.name -> {
                R.string.channel_profile_report_spam_sheet_desc
            }

            else -> {
                R.string.chat_details_report_spam_popup_desc
            }
        }
        binding.reportTitle.setText(title)
        binding.btnReport.setOnClickListener {
            viewModel.report(type, pubkey)
        }
        binding.btnCancel.setOnClickListener {
            dismiss()
        }
    }

    override fun obtainViewBinding(): FragmentReportBinding {
        return FragmentReportBinding.inflate(layoutInflater)
    }
}