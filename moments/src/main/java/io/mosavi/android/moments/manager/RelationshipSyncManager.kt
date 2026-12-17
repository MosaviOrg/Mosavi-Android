package io.mosavi.android.moments.manager

import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.util.catchApiHttpException
import io.mosavi.android.moments.data.MomentsRepository
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.kv.MossKV
import io.mosavi.android.sdk.model.req.MomentsRelationReq
import io.mosavi.android.sdk.model.req.MomentsRelationship
import io.mosavi.android.sdk.model.req.RelationshipMethod
import io.mosavi.android.sdk.model.schema.ContactRelationship
import io.mosavi.android.sdk.nostr.model.RelationShipState
import io.mosavi.android.sdk.repo.normal.ContactRelationshipRepo
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.toJson
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

object RelationshipSyncManager {

    private const val FULL_MOMENTS_RELATION_UPLOADED_KEY = "fullMomentsRelationUploadedKey"

    private var ioScope = CoroutineScope(Dispatchers.IO)

    fun isFullSyncUploaded(): Boolean {
        return MossKV.getSecretKV().getBoolean(FULL_MOMENTS_RELATION_UPLOADED_KEY, false)
    }

    /**
     * Reports friend relationships and the blocklist (full report/overwrite)
     */
    suspend fun syncFullRelationship() {
        val mk = UserManager.getCurrentUserProfile()?.pubkey
        val friends = ContactRelationshipRepo.instance.getMomentsRelationship(mk)?.map {
            val pk = it.targetKey
            if (pk != null && pk != mk && it.stateTime >= it.deletedTime) {
                return@map MomentsRelationship(pk, it.stateTime * 1000)
            } else {
                return@map null
            }
        }?.mapNotNull { it }
        val blocks = ContactRelationshipRepo.instance.getBlockStatus(mk)?.map {
            val pk = it.targetKey
            if (pk != null && pk != mk) {
                return@map MomentsRelationship(pk, it.blockedTime * 1000)
            } else {
                return@map null
            }
        }?.mapNotNull { it }
        MomentsRepository.syncMomentsRelation(
            MomentsRelationReq(
                friends ?: emptyList(), blocks ?: emptyList(), RelationshipMethod.UPSERT.method
            )
        ).catchApiHttpException {}.collect {
            MossKV.getSecretKV().putBoolean(FULL_MOMENTS_RELATION_UPLOADED_KEY, true)
        }
    }

    /**
     * Reports friend relationships and the blocklist
     * @param data ContactRelationship; data.sourceKey is yourself, data.targetKey is the other party's pubkey
     */
    private fun reportRelationship(data: ContactRelationship) {
        val tk = data.targetKey
        if (tk == null) return
        if (data.deleted) {
            // Delete
            reportDeleteRelationship(listOf(MomentsRelationship(tk, data.deletedTime * 1000)))
        } else if (data.blocked) {
            // Block
            reportUpsertRelationship(
                blockList = listOf(
                    MomentsRelationship(
                        tk, data.blockedTime * 1000
                    )
                )
            )
        } else if (data.state == RelationShipState.ACCEPT.value || data.state == RelationShipState.APPLY.value) {
            // Friend
            reportUpsertRelationship(
                friendList = listOf(
                    MomentsRelationship(
                        tk, data.stateTime * 1000
                    )
                )
            )
        }
    }

    /**
     * Reports a delta (add/update)
     */
    fun reportUpsertRelationship(
        friendList: List<MomentsRelationship> = emptyList(),
        blockList: List<MomentsRelationship> = emptyList()
    ) {
        ioScope.launch {
            MomentsRepository.syncMomentsRelation(
                MomentsRelationReq(
                    friendList, blockList, RelationshipMethod.UPSERT.method
                )
            ).catchApiHttpException {
                L.e("reportDiffRelationship error ${friendList.toJson()} ${blockList.toJson()}")
            }.collect {
                L.d("reportDiffRelationship ${friendList.toJson()} ${blockList.toJson()}")
            }
        }
    }

    /**
     * Reports a delta (delete)
     */
    fun reportDeleteRelationship(
        friendList: List<MomentsRelationship> = emptyList(),
        blockList: List<MomentsRelationship> = emptyList()
    ) {
        ioScope.launch {
            MomentsRepository.syncMomentsRelation(
                MomentsRelationReq(
                    friendList, blockList, RelationshipMethod.DELETE.method
                )
            ).catchApiHttpException {
                L.e("reportDeleteRelationship error ${friendList.toJson()} ${blockList.toJson()}")
            }.collect {
                L.d("reportDeleteRelationship ${friendList.toJson()} ${blockList.toJson()}")
            }
        }
    }

    fun reportRelationship(friendPubkey: String) {
        ioScope.launch {
            UserManager.getCurrentUserProfile()?.pubkey?.let {
                ContactRelationshipRepo.instance.queryRelationshipOnlySync(it, friendPubkey)
                    ?.let { ship ->
                        if (ship.deleted) {
                            // Not a friend
                            reportDeleteRelationship(
                                listOf(
                                    MomentsRelationship(
                                        friendPubkey, ship.deletedTime * 1000
                                    )
                                )
                            )
                        } else {
                            // Friend
                            reportUpsertRelationship(
                                friendList = listOf(
                                    MomentsRelationship(
                                        friendPubkey, ship.stateTime * 1000
                                    )
                                )
                            )
                        }
                        if (ship.blocked) {
                            // Blocked
                            reportUpsertRelationship(
                                blockList = listOf(
                                    MomentsRelationship(
                                        friendPubkey, ship.blockedTime * 1000
                                    )
                                )
                            )
                        } else {
                            // Not blocked
                            reportDeleteRelationship(
                                blockList = listOf(
                                    MomentsRelationship(
                                        friendPubkey, MossSDK.getTimestamp() * 1000
                                    )
                                )
                            )
                        }
                    }
            }
        }
    }

}