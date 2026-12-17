package io.mosavi.android.contact.group.vm

import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.viewModelScope
import io.mosavi.android.base.model.Divider
import io.mosavi.android.base.model.EmptyItem
import io.mosavi.android.base.model.Footer
import io.mosavi.android.base.model.HeaderItem
import io.mosavi.android.base.observer.MossDBObservable
import io.mosavi.android.base.vm.BaseVM
import io.mosavi.android.contact.R
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.model.schema.GroupMetadata
import io.mosavi.android.sdk.repo.normal.GroupMetadataRepo
import io.mosavi.android.sdk.repo.normal.callback.group.GroupMetadataOperateCallback
import kotlinx.coroutines.launch

class GroupsVM : BaseVM<List<Any>>() {

    fun load(activity: AppCompatActivity) {
        MossDBObservable.addObservable(activity, GroupMetadataRepo.instance,
            object : GroupMetadataOperateCallback {

                override fun onCreate(data: GroupMetadata) {
                }

                override fun onUpdate(data: GroupMetadata) {
                    emit()
                }

                override fun onDelete(data: GroupMetadata) {
                }

            })
        emit()
    }

    private fun emit() {
        val result = mutableListOf<Any>()
        val head = HeaderItem(
            HeaderItem.SEARCH,
            R.string.contacts_tab_name,
            io.mosavi.android.resource.R.drawable.ic_avatar_default,
            0
        )
        result.add(head)
        GroupMetadataRepo.instance.queryAllSavedDtoSync()?.let {
            if (it.isNotEmpty()) {
                it.forEach { i ->
                    result.add(i)
                    result.add(Divider(Divider.DIVIDER))
                }
                result.removeAt(result.lastIndex)
                result.add(Footer("${it.size} ${getStr(R.string.contacts_counts_group_chats)}"))
            } else {
                result.add(EmptyItem(R.string.empty_list_contact_saved_group))
            }
            viewModelScope.launch {
                _uiSharedState.emit(UiState.Success(result))
            }
        }
    }
}