package io.mosavi.android.contact.add.vm

import androidx.lifecycle.viewModelScope
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.contact.vm.BaseContactApplyAndExternalInfoVM
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.nostr.data.NostrClient
import io.mosavi.android.sdk.nostr.model.RelationShip
import io.mosavi.android.sdk.nostr.model.RelationShipState
import io.mosavi.android.sdk.repo.normal.ContactRelationshipRepo
import kotlinx.coroutines.launch

class ConfirmFriendVM : BaseContactApplyAndExternalInfoVM() {

    fun confirm(pubkey: String, alias: String, remark: String, tags: List<String>?) {
        prepareUpdate(FRIENDSHIP, EXTERNAL)
        viewModelScope.launch {
            val updateShip =
                RelationShip(RelationShipState.ACCEPT.value, stateTime = MossSDK.getTimestamp())
            ContactRelationshipRepo.instance.queryRelationshipOnlySync(
                UserManager.getCurrentUserProfile()?.pubkey,
                pubkey
            )?.let {
                updateShip.blocked = it.blocked
                updateShip.blockedTime = it.blockedTime
            }
            NostrClient.updateFriendShip(
                pubkey,
                updateShip
            )
            updateMetadataExtraInfo(pubkey, alias, remark, tags, true)
        }
    }
}
