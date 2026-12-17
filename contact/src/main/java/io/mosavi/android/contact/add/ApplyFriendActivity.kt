package io.mosavi.android.contact.add

import android.content.Context
import android.content.Intent
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import io.mosavi.android.base.activity.BaseVMActivity
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.util.Intents
import io.mosavi.android.base.util.setOnSingleClickListener
import io.mosavi.android.base.vm.createViewModel
import io.mosavi.android.contact.R
import io.mosavi.android.contact.add.vm.ApplyFriendVM
import io.mosavi.android.contact.databinding.ActivityApplyFriendBinding
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.nostr.model.RelationShip
import io.mosavi.android.sdk.nostr.model.RelationShipState
import io.mosavi.android.service_interface.moments.MomentsService
import com.xiaojinzi.component.anno.AttrValueAutowiredAnno
import com.xiaojinzi.component.anno.RouterAnno
import com.xiaojinzi.component.impl.service.service
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

@RouterAnno(path = RouterMap.Contact.Apply.PATH)
class ApplyFriendActivity : BaseVMActivity<ApplyFriendVM, ActivityApplyFriendBinding>() {

    @AttrValueAutowiredAnno
    var pubkey: String? = null

    companion object {
        fun intent(context: Context, pubkey: String): Intent {
            return Intents.Builder().setClass(context, ApplyFriendActivity::class.java)
                .add("pubkey", pubkey).toIntent()
        }
    }

    override fun obtainViewModel(): ApplyFriendVM {
        return createViewModel<ApplyFriendVM>().value
    }

    override fun loadData() {
        pubkey?.let {
            viewModel.load(this, it)
        }
        binding.applyFriendToolbar.initToolbar(R.string.send_request_title) {
            onBackPressedDispatcher.onBackPressed()
        }
        binding.applyFriendTitle.setText(R.string.send_request_input_title)
        binding.applyFriendAliasTitle.setText(R.string.alias_title)
        binding.applyFriendSubmit.setText(R.string.send_request_send_button)
        binding.applyFriendMessage.setText(
            "${getString(R.string.send_request_input_desc)} ${
                UserManager.getCurrentUserProfile()?.getShowName()
            }"
        )
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.CREATED) {
                viewModel.uiSharedState.collectLatest {
                    dismissLoadingDialog()
                    when (it) {
                        UiState.Default -> {}
                        is UiState.Error -> {
                        }

                        is UiState.Loading -> {}
                        is UiState.Success -> {
                            val service = MomentsService::class.service()
                            pubkey?.let { pk ->
                                service?.reportFriendShip(pk, MossSDK.getTimestamp())
                            }
                            onBackPressedDispatcher.onBackPressed()
                        }
                    }
                }
            }
        }
        binding.applyFriendSubmit.setOnSingleClickListener {
            pubkey?.let {
                showLoadingDialog()
                var content = binding.applyFriendMessage.text.toString()
                if (content.isEmpty()) {
                    content = getString(R.string.chat_single_content_default_greetings)
                }
                viewModel.applyFriend(
                    it, RelationShip(
                        RelationShipState.APPLY.value, content, MossSDK.getTimestamp()
                    ), binding.applyFriendAlias.text.toString()
                )
            }
        }
    }

    override fun obtainViewBinding(): ActivityApplyFriendBinding {
        return ActivityApplyFriendBinding.inflate(layoutInflater)
    }

}