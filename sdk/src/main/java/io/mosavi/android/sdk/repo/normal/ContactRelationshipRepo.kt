package io.mosavi.android.sdk.repo.normal

import io.mosavi.android.sdk.model.dto.ContactItemDto
import io.mosavi.android.sdk.model.dto.ContactRelationshipItemDto
import io.mosavi.android.sdk.model.dto.DBContactItemDto
import io.mosavi.android.sdk.model.dto.DBContactRelationshipItemDto
import io.mosavi.android.sdk.model.schema.Contact
import io.mosavi.android.sdk.model.schema.ContactRelationship
import io.mosavi.android.sdk.model.schema.DBContactRelationship
import io.mosavi.android.sdk.model.schema.UserMetadata
import io.mosavi.android.sdk.nostr.model.FriendType
import io.mosavi.android.sdk.nostr.model.RelationShipState
import io.mosavi.android.sdk.repo.DB
import io.mosavi.android.sdk.repo.normal.callback.contactrelationship.ContactRelationshipOperateCallback
import io.mosavi.android.sdk.repo.normal.callback.contactrelationship.DBContactRelationshipObserver
import io.mosavi.android.sdk.repo.search.SearchContactRepo
import io.mosavi.android.sdk.util.toJson
import com.tencent.wcdb.winq.Order
import kotlinx.coroutines.flow.Flow

class ContactRelationshipRepo(
    override val tableName: String,
    override val observer: DBContactRelationshipObserver,
) : BaseRepo<ContactRelationship, ContactRelationshipOperateCallback>() {

    companion object {
        val instance =
            ContactRelationshipRepo(ContactRelationship.TABLE_NAME, DBContactRelationshipObserver())

        /**
         * Computes the final relationship state from both sides' records
         *
         * @return Pair(state, deleted) where deleted only reflects "whether my side considers it deleted": a one-sided deletion by the other party does not set deleted=true on my side.
         */
        internal fun resolveShipState(
            selfState: String?, selfDeleted: Boolean, selfStateTime: Long, selfDeletedTime: Long,
            otherState: String?, otherDeleted: Boolean, otherStateTime: Long,
        ): Pair<String?, Boolean> {
            if (selfStateTime > otherStateTime) {
                var state = selfState
                if (selfDeleted) {
                    state = RelationShipState.NONE.value
                }
                if (state == RelationShipState.APPLY.value && otherState == RelationShipState.APPLY.value && !selfDeleted && !otherDeleted) {
                    state = RelationShipState.ACCEPT.value
                } else if (otherState == RelationShipState.ACCEPT.value && !selfDeleted && !otherDeleted) {
                    state = RelationShipState.ACCEPT.value
                }
                return Pair(state, selfDeleted)
            } else {
                var state = otherState
                var deleted = otherDeleted
                if (selfDeletedTime > otherStateTime) {
                    deleted = true
                    state = RelationShipState.NONE.value
                }
                if (selfState == RelationShipState.APPLY.value && state == RelationShipState.APPLY.value && !selfDeleted) {
                    state = RelationShipState.ACCEPT.value
                } else if (selfState == RelationShipState.ACCEPT.value && !selfDeleted) {
                    state = RelationShipState.ACCEPT.value
                    deleted = false
                }
                return Pair(state, deleted)
            }
        }
    }

    fun createOrUpdate(mePubkey: String, ship: ContactRelationship) {
        enqueueTask {
            val data = getByType(ship)
            if (data != null) {
                // A late-arriving older event must not roll back the deleted/blocked state, nor trigger the deletion side effects below
                if (ship.eventCreatedAt < data.eventCreatedAt) return@enqueueTask
                if (data.toJson() != ship.toJson()) {
                    update(ship)
                    observer.onUpdate(ship)
                }
            } else {
                create(ship)
                observer.onCreate(ship)
            }
            if (ship.deleted && mePubkey == ship.sourceKey) {
                ContactTagRepo.instance.deleteTags(ship.targetKey)
                ContactRepo.instance.delete(ship.targetKey)
                ConversationRepo.instance.deleteByRoomId(ship.targetKey)
            }
            if (mePubkey == ship.sourceKey) {
                SearchContactRepo.instance.syncContactRow(ship.targetKey)
            }
        }
    }

    private fun getByType(apply: ContactRelationship): ContactRelationship? {
        val data = DB.getDB().getFirstObject(
            DBContactRelationship.allFields(),
            tableName,
            DBContactRelationship.sourceKey.eq(apply.sourceKey)
                .and(DBContactRelationship.targetKey.eq(apply.targetKey))
                .and(DBContactRelationship.type.eq(apply.type))
        )
        return data
    }

    private fun update(apply: ContactRelationship) {
        DB.getDB().updateObject(
            apply,
            DBContactRelationship.allFields(),
            tableName,
            DBContactRelationship.sourceKey.eq(apply.sourceKey)
                .and(DBContactRelationship.targetKey.eq(apply.targetKey))
                .and(DBContactRelationship.type.eq(apply.type))
        )
    }

    private fun create(contactApply: ContactRelationship) {
        DB.getDB().insertObject(contactApply, DBContactRelationship.allFields(), tableName)
    }

    fun queryAll(myPubkey: String, type: FriendType): Flow<List<ContactRelationshipItemDto>> {
        return safeFlowCall {
            val data = getAllObjects(
                "SELECT cr.source_key,cr.target_key,cr.type,cr.state,cr.text,cr.state_time,um.name,um.display_name,um.picture,um.about,um.alias,um.remark,cr.deleted,cr.blocked,cr.deleted_time FROM ${ContactRelationship.TABLE_NAME} AS cr "
                        + "LEFT JOIN ${UserMetadata.TABLE_NAME} AS um ON CASE WHEN cr.target_key='$myPubkey' THEN cr.source_key=um.pubkey ELSE cr.target_key=um.pubkey END "
                        + "WHERE cr.type = '${type.value}' AND cr.source_key != cr.target_key "
                        + "ORDER BY cr.state_time DESC",
                DBContactRelationshipItemDto.allFields()
            ).toMutableList()
            val results = calculateFriendShip(data, myPubkey)
            return@safeFlowCall results
        }
    }

    fun queryShip(sourceKey: String, targetKey: String): Flow<ContactRelationship?> {
        return safeFlowCall {
            val self = DB.getDB().getFirstObject(
                DBContactRelationship.allFields(),
                tableName,
                (DBContactRelationship.sourceKey.eq(sourceKey)
                    .and(DBContactRelationship.targetKey.eq(targetKey)))
            )
            val other = DB.getDB().getFirstObject(
                DBContactRelationship.allFields(),
                tableName,
                (DBContactRelationship.sourceKey.eq(targetKey)
                    .and(DBContactRelationship.targetKey.eq(sourceKey)))
            )
            val result = if ((self?.stateTime ?: 0) > (other?.stateTime ?: 0)) self else other
            val (state, deleted) = resolveShipState(
                selfState = self?.state, selfDeleted = self?.deleted ?: false,
                selfStateTime = self?.stateTime ?: 0, selfDeletedTime = self?.deletedTime ?: 0,
                otherState = other?.state, otherDeleted = other?.deleted ?: false,
                otherStateTime = other?.stateTime ?: 0,
            )
            result?.state = state
            result?.deleted = deleted
            return@safeFlowCall result
        }
    }

    private fun calculateFriendShip(
        data: MutableList<ContactRelationshipItemDto>, myPubkey: String
    ): MutableList<ContactRelationshipItemDto> {
        val seenPairs = mutableSetOf<Set<String?>>()
        val filteredItems = data.filter { item ->
            val pair = setOf(item.sourceKey, item.targetKey)
            if (pair in seenPairs) {
                false
            } else {
                seenPairs.add(pair)
                true
            }
        }
        val results = mutableListOf<ContactRelationshipItemDto>()
        filteredItems.forEach { i ->
            val second = data.find { i.sourceKey == it.targetKey && i.targetKey == it.sourceKey }

            val self = if (i.sourceKey == myPubkey) i else second
            val other = if (i.sourceKey == myPubkey) second else i

            val (state, deleted) = resolveShipState(
                selfState = self?.state, selfDeleted = self?.deleted ?: false,
                selfStateTime = self?.stateTime ?: 0, selfDeletedTime = self?.deletedTime ?: 0,
                otherState = other?.state, otherDeleted = other?.deleted ?: false,
                otherStateTime = other?.stateTime ?: 0,
            )
            i.state = state
            i.deleted = deleted

            val selfBlocked = self?.blocked ?: false
            if (!deleted && !selfBlocked) {
                results.add(i)
            }
        }
        return results
    }

    fun queryRelationshipDoubleApplyState(myPubkey: String): List<ContactRelationship>? {
        return safeCall {
            getAllObjects(
                "SELECT  crs1.*  FROM $tableName AS crs1 " +
                        "JOIN $tableName AS crs2 ON crs2.state='${RelationShipState.APPLY.value}' AND crs1.source_key=crs2.target_key AND crs1.target_key=crs2.source_key "
                        + "WHERE crs1.state='${RelationShipState.APPLY.value}' AND crs1.source_key!='$myPubkey' "
                        + "GROUP BY crs1.source_key",
                DBContactRelationship.allFields()
            )
        }
    }


    fun queryRelationshipOnlyAsync(
        sourceKey: String?,
        targetKey: String?,
    ): Flow<ContactRelationship?> {
        return safeFlowCall {
            queryRelationshipOnly(sourceKey, targetKey)
        }
    }

    fun queryRelationshipOnlySync(
        sourceKey: String?,
        targetKey: String?,
    ): ContactRelationship? {
        return safeCall {
            queryRelationshipOnly(sourceKey, targetKey)
        }
    }

    private fun queryRelationshipOnly(
        sourceKey: String?,
        targetKey: String?,
    ): ContactRelationship? {
        return DB.getDB().getFirstObject(
            DBContactRelationship.allFields(),
            tableName,
            (DBContactRelationship.sourceKey.eq(sourceKey)
                .and(DBContactRelationship.targetKey.eq(targetKey)))
        )
    }

    fun queryAllBlocks(sourceKey: String?): Flow<List<ContactItemDto>> {
        return safeFlowCall {
            return@safeFlowCall queryAllBlocksSync(sourceKey) ?: emptyList()
        }
    }

    fun queryAllBlocksSync(sourceKey: String?): List<ContactItemDto>? {
        return safeCall {
            val d = getAllObjects(
                "SELECT um.pubkey,um.name,um.display_name,um.picture,c.type,um.alias,c.name_latin FROM ${ContactRelationship.TABLE_NAME} AS cr "
                        + "LEFT JOIN ${UserMetadata.TABLE_NAME} AS um ON cr.target_key = um.pubkey "
                        + "LEFT JOIN ${Contact.TABLE_NAME} AS c ON c.pubkey = um.pubkey "
                        + "WHERE cr.source_key = '$sourceKey' AND cr.blocked = ${true}",
                DBContactItemDto.allFields()
            )
            return@safeCall d
        }
    }

    fun queryAllKeys(): MutableList<String>? {
        return safeCall {
            val ids = mutableListOf<String>()
            DB.getDB()
                .getAllRowsFromSQL("SELECT key FROM (SELECT source_key AS key FROM $tableName UNION SELECT target_key AS key FROM $tableName) ")
                .forEach {
                    val key = it[0].text
                    if (!key.isNullOrEmpty()) {
                        ids.add(key)
                    }
                }
            ids
        }
    }

    fun getRequestDirection(mePubkey: String?, pubkey: String?): Boolean {
        return safeCall {
            val result = DB.getDB().getFirstObject(
                DBContactRelationship.allFields(),
                tableName,
                ((DBContactRelationship.sourceKey.eq(mePubkey)
                    .and(DBContactRelationship.targetKey.eq(pubkey))).or(
                        DBContactRelationship.sourceKey.eq(pubkey)
                            .and(DBContactRelationship.targetKey.eq(mePubkey))
                    )).and(DBContactRelationship.state.eq(RelationShipState.APPLY.value)),
                DBContactRelationship.stateTime.order(Order.Desc)
            )
            result?.sourceKey == mePubkey && result?.deleted == false
        } ?: run { false }
    }

    fun getMomentsRelationship(myPubkey: String?): List<ContactRelationship>? {
        return safeCall {
            return@safeCall getAllObjects(
                "SELECT * FROM ${ContactRelationship.TABLE_NAME} "
                        + "WHERE source_key = '$myPubkey'",
                DBContactRelationship.allFields()
            )
        }
    }

    fun getBlockStatus(myPubkey: String?): List<ContactRelationship>? {
        return safeCall {
            return@safeCall getAllObjects(
                "SELECT * FROM ${ContactRelationship.TABLE_NAME} "
                        + "WHERE source_key = '$myPubkey' AND blocked = ${true} ",
                DBContactRelationship.allFields()
            )
        }
    }

    /**
     * Removes from [pubkeys] those deleted or blocked by the current user [myPubkey] and returns the remaining usable pubkeys.
     *
     * Relationship convention: source_key = my side, target_key = the other party (see [queryAllBlocksSync] / [getBlockStatus]).
     * Pubkeys without a relationship record are treated as neither deleted nor blocked and are kept.
     */
    fun calculateNotDeleteAndBlockByPubkeys(myPubkey: String, pubkeys: List<String>): List<String>? {
        return safeCall {
            if (pubkeys.isEmpty()) return@safeCall emptyList()
            val excluded = getAllObjects(
                "SELECT * FROM ${ContactRelationship.TABLE_NAME} AS cr "
                        + "WHERE cr.source_key = '$myPubkey' "
                        + "AND cr.target_key IN (${pubkeys.joinToString(",") { "'$it'" }}) "
                        + "AND (cr.deleted = ${true} OR cr.blocked = ${true}) ",
                DBContactRelationship.allFields()
            ).mapNotNull { it.targetKey }.toSet()
            return@safeCall pubkeys.filter { it !in excluded }
        }
    }
}
