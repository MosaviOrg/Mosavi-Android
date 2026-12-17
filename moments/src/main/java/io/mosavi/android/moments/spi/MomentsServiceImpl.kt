package io.mosavi.android.moments.spi

import io.mosavi.android.moments.data.MomentsRepository
import io.mosavi.android.moments.manager.RelationshipSyncManager
import io.mosavi.android.sdk.model.req.MomentsRelationship
import io.mosavi.android.sdk.model.req.UserMomentsPreviewReq
import io.mosavi.android.sdk.model.res.UserMomentsPreview
import io.mosavi.android.service_interface.moments.MomentsService
import com.xiaojinzi.component.anno.ServiceAnno
import kotlinx.coroutines.flow.Flow

@ServiceAnno(value = [MomentsService::class])
class MomentsServiceImpl : MomentsService {

    override fun fetchUserMomentsPreview(pubkey: String): Flow<UserMomentsPreview> {
        RelationshipSyncManager.reportRelationship(pubkey)
        return MomentsRepository.fetchUserMomentsPreview(UserMomentsPreviewReq(pubkey))
    }

    override fun removeBlockRelationship(pubkey: String, deleteTime: Long) {
        RelationshipSyncManager.reportDeleteRelationship(
            blockList = listOf(
                MomentsRelationship(
                    pubkey, deleteTime * 1000
                )
            )
        )
    }

    override fun reportBlockRelationship(pubkey: String, deleteTime: Long) {
        RelationshipSyncManager.reportUpsertRelationship(
            blockList = listOf(
                MomentsRelationship(
                    pubkey, deleteTime * 1000
                )
            )
        )
    }

    override fun reportFriendShip(pubkey: String, time: Long) {
        RelationshipSyncManager.reportUpsertRelationship(
            listOf(
                MomentsRelationship(
                    pubkey,
                    time * 1000
                )
            )
        )
    }

    override fun reportDeleteRelationship(pubkey: String, deleteTime: Long) {
        RelationshipSyncManager.reportDeleteRelationship(
            friendList = listOf(
                MomentsRelationship(
                    pubkey, deleteTime * 1000
                )
            )
        )
    }

}