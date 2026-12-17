package io.mosavi.android.contact.add

import android.content.Context
import android.content.Intent
import android.text.Editable
import android.text.TextWatcher
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import io.mosavi.android.base.activity.BaseVMActivity
import io.mosavi.android.base.util.Intents
import io.mosavi.android.base.vm.createViewModel
import io.mosavi.android.contact.R
import io.mosavi.android.contact.add.vm.ConfirmFriendVM
import io.mosavi.android.contact.databinding.ActivityConfirmFriendBinding
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.service_interface.moments.MomentsService
import com.hjq.toast.Toaster
import com.xiaojinzi.component.anno.AttrValueAutowiredAnno
import com.xiaojinzi.component.impl.service.service
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class ConfirmFriendActivity : BaseVMActivity<ConfirmFriendVM, ActivityConfirmFriendBinding>() {

    @AttrValueAutowiredAnno
    var pubkey: String? = null

    var name: String? = null
    private var tags: String = ""
    private var alias: String = ""
    private var remark: String = ""

    companion object {
        fun intent(context: Context, pubkey: String): Intent {
            return Intents.Builder().setClass(context, ConfirmFriendActivity::class.java)
                .add("pubkey", pubkey).toIntent()
        }
    }

    override fun obtainViewModel(): ConfirmFriendVM {
        return createViewModel<ConfirmFriendVM>().value
    }

    override fun loadData() {
        binding.goConfirmFriendToolbar.initToolbar(R.string.confirm_request_title, false, {
            onBackPressedDispatcher.onBackPressed()
        }, {
            pubkey?.let { key ->
                showLoadingDialog()
                viewModel.confirm(key, alias, remark, null)
            }
        })
        binding.goConfirmFriendToolbar.setConfirmEnable(true)
        binding.etAlias.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {
            }

            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                s?.let {
                    alias = it.toString()
                } ?: run {
                    alias = ""
                }
            }

            override fun afterTextChanged(s: Editable?) {
            }
        })

        binding.etTags.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {
            }

            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                s?.let {
                    tags = it.toString()
                } ?: run {
                    tags = ""
                }
            }

            override fun afterTextChanged(s: Editable?) {
            }
        })

        binding.etRemarks.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {
            }

            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                s?.let {
                    remark = s.toString()
                } ?: run {
                    remark = ""
                }
            }

            override fun afterTextChanged(s: Editable?) {
            }
        })

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.CREATED) {
                viewModel.uiExternalInfoShardState.collectLatest {
                    when (it) {
                        UiState.Default -> {}
                        is UiState.Error -> {
                        }

                        is UiState.Loading -> {}
                        is UiState.Success -> {
                            alias = it.data.alias
                            tags = it.data.tags.joinToString(",")
                            remark = it.data.remark
                        }
                    }
                    binding.etAlias.setText(alias)
                    binding.etTags.setText(tags)
                }
            }
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.CREATED) {
                viewModel.uiSharedState.collectLatest {
                    dismissLoadingDialog()
                    when (it) {
                        UiState.Default -> {

                        }

                        is UiState.Error -> {
                            Toaster.show(it.e.message)
                        }

                        is UiState.Loading -> {

                        }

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
        pubkey?.let {
            viewModel.load(this, it)
        }
    }

    override fun obtainViewBinding(): ActivityConfirmFriendBinding {
        return ActivityConfirmFriendBinding.inflate(layoutInflater)
    }

}