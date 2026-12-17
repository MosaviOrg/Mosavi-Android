package io.mosavi.android.sdk.repo.normal

import io.mosavi.android.sdk.model.dto.DBGroupMemberDto
import io.mosavi.android.sdk.model.dto.GroupMemberDto
import io.mosavi.android.sdk.model.schema.DBGroupMember
import io.mosavi.android.sdk.model.schema.DBSearchContact
import io.mosavi.android.sdk.model.schema.GroupMember
import io.mosavi.android.sdk.model.schema.SearchContact
import io.mosavi.android.sdk.model.schema.UserMetadata
import io.mosavi.android.sdk.nostr.model.GroupMemberRole
import io.mosavi.android.sdk.repo.DB
import io.mosavi.android.sdk.repo.normal.callback.group.DBGroupMemberObserver
import io.mosavi.android.sdk.repo.normal.callback.group.GroupMemberOperateCallback
import io.mosavi.android.sdk.repo.search.SearchContactRepo
import com.tencent.wcdb.core.Handle
import com.tencent.wcdb.winq.Order
import kotlinx.coroutines.flow.Flow

class GroupMemberRepo(
    override val tableName: String,
    override val observer: DBGroupMemberObserver,
) : BaseRepo<GroupMember, GroupMemberOperateCallback>() {

    companion object {
        val instance = GroupMemberRepo(GroupMember.TABLE_NAME, DBGroupMemberObserver())
    }

    fun createOrUpdate(gm: GroupMember) {
        enqueueTask {
            createOrUpdateByHandle(gm)
        }
    }

    fun createOrUpdateByHandle(gm: GroupMember, h: Handle? = null) {
        val data = get(gm.id, gm.pubkey, h)
        if (data == null) {
            create(gm, h)
            createSearch(gm)
        } else {
            update(gm, h)
            createSearch(gm)
        }
    }

    /** Upserts only role/memberVer, so local fields such as alias, nameLatin, and orderIndex aren't overwritten. */
    fun upsertRole(
        groupId: String?,
        pubkey: String?,
        role: Int,
        memberVer: Long,
        h: Handle? = null,
    ) {
        val gm = GroupMember().apply {
            id = groupId
            this.pubkey = pubkey
            this.role = role
            this.memberVer = memberVer
        }
        val data = get(groupId, pubkey, h)
        if (data == null) {
            create(gm, h)
            createSearch(gm)
        } else {
            withHandle(h) { r ->
                r.updateObject(
                    gm,
                    arrayOf(DBGroupMember.role, DBGroupMember.memberVer),
                    tableName,
                    DBGroupMember.id.eq(groupId).and(DBGroupMember.pubkey.eq(pubkey))
                )
            }
            if (h == null) {
                observer.onUpdate(gm)
            }
        }
    }

    /**
     * Batch create/update of group members: during login sync, writes the whole batch to the main database at once and builds search indexes in bulk, replacing per-item createOrUpdate.
     *
     * On the per-item path each member is enqueued, fetched, and safeQueried separately with two table writes; tens of thousands of members at login would clog the search write queue
     * for minutes, and contact/channel indexes queued behind member tasks would take ages to build. The main table has no primary key, so existing rows are queried per group and diffed:
     * new rows are batch-inserted, existing ones updated one by one; UserMetadata is fetched in one batch instead of per-item [UserMetadataRepo.safeQuery].
     */
    fun createOrUpdateBatch(members: List<GroupMember>) {
        if (members.isEmpty()) return
        enqueueTask {
            val existingKeys = HashSet<String>()
            members.groupBy { it.id }.forEach { (groupId, ms) ->
                val pubkeys = ms.mapNotNull { it.pubkey }
                if (pubkeys.isNotEmpty()) {
                    // Fetch only the two columns needed for the dedup key, without deserializing whole rows
                    DB.getDB().getAllObjects(
                        arrayOf(DBGroupMember.id, DBGroupMember.pubkey), tableName,
                        DBGroupMember.id.eq(groupId).and(DBGroupMember.pubkey.`in`(pubkeys))
                    ).forEach { existingKeys.add("${it.id}|${it.pubkey}") }
                }
            }
            val (toUpdate, toCreate) = members.partition { "${it.id}|${it.pubkey}" in existingKeys }
            if (toCreate.isNotEmpty()) {
                DB.getDB().insertObjects(toCreate, DBGroupMember.allBindingFields(), tableName)
            }
            if (toUpdate.isNotEmpty()) {
                // Merge N updates into one transaction instead of committing each separately
                DB.getDB().runTransaction { h ->
                    toUpdate.forEach { gm ->
                        h.updateObject(
                            gm, DBGroupMember.allBindingFields(), tableName,
                            DBGroupMember.id.eq(gm.id).and(DBGroupMember.pubkey.eq(gm.pubkey))
                        )
                    }
                    true
                }
            }
            toCreate.forEach { observer.onCreate(it) }
            toUpdate.forEach { observer.onUpdate(it) }

            val umMap = UserMetadataRepo.instance
                .queryByPubkeys(members.mapNotNull { it.pubkey }.distinct())
                .orEmpty()
                .associateBy { it.pubkey }
            val searchList = members.map { buildMemberSearchRow(it, umMap[it.pubkey]) }
            SearchContactRepo.instance.createOrUpdateGroupMemberBatch(searchList)
        }
    }

    private fun createSearch(gm: GroupMember) {
        val s = buildMemberSearchRow(gm, UserMetadataRepo.instance.safeQuery(gm.pubkey))
        SearchContactRepo.instance.createOrUpdate(s)
    }

    /** Builds a group member search index row from a group member and its UserMetadata; shared by the single and batch paths to keep field mapping from drifting. */
    private fun buildMemberSearchRow(gm: GroupMember, u: UserMetadata?) = SearchContact().apply {
        id = gm.pubkey
        groupId = gm.id
        name = u?.getRealName()
        alias = u?.alias
        groupAlias = gm.alias
        type = SearchContact.TYPE_GROUP_MEMBER
    }

    private fun update(gm: GroupMember, h: Handle? = null) = withHandle(h) { r ->
        r.updateObject(
            gm,
            DBGroupMember.allBindingFields(),
            tableName,
            DBGroupMember.id.eq(gm.id).and(DBGroupMember.pubkey.eq(gm.pubkey))
        )
        if (h == null) {
            observer.onUpdate(gm)
        }
    }

    fun updateAsync(gm: GroupMember) {
        enqueueTask {
            update(gm)
        }
    }

    private fun create(gm: GroupMember, h: Handle? = null) = withHandle(h) { r ->
        r.insertObject(gm, DBGroupMember.allBindingFields(), tableName)
        if (h == null) {
            observer.onCreate(gm)
        }
    }

    private fun query(id: String?): List<GroupMemberDto> {
        return getAllObjects(
            "SELECT gmr.pubkey,${ConversationRoomRepo.instance.prepareGroupShowName()} AS name,um.picture,gmr.role,gmr.name_latin FROM $tableName AS gmr "
                    + "LEFT JOIN ${UserMetadata.TABLE_NAME} AS um ON um.pubkey = gmr.pubkey "
                    + "WHERE gmr.id = '$id' "
                    + "ORDER BY gmr.role DESC,gmr.order_index ASC",
            DBGroupMemberDto.allBindingFields()
        )
    }

    fun queryMember(groupId: String?, pubkey: String?): GroupMemberDto? {
        return safeCall {
            getObject(
                "SELECT gmr.pubkey,${ConversationRoomRepo.instance.prepareGroupShowName()} AS name,um.picture,gmr.role,gmr.name_latin FROM $tableName AS gmr "
                        + "LEFT JOIN ${UserMetadata.TABLE_NAME} AS um ON um.pubkey = gmr.pubkey "
                        + "WHERE gmr.id = '$groupId' AND gmr.pubkey = '$pubkey' "
                        + "ORDER BY gmr.role DESC,gmr.order_index ASC",
                DBGroupMemberDto.allBindingFields()
            )
        }
    }

    private fun get(id: String?, pubkey: String?, h: Handle? = null): GroupMember? {
        return safeCall {
            withHandle(h) { r ->
                r.getFirstObject(
                    DBGroupMember.allBindingFields(),
                    tableName,
                    DBGroupMember.id.eq(id).and(DBGroupMember.pubkey.eq(pubkey))
                )
            }
        }
    }

    fun getNotLeft(id: String?, pubkey: String?): GroupMember? {
        return safeCall {
            DB.getDB().getFirstObject(
                DBGroupMember.allBindingFields(),
                tableName,
                DBGroupMember.id.eq(id).and(DBGroupMember.pubkey.eq(pubkey))
            )
        }
    }

    fun querySync(id: String?): List<GroupMemberDto>? {
        return safeCall {
            query(id)
        }
    }

    fun queryAsync(id: String?): Flow<List<GroupMemberDto>> {
        return safeFlowCall {
            query(id)
        }
    }

    fun queryAllSync(): List<GroupMember>? {
        return safeCall {
            getAllObjects(
                "SELECT * FROM $tableName GROUP BY pubkey ORDER BY role DESC,order_index ASC",
                DBGroupMember.allBindingFields()
            )
        }
    }

    fun queryAllGroupsByMe(mePubkey: String): List<GroupMember>? {
        return safeCall {
            DB.getDB().getAllObjects(
                DBGroupMember.allBindingFields(),
                tableName,
                DBGroupMember.pubkey.eq(mePubkey)
            )
        }
    }

    fun hasMe(id: String?, pubkey: String?): Boolean? {
        return safeCall {
            val gm = getNotLeft(id, pubkey)
            return@safeCall gm != null && gm.pubkey != null
        }
    }

    fun querySyncByPubkeys(id: String?, pubkeys: Array<String>?): List<GroupMemberDto>? {
        return safeCall {
            val final = pubkeys?.map { "'$it'" }
            getAllObjects(
                "SELECT gmr.pubkey,CASE WHEN gmr.alias !='' THEN gmr.alias ELSE CASE WHEN um.display_name !='' THEN um.display_name ELSE um.name END END AS name,um.picture,gmr.role,gmr.name_latin FROM $tableName AS gmr "
                        + "LEFT JOIN ${UserMetadata.TABLE_NAME} AS um ON um.pubkey = gmr.pubkey "
                        + "WHERE gmr.id = '$id' AND um.pubkey IN (${
                    final?.joinToString(",")
                }) " + "ORDER BY gmr.role DESC,gmr.order_index ASC",
                DBGroupMemberDto.allBindingFields()
            )
        }
    }

    fun delete(groupId: String?, pubkey: String?) {
        enqueueTask {
            val c = GroupMember()
            c.id = groupId
            c.pubkey = pubkey
            DB.getDB().deleteObjects(
                tableName, DBGroupMember.pubkey.eq(pubkey).and(DBGroupMember.id.eq(groupId))
            )
            SearchContactRepo.instance.delete(SearchContact.TYPE_GROUP_MEMBER, pubkey, groupId)
            observer.onDelete(c)
        }
    }


    fun delete(groupId: String?, pubkeys: List<String>) {
        if (pubkeys.isEmpty()) {
            return
        }

        delete(groupId, pubkeys) {
            observer.onDelete(it)
        }
    }

    fun delete(groupId: String?, pubkeys: List<String>, cb: (GroupMember) -> Unit) {
        if (pubkeys.isEmpty()) {
            return
        }
        enqueueTask {
            val c = GroupMember()
            c.id = groupId
            DB.getDB().deleteObjects(
                tableName, DBGroupMember.pubkey.`in`(pubkeys).and(DBGroupMember.id.eq(groupId))
            )
            pubkeys.forEach { pk ->
                SearchContactRepo.instance.delete(SearchContact.TYPE_GROUP_MEMBER, pk, groupId)
            }
            cb.invoke(c)
        }
    }

    fun queryAllSearch(): Flow<List<SearchContact>?> {
        return safeFlowCall {
            getAllObjects(
                "SELECT gm.pubkey AS id,um.name,um.alias,gm.alias AS group_alias,gm.id AS group_id,0 FROM $tableName AS gm " + "JOIN ${UserMetadata.TABLE_NAME} AS um ON um.pubkey = gm.pubkey ",
                DBSearchContact.allBindingFields()
            )
        }
    }

    fun querySync(groupId: String?, pubkey: String?): GroupMember? {
        return safeCall {
            DB.getDB().getFirstObject(
                DBGroupMember.allBindingFields(),
                tableName,
                DBGroupMember.pubkey.eq(pubkey).and(DBGroupMember.id.eq(groupId))
            )
        }
    }


    fun queryAdminsSync(groupId: String?): List<GroupMemberDto>? {
        return safeCall {
            getAllObjects(
                "SELECT gmr.pubkey,${ConversationRoomRepo.instance.prepareGroupShowName()} AS name,um.picture,gmr.role,gmr.name_latin FROM $tableName AS gmr "
                        + "LEFT JOIN ${UserMetadata.TABLE_NAME} AS um ON um.pubkey = gmr.pubkey "
                        + "WHERE gmr.id = '$groupId' AND gmr.role = ${GroupMemberRole.ADMIN.value} "
                        + "ORDER BY gmr.order_index ASC",
                DBGroupMemberDto.allBindingFields()
            )
        }
    }

    fun queryDtoSync(groupId: String?, pubkey: String?): GroupMemberDto? {
        return safeCall {
            getObject(
                "SELECT gmr.pubkey,${ConversationRoomRepo.instance.prepareGroupShowName()} AS name,um.picture,gmr.role,gmr.name_latin FROM $tableName AS gmr "
                        + "LEFT JOIN ${UserMetadata.TABLE_NAME} AS um ON um.pubkey = gmr.pubkey "
                        + "WHERE gmr.id = '$groupId' AND gmr.pubkey = '$pubkey' ",
                DBGroupMemberDto.allBindingFields()
            )
        }
    }

    fun queryDtoNameSync(groupId: String?, pubkey: String?): GroupMemberDto? {
        return safeCall {
            getObject(
                "SELECT um.pubkey,${ConversationRoomRepo.instance.prepareGroupShowName()} AS name,um.picture,gmr.role,gmr.name_latin FROM ${UserMetadata.TABLE_NAME} AS um "
                        + "LEFT JOIN $tableName AS gmr ON um.pubkey = gmr.pubkey AND gmr.id = '$groupId' AND gmr.pubkey = '$pubkey' "
                        + "WHERE um.pubkey = '$pubkey'",
                DBGroupMemberDto.allBindingFields()
            )
        }
    }

    fun delete(groupId: String?) {
        enqueueTask {
            deleteByHandle(groupId)
        }
    }

    fun deleteByHandle(groupId: String?, h: Handle? = null): GroupMember {
        val c = GroupMember()
        c.id = groupId
        withHandle(h) { r ->
            r.deleteObjects(
                tableName, DBGroupMember.id.eq(groupId)
            )
            if (h == null) {
                observer.onDelete(c)
            }
        }
        SearchContactRepo.instance.deleteGroupMember(groupId)
        return c
    }

    fun notifyOnDelete(c: GroupMember?) {
        c ?: return
        observer.onDelete(c)
    }

    /**
     * Number of active members in the group
     */
    fun queryEffectiveCount(groupId: String?): Int? {
        return safeCall {
            DB.getDB().getValue(
                DBGroupMember.id.count(),
                tableName,
                DBGroupMember.id.eq(groupId)
            )?.int
        }
    }

    /**
     * Batch-queries the active member counts of multiple groups. A single `IN` query fetches all relevant member rows, which are grouped and counted in memory by
     * [DBGroupMember.id], avoiding one query per group.
     *
     * @return a `groupId -> member count` map; empty if [ids] is empty or the query fails (missing groups count as 0).
     */
    fun queryEffectiveCountByIds(ids: List<String>): Map<String, Int> {
        if (ids.isEmpty()) return emptyMap()
        return safeCall {
            DB.getDB().getAllObjects(
                DBGroupMember.allBindingFields(),
                tableName,
                DBGroupMember.id.`in`(ids)
            ).mapNotNull { it.id }.groupingBy { it }.eachCount()
        } ?: emptyMap()
    }

    /**
     * Gets a group member's name, even after they left the group
     */
    fun queryMemberName(groupId: String?, pubkey: String?): String? {
        return safeCall {
            val gm = getObject(
                "SELECT ${ConversationRoomRepo.instance.prepareGroupShowName()} FROM ${UserMetadata.TABLE_NAME} AS um " + "LEFT JOIN $tableName AS gmr ON gmr.pubkey = um.pubkey AND gmr.id = '$groupId' " + "WHERE um.pubkey = '$pubkey'",
                arrayOf(DBGroupMember.alias)
            )
            return@safeCall gm?.alias
        }
    }

    /**
     * Gets a group member's name and avatar, even after they left the group
     */
    fun queryMemberNameAndAvatar(groupId: String?, pubkey: String?): GroupMember? {
        return safeCall {
            val gm = getObject(
                "SELECT ${ConversationRoomRepo.instance.prepareGroupShowName()},um.picture AS name_latin FROM ${UserMetadata.TABLE_NAME} AS um " + "LEFT JOIN $tableName AS gmr ON gmr.pubkey = um.pubkey AND gmr.id = '$groupId' " + "WHERE um.pubkey = '$pubkey'",
                arrayOf(DBGroupMember.alias, DBGroupMember.nameLatin)
            )
            return@safeCall gm
        }
    }

    /**
     * Changes a group member's role
     * @param groupId group ID
     * @param pubkey group member's public key
     * @param role group member's new role
     */
    fun updateRole(groupId: String?, pubkey: String?, role: Int, memberVer: Long? = null) {
        enqueueTask {
            val get = get(groupId, pubkey)
            val data = if (get == null) {
                val groupMember = GroupMember()
                groupMember.id = groupId
                groupMember.pubkey = pubkey
                groupMember.role = role
                groupMember.memberVer = memberVer ?: 0
                create(groupMember)
                createSearch(groupMember)
                groupMember
            } else {
                get
            }
            data.id = groupId
            data.pubkey = pubkey
            data.role = role
            DB.getDB().updateObject(
                data,
                arrayOf(DBGroupMember.role),
                tableName,
                DBGroupMember.id.eq(data.id).and(DBGroupMember.pubkey.eq(data.pubkey))
            )
            observer.onRoleChange(groupId)
        }
    }

    /**
     * Updates the group's latest memberVer
     */
    fun updateMemberVer(groupId: String, memberVer: Long) {
        enqueueTask {
            val data = GroupMember()
            data.id = groupId
            data.memberVer = memberVer
            DB.getDB().updateObject(
                data, arrayOf(DBGroupMember.memberVer), tableName, DBGroupMember.id.eq(data.id)
            )
        }
    }

    /**
     * Gets the group's memberVer
     */
    fun queryGroupMemberVer(groupId: String?): Long? {
        return safeCall {
            DB.getDB().getFirstObject(
                DBGroupMember.allBindingFields(),
                tableName,
                DBGroupMember.id.eq(groupId),
                DBGroupMember.memberVer.order(Order.Asc)
            )?.memberVer
        }
    }

    fun queryMembers(groupId: String?): List<GroupMember>? {
        return safeCall {
            DB.getDB().getAllObjects(
                DBGroupMember.allBindingFields(),
                tableName,
                DBGroupMember.id.eq(groupId)
            )
        }
    }

    fun updateAlias(groupId: String, pubkey: String, sortId: Long, alias: String, memberVer: Long) {
        enqueueTask {
            val gm = GroupMember()
            gm.id = groupId
            gm.pubkey = pubkey
            gm.alias = alias
            gm.memberVer = memberVer
            gm.orderIndex = sortId
            DB.getDB().updateObject(
                gm,
                arrayOf(DBGroupMember.alias, DBGroupMember.memberVer, DBGroupMember.orderIndex),
                tableName,
                DBGroupMember.id.eq(gm.id).and(DBGroupMember.pubkey.eq(gm.pubkey))
            )
            createSearch(gm)
            observer.onUpdate(gm)
        }
    }

    fun queryGroupOwner(groupId: String?): GroupMember? {
        return safeCall {
            DB.getDB().getFirstObject(
                DBGroupMember.allBindingFields(),
                tableName,
                DBGroupMember.id.eq(groupId).and(DBGroupMember.role.eq(GroupMemberRole.OWNER.value))
            )
        }
    }

    fun updateAllAdminsToNormal(groupId: String?, h: Handle? = null) =
        demoteToNormal(groupId, GroupMemberRole.ADMIN, h)

    fun updateOwnerToNormal(groupId: String?, h: Handle? = null) =
        demoteToNormal(groupId, GroupMemberRole.OWNER, h)

    private fun demoteToNormal(groupId: String?, from: GroupMemberRole, h: Handle?) {
        val gm = GroupMember()
        gm.id = groupId
        gm.role = GroupMemberRole.NORMAL.value
        withHandle(h) { r ->
            r.updateObject(
                gm,
                arrayOf(DBGroupMember.role),
                tableName,
                DBGroupMember.id.eq(gm.id).and(DBGroupMember.role.eq(from.value))
            )
        }
    }
}
