package io.mosavi.android.contact.settings.vm

import androidx.lifecycle.viewModelScope
import io.mosavi.android.contact.vm.BaseContactApplyAndExternalInfoVM
import kotlinx.coroutines.launch

class EditContactVM : BaseContactApplyAndExternalInfoVM() {

    fun submit(
        pubkey: String,
        alias: String,
        remark: String,
        tags: List<String>?,
    ) {
        viewModelScope.launch {
            prepareUpdate(EXTERNAL)
            updateMetadataExtraInfo(pubkey, alias, remark, tags, null)
        }
    }

}