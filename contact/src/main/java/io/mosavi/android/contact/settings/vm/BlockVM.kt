package io.mosavi.android.contact.settings.vm

import androidx.lifecycle.viewModelScope
import io.mosavi.android.base.manager.DBOperatorManager
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.vm.BaseVM
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.nostr.data.NostrClient
import io.mosavi.android.sdk.nostr.data.Pubkey
import io.mosavi.android.sdk.nostr.model.RelationShip
import io.mosavi.android.sdk.repo.normal.ContactRelationshipRepo
import io.mosavi.android.service_interface.moments.MomentsService
import com.xiaojinzi.component.impl.service.service
import kotlinx.coroutines.launch

class BlockVM : BaseVM<Boolean>() {

    fun block(pubkey: Pubkey, isBlock: Boolean) {
        viewModelScope.launch {
            UserManager.getCurrentUserProfile()?.let { u ->
                ContactRelationshipRepo.instance.queryRelationshipOnlyAsync(u.pubkey, pubkey)
                    .collect { ship ->
                        ship?.let { s ->
                            val rs = RelationShip(
                                s.state ?: "", s.text ?: ""
                            ).apply {
                                stateTime = s.stateTime
                                deleted = s.deleted
                                deletedTime = s.deletedTime
                                blocked = isBlock
                                blockedTime = if (isBlock) MossSDK.getTimestamp() else 0
                            }
                            NostrClient.updateFriendShip(pubkey, rs)
                            DBOperatorManager.updateMetadataExtraInfo(pubkey) {
                                it.isHide = isBlock
                                it.chatting = true
                            }
                        } ?: run {
                            val rs = RelationShip(
                                "", ""
                            ).apply {
                                stateTime = MossSDK.getTimestamp()
                                deleted = false
                                deletedTime = 0
                                blocked = isBlock
                                blockedTime = if (isBlock) MossSDK.getTimestamp() else 0
                            }
                            NostrClient.updateFriendShip(pubkey, rs)
                        }
                        val service = MomentsService::class.service()
                        service?.reportBlockRelationship(pubkey, MossSDK.getTimestamp())
                        DBOperatorManager.updateMetadataExtraInfo(pubkey) {
                            it.chatting = true
                            it.isHide = isBlock
                        }
                    }
            }
        }
    }
}