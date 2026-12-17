package io.mosavi.android.my

import androidx.lifecycle.viewModelScope
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.observer.MossDBObservable
import io.mosavi.android.base.vm.BaseVM
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.dto.ContactItemDto
import io.mosavi.android.sdk.model.req.account.User
import io.mosavi.android.sdk.model.schema.UserMetadata
import io.mosavi.android.sdk.repo.normal.UserMetadataRepo
import io.mosavi.android.sdk.repo.normal.callback.usermetadata.UserMetadataOperateCallback
import io.mosavi.android.sdk.util.L
import kotlinx.coroutines.launch

class MyVM : BaseVM<User>() {

    fun loadUser(fragment: MyFragment) {
        viewModelScope.launch {
            UserManager.getCurrentUserProfile()?.let {
                _uiSharedState.emit(UiState.Success(it))
            }
        }
        MossDBObservable.addObservable(
            fragment, UserMetadataRepo.instance,
            object : UserMetadataOperateCallback {
                override fun onContactShowNameChanged(data: ContactItemDto) {
                }

                override fun onCreate(data: UserMetadata) {
                }

                override fun onUpdate(data: UserMetadata) {
                    UserManager.getCurrentUserProfile()?.let { user ->
                        if (data.pubkey == user.pubkey) {
                            // Don't write or emit when no field changed: DB onUpdate calls back repeatedly with the same content,
                            // and repeatedly rebinding the avatar cancels Coil's in-flight request, leaving the avatar stuck on the placeholder
                            val changed = user.name != data.name ||
                                    user.picture != data.picture ||
                                    user.displayName != data.displayName ||
                                    user.about != data.about ||
                                    user.gender != data.gender ||
                                    user.createdAt != data.createdAt
                            if (!changed) return
                            user.name = data.name
                            user.picture = data.picture
                            user.displayName = data.displayName
                            user.about = data.about
                            user.gender = data.gender
                            user.createdAt = data.createdAt
                            L.d("name ${user.name} createdAt ${user.createdAt}")
                            UserManager.saveCurrentUser(user)
                            viewModelScope.launch {
                                UserManager.getCurrentUserProfile()?.let { u ->
                                    _uiSharedState.emit(UiState.Success(u))
                                }
                            }
                        }
                    }
                }

                override fun onDelete(data: UserMetadata) {
                }

            })
    }

}