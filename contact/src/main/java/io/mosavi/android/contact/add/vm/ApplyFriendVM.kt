package io.mosavi.android.contact.add.vm

import androidx.lifecycle.viewModelScope
import io.mosavi.android.base.manager.DBOperatorManager
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.contact.vm.BaseContactApplyAndExternalInfoVM
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.model.schema.Contact
import io.mosavi.android.sdk.nostr.data.NostrClient
import io.mosavi.android.sdk.nostr.model.FriendType
import io.mosavi.android.sdk.nostr.model.RelationShip
import io.mosavi.android.sdk.repo.normal.ContactRelationshipRepo
import io.mosavi.android.sdk.repo.normal.ContactRepo
import kotlinx.coroutines.launch

class ApplyFriendVM : BaseContactApplyAndExternalInfoVM() {

    fun applyFriend(pubkey: String, ship: RelationShip, alias: String) {
        if (pubkey.isEmpty()) return
        prepareUpdate(FRIENDSHIP)
        UserManager.getCurrentUserProfile()?.pubkey?.let { mpk ->
            ContactRelationshipRepo.instance.queryRelationshipOnlySync(
                pubkey, mpk
            )?.let { r ->
                if (r.deleted) {
                    apply(pubkey, ship, alias)
                } else {
                    ship.deleted = false
                    ship.deletedTime = r.deletedTime
                    ship.text = r.text
                    ship.state = r.state ?: ""
                    ship.stateTime = MossSDK.getTimestamp()
                    ship.blocked = r.blocked
                    ship.blockedTime = r.blockedTime
                    update(pubkey, ship, alias)
                    val c = Contact()
                    c.pubkey = pubkey
                    c.type = FriendType.MOSS.value
                    ContactRepo.instance.createOrUpdate(c)
                }
            } ?: run {
                apply(pubkey, ship, alias)
            }
        }
    }

    private fun apply(
        pubkey: String,
        ship: RelationShip,
        alias: String,
    ) {
        update(pubkey, ship, alias)
        val event = NostrClient.applyDirectMessage(pubkey, ship)
        UserManager.getCurrentUserProfile()?.let { u ->
            DBOperatorManager.saveNostrDirectMessage(event, u)
        }
    }

    private fun update(
        pubkey: String,
        ship: RelationShip,
        alias: String,
    ) {
        if (alias.isNotEmpty()) {
            prepareUpdate(FRIENDSHIP, EXTERNAL)
        } else {
            prepareUpdate(FRIENDSHIP)
        }
        applyNeedPushEventId = NostrClient.updateFriendShip(pubkey, ship).id
        if (alias.isNotEmpty()) {
            viewModelScope.launch {
                updateMetadataExtraInfo(pubkey, alias, null, null, null)
            }
        }
    }
}