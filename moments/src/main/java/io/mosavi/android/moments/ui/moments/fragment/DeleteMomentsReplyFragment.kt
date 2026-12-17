package io.mosavi.android.moments.ui.moments.fragment

import android.os.Bundle
import android.view.View
import io.mosavi.android.base.eventbus.CoroutineEventBus
import io.mosavi.android.base.fragment.BaseBottomSheetFragment
import io.mosavi.android.base.model.eventbus.RequestDeleteMomentsReply
import io.mosavi.android.moments.R
import io.mosavi.android.moments.databinding.FragmentDeletMomentsReplyBinding
import io.mosavi.android.sdk.util.NetworkUtils
import com.hjq.toast.Toaster
import com.xiaojinzi.component.anno.AttrValueAutowiredAnno

class DeleteMomentsReplyFragment() : BaseBottomSheetFragment<FragmentDeletMomentsReplyBinding>() {

    @AttrValueAutowiredAnno
    var postId: String = ""

    @AttrValueAutowiredAnno
    var authorPubkey: String = ""

    @AttrValueAutowiredAnno
    var replyId: String = ""

    companion object {
        const val TAG = "DeleteMomentsReplyFragment"
        fun newInstance(postId: String, authorPubkey: String, replyId: String) =
            DeleteMomentsReplyFragment().apply {
                arguments = Bundle().apply {
                    putString("postId", postId)
                    putString("authorPubkey", authorPubkey)
                    putString("replyId", replyId)
                }
            }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.tvDeleteMomentsReply.setOnClickListener {
            if (!NetworkUtils.checkNetworkConnected()) {
                Toaster.show(R.string.toast_network_error)
                return@setOnClickListener
            }
            CoroutineEventBus.tryPost(RequestDeleteMomentsReply(postId, authorPubkey, replyId))
            dismiss()
        }
        binding.tvCancel.setOnClickListener {
            dismiss()
        }
    }

    override fun obtainViewBinding(): FragmentDeletMomentsReplyBinding {
        return FragmentDeletMomentsReplyBinding.inflate(layoutInflater)
    }

}