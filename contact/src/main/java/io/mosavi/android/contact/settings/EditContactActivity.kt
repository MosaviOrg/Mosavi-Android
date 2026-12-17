package io.mosavi.android.contact.settings

import android.content.Context
import android.content.Intent
import android.text.Editable
import android.text.TextWatcher
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import io.mosavi.android.base.activity.BaseVMActivity
import io.mosavi.android.base.util.Intents
import io.mosavi.android.base.util.nameFilters
import io.mosavi.android.base.vm.createViewModel
import io.mosavi.android.contact.R
import io.mosavi.android.contact.databinding.ActivityEditContactBinding
import io.mosavi.android.contact.settings.vm.EditContactVM
import io.mosavi.android.sdk.model.UiState
import com.hjq.toast.Toaster
import com.xiaojinzi.component.anno.AttrValueAutowiredAnno
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class EditContactActivity :
    BaseVMActivity<EditContactVM, ActivityEditContactBinding>() {

    @AttrValueAutowiredAnno
    var pubkey: String? = null

    @AttrValueAutowiredAnno
    var name: String? = null

    @AttrValueAutowiredAnno
    var isFriend: Boolean = false

    private var tags: String = ""
    private var alias: String = ""
    private var remark: String = ""

    companion object {
        fun intent(context: Context, pubkey: String, name: String?, isFriend: Boolean): Intent {
            return Intents.Builder().setClass(context, EditContactActivity::class.java)
                .add("pubkey", pubkey).add("name", name).add("isFriend", isFriend).toIntent()
        }
    }

    override fun obtainViewModel(): EditContactVM {
        return createViewModel<EditContactVM>().value
    }

    override fun loadData() {
        binding.contactEditToolbar.initToolbar(R.string.edit_contacts_title, false, {
            onBackPressedDispatcher.onBackPressed()
        }, {
            pubkey?.let { key ->
                val rtTags = binding.etTags.text.toString()
                val rtAlias = binding.etAlias.text.toString().trim()
                showLoadingDialog()
                viewModel.submit(key, rtAlias, remark, rtTags.split(","))
            }
        })
        binding.contactEditToolbar.setConfirmEnable(true)
//        binding.tvTags.visible(isFriend)
//        binding.etTags.visible(isFriend)

        val textWatcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}

            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {

                binding.contactEditToolbar.setConfirmEnable(
                    binding.etAlias.text.toString() != alias || binding.etTags.text.toString() != tags
                )

            }

            override fun afterTextChanged(s: Editable?) {}
        }
        binding.etAlias.nameFilters()
        binding.etTags.nameFilters()
        binding.etAlias.addTextChangedListener(textWatcher)
        binding.etTags.addTextChangedListener(textWatcher)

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

    override fun obtainViewBinding(): ActivityEditContactBinding {
        return ActivityEditContactBinding.inflate(layoutInflater)
    }

}