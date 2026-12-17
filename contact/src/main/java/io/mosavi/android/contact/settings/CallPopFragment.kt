package io.mosavi.android.contact.settings

import android.os.Bundle
import android.view.View
import io.mosavi.android.base.fragment.BaseBottomSheetFragment
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.contact.R
import io.mosavi.android.contact.databinding.FragmentCallPopBinding
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.nostr.model.CallType
import com.hjq.toast.Toaster
import com.xiaojinzi.component.anno.AttrValueAutowiredAnno
import com.xiaojinzi.component.impl.Router

class CallPopFragment : BaseBottomSheetFragment<FragmentCallPopBinding>() {

    @AttrValueAutowiredAnno
    var pubkey: String? = null

    companion object {
        const val TAG = "CallPopFragment"
        fun newInstance(pubkey: String?) = CallPopFragment().apply {
            arguments = Bundle().apply {
                putString("pubkey", pubkey)
            }
        }
    }

    override fun obtainViewBinding(): FragmentCallPopBinding {
        return FragmentCallPopBinding.inflate(layoutInflater)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.callVoice.setOnClickListener {
            if (MossSDK.hasCallingRoom()) {
                Toaster.show(R.string.video_call_toast_feature_block)
            } else {
                Router.with(activity).host(RouterMap.Call.HOST)
                    .path(RouterMap.Call.PATH)
                    .putString(RouterMap.Call.Params.PUBKEY, pubkey)
                    .putString(
                        RouterMap.Call.Params.TYPE,
                        CallType.VOICE.value
                    )
                    .putBoolean(
                        RouterMap.Call.Params.IS_CALLER, true
                    )
                    .forward()
            }
            dismiss()
        }
        binding.callVideo.setOnClickListener {
            if (MossSDK.hasCallingRoom()) {
                Toaster.show(R.string.video_call_toast_feature_block)
            } else {
                Router.with(activity).host(RouterMap.Call.HOST)
                    .path(RouterMap.Call.PATH)
                    .putString(RouterMap.Call.Params.PUBKEY, pubkey)
                    .putString(
                        RouterMap.Call.Params.TYPE,
                        CallType.VIDEO.value
                    )
                    .putBoolean(
                        RouterMap.Call.Params.IS_CALLER, true
                    )
                    .forward()
            }
            dismiss()
        }
        binding.btnCancel.setOnClickListener { dismiss() }
    }
}