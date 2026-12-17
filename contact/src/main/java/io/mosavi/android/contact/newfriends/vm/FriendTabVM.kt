package io.mosavi.android.contact.newfriends.vm

import androidx.fragment.app.Fragment
import androidx.lifecycle.viewModelScope
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.model.Divider
import io.mosavi.android.base.model.EmptyItem
import io.mosavi.android.base.observer.MossDBObservable
import io.mosavi.android.base.util.catchDBException
import io.mosavi.android.base.vm.BaseVM
import io.mosavi.android.contact.R
import io.mosavi.android.contact.model.IndexHover
import io.mosavi.android.sdk.model.UiError
import io.mosavi.android.sdk.model.UiState
import io.mosavi.android.sdk.model.dto.ContactItemDto
import io.mosavi.android.sdk.model.dto.ContactRelationshipItemDto
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.model.schema.ContactRelationship
import io.mosavi.android.sdk.model.schema.UserMetadata
import io.mosavi.android.sdk.nostr.model.FriendType
import io.mosavi.android.sdk.repo.normal.ContactRelationshipRepo
import io.mosavi.android.sdk.repo.normal.UserMetadataRepo
import io.mosavi.android.sdk.repo.normal.callback.contactrelationship.ContactRelationshipOperateCallback
import io.mosavi.android.sdk.repo.normal.callback.usermetadata.UserMetadataOperateCallback
import io.mosavi.android.sdk.util.TimeUtils
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class FriendTabVM : BaseVM<List<Any>>() {

    fun loadNostrNewFriends() {
        viewModelScope.launch {
            UserManager.getCurrentUserProfile()?.let { u ->
                ContactRelationshipRepo.instance.queryAll(u.pubkey, FriendType.NOSTR)
                    .catchDBException {
                        _uiSharedState.emit(UiState.Error(UiError(it.code, it.message)))

                    }.collectLatest {
                        _uiSharedState.emit(UiState.Success(it))
                    }
            }
        }
    }

    fun loadMossNewFriends(fragment: Fragment) {
        MossDBObservable.addObservable(fragment,
            UserMetadataRepo.instance,
            object : UserMetadataOperateCallback {
                override fun onContactShowNameChanged(data: ContactItemDto) {
                }

                override fun onCreate(data: UserMetadata) {
                }

                override fun onUpdate(data: UserMetadata) {
                    updateMossNewFriend()
                }

                override fun onDelete(data: UserMetadata) {
                }
            })
        MossDBObservable.addObservable(fragment,
            ContactRelationshipRepo.instance,
            object : ContactRelationshipOperateCallback {
                override fun onCreate(data: ContactRelationship) {
                    updateMossNewFriend()
                }

                override fun onUpdate(data: ContactRelationship) {
                    updateMossNewFriend()
                }

                override fun onDelete(data: ContactRelationship) {
                    updateMossNewFriend()
                }
            })
        updateMossNewFriend()
    }

    private fun updateMossNewFriend() {
        viewModelScope.launch {
            UserManager.getCurrentUserProfile()?.let { u ->
                ContactRelationshipRepo.instance.queryAll(u.pubkey, FriendType.MOSS)
                    .catchDBException {
                        _uiSharedState.emit(UiState.Error(UiError(it.code, it.message)))
                    }.collectLatest {
                        val d1 = mutableListOf<Any>()
                        val d2 = mutableListOf<Any>()
                        val res = mutableListOf<Any>()
                        if (it.isEmpty()) {
                            res.add(EmptyItem(R.string.empty_list_friend_request))
                        } else {
                            it.forEach { d ->
                                if (d.stateTime > TimeUtils.get3DayAgo()) {
                                    d1.add(d)
                                } else {
                                    d2.add(d)
                                }
                            }
                            if (d1.isNotEmpty()) {
                                d1.add(
                                    0,
                                    IndexHover(
                                        getStr(R.string.recently_sector)
                                    )
                                )
                            }
                            if (d2.isNotEmpty()) {
                                d2.add(
                                    0,
                                    IndexHover(
                                        getStr(R.string.overdays_sector)
                                    )
                                )
                            }
                            d1.addAll(d2)
                            d1.forEachIndexed { index, item ->
                                res.add(item)
                                if (item is ContactRelationshipItemDto && index < d1.size - 1) {
                                    val nextItem = d1[index + 1]
                                    val dividerType =
                                        if (nextItem is ContactRelationshipItemDto) Divider.DIVIDER_CONTACT else Divider.DIVIDER
                                    res.add(Divider(dividerType))
                                }
                            }
                            res.add(Divider(Divider.DIVIDER))
                        }
                        _uiSharedState.emit(UiState.Success(res))
                    }
            }

        }
    }
}