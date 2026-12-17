package io.mosavi.android.sdk.repo.normal

import io.mosavi.android.sdk.model.dto.ChannelMemberDto
import io.mosavi.android.sdk.model.dto.DBChannelMemberDto
import io.mosavi.android.sdk.model.schema.ChannelMember
import io.mosavi.android.sdk.model.schema.ChannelMemberRole
import io.mosavi.android.sdk.model.schema.DBChannelMember
import io.mosavi.android.sdk.model.schema.UserMetadata
import io.mosavi.android.sdk.repo.DB
import io.mosavi.android.sdk.repo.normal.callback.DBBaseObserver
import io.mosavi.android.sdk.repo.normal.callback.channel.ChannelMemberObserver
import io.mosavi.android.sdk.repo.normal.callback.channel.ChannelMemberOperateCallback

class ChannelMemberRepo(
    override val tableName: String,
    override val observer: DBBaseObserver<ChannelMember, ChannelMemberOperateCallback>
) : BaseRepo<ChannelMember, ChannelMemberOperateCallback>() {

    companion object {
        val instance = ChannelMemberRepo(
            tableName = ChannelMember.TABLE_NAME, observer = ChannelMemberObserver()
        )
    }

    fun createOrUpdate(metadata: ChannelMember) {
        enqueueTask {
            syncCreateOrUpdate(metadata)
        }
    }

    private fun syncCreateOrUpdate(m: ChannelMember) {
        val old = get(m.id, m.pubkey)
        if (old == null) {
            create(m)
            observer.onCreate(m)
        } else {
            update(m)
            observer.onUpdate(m)
        }
    }

    fun batchCreate(members: List<ChannelMember>) {
        enqueueTask {
            members.forEach { syncCreateOrUpdate(it) }
        }
    }

    private fun get(id: String, pubkey: String): ChannelMember? {
        return DB.getDB().getFirstObject(
            DBChannelMember.allFields(),
            tableName,
            DBChannelMember.id.eq(id).and(DBChannelMember.pubkey.eq(pubkey))
        )
    }

    fun query(id: String, pubkey: String): ChannelMember? {
        return safeCall { get(id, pubkey) }
    }

    fun queryIsHiddenChannels(mpk: String, channelIds: List<String>): List<ChannelMember> {
        return safeCall {
            DB.getDB().getAllObjects(
                DBChannelMember.allFields(),
                tableName,
                DBChannelMember.pubkey.eq(mpk)
                    .and(DBChannelMember.id.`in`(channelIds))
                    .and(DBChannelMember.isHidden.eq(true))
            )
        } ?: emptyList()
    }

    fun queryAll(id: String): List<ChannelMember>? {
        return safeCall {
            DB.getDB().getAllObjects(
                DBChannelMember.allFields(), tableName, DBChannelMember.id.eq(id)
            )
        }
    }

    fun queryOwner(id: String): ChannelMember? {
        return safeCall {
            DB.getDB().getFirstObject(
                DBChannelMember.allFields(),
                tableName,
                DBChannelMember.id.eq(id)
                    .and(DBChannelMember.role.eq(ChannelMemberRole.OWNER.value))
            )
        }
    }

    /**
     *  Uses users as the primary table; returns results even for non-members of the channel
     */
    fun queryUserDto(id: String?, pubkey: String?): ChannelMemberDto? {
        if (id.isNullOrEmpty() || pubkey.isNullOrEmpty()) return null
        return safeCall {
            getObject(
                "SELECT um.pubkey,${prepareChannelWithNameAndAlias()} AS name,um.picture,cmr.role,cmr.is_hidden FROM ${UserMetadata.TABLE_NAME} AS um "
                        + "LEFT JOIN $tableName AS cmr ON cmr.pubkey = um.pubkey AND cmr.id = '$id' "
                        + "WHERE um.pubkey = '$pubkey' "
                        + "ORDER BY cmr.role DESC",
                DBChannelMemberDto.allFields()
            )
        }
    }

    /**
     *  Uses members as the primary table; returns results only for channel members
     */
    fun queryMemberDto(id: String?, pubkey: String?): ChannelMemberDto? {
        if (id.isNullOrEmpty() || pubkey.isNullOrEmpty()) return null
        return safeCall {
            getObject(
                "SELECT cmr.pubkey,${prepareChannelWithNameAndAlias()} AS name,um.picture,cmr.role,cmr.is_hidden FROM $tableName AS cmr "
                        + "LEFT JOIN ${UserMetadata.TABLE_NAME} AS um ON um.pubkey = '$pubkey' "
                        + "WHERE cmr.id = '$id' AND cmr.pubkey = '$pubkey' "
                        + "ORDER BY cmr.role DESC",
                DBChannelMemberDto.allFields()
            )
        }
    }

    private fun prepareChannelWithNameAndAlias(): String {
        return "CASE WHEN cmr.alias IS NOT NULL AND cmr.alias != '' THEN cmr.alias ELSE CASE WHEN um.display_name IS NULL OR um.display_name = '' THEN um.name ELSE um.display_name END END"
    }

    private fun create(metadata: ChannelMember) {
        DB.getDB().insertObject(metadata, DBChannelMember.allFields(), tableName)
    }

    private fun update(metadata: ChannelMember) {
        DB.getDB().updateObject(
            metadata,
            DBChannelMember.allFields(),
            tableName,
            DBChannelMember.id.eq(metadata.id).and(DBChannelMember.pubkey.eq(metadata.pubkey))
        )
    }

    fun updateAlias(channelId: String, pubkey: String, alias: String) {
        enqueueTask {
            val m = get(channelId, pubkey)
            if (m != null) {
                m.alias = alias
                update(m)
                observer.onUpdate(m)
            } else {
                syncCreateOrUpdate(ChannelMember().apply {
                    id = channelId
                    this.pubkey = pubkey
                    this.alias = alias
                })
            }
        }
    }

    fun updateHidden(channelId: String, pubkey: String, isHidden: Boolean) {
        enqueueTask {
            val m = get(channelId, pubkey) ?: return@enqueueTask
            m.isHidden = isHidden
            update(m)
            observer.onUpdate(m)
        }
    }

    /**
     * Persists the local role immediately after appointing / revoking admins, without waiting for the WS UPDATE_METADATA echo; ignored if the member isn't stored locally.
     */
    fun updateRole(channelId: String, pubkey: String, role: Int) {
        enqueueTask {
            val m = get(channelId, pubkey) ?: return@enqueueTask
            m.role = role
            update(m)
            observer.onUpdate(m)
        }
    }

    fun delete(id: String, pubkey: String) {
        enqueueTask {
            val m = get(id, pubkey)
            if (m != null) {
                DB.getDB().deleteObjects(
                    tableName,
                    DBChannelMember.id.eq(id).and(DBChannelMember.pubkey.eq(pubkey))
                )
                observer.onDelete(m)
            }
        }
    }

    /**
     * Deletes all members of the channel, including yourself
     * @param me your own pubkey, used to notify that you were removed
     */
    fun deleteAll(id: String, me: String?) {
        enqueueTask {
            DB.getDB().deleteObjects(
                tableName,
                DBChannelMember.id.eq(id)
            )
            if (me.isNullOrEmpty()) return@enqueueTask
            val m = ChannelMember().apply {
                this.id = id
                this.pubkey = me
            }
            observer.onDelete(m)
        }
    }

    /**
     * Queries all channels you are a member of
     */
    fun queryAllIn(me: String): List<ChannelMember>? {
        return safeCall {
            getAllObjects(
                "SELECT * FROM $tableName WHERE pubkey = '$me' GROUP BY id",
                DBChannelMember.allFields()
            )

        }
    }

    fun updateManagers(channelId: String, managers: List<ChannelMember>) {
        enqueueTask {
            if (managers.isEmpty()) return@enqueueTask
            DB.getDB().runTransaction { h ->
                val m = ChannelMember().apply {
                    this.id = channelId
                    this.role = ChannelMemberRole.NORMAL.value
                }
                h.updateObject(
                    m,
                    DBChannelMember.role,
                    tableName,
                    DBChannelMember.id.eq(channelId)
                        .and(DBChannelMember.pubkey.notIn(managers.map { it.pubkey }))
                )
                h.insertOrReplaceObjects(managers, DBChannelMember.allFields(), tableName)
                h.invalidate()
                val owner = managers.firstOrNull { it.role == ChannelMemberRole.OWNER.value }
                if (owner != null) {
                    observer.onUpdate(owner)
                }
                return@runTransaction true
            }
        }
    }

    fun queryGroupOwner(channelId: String): ChannelMember? {
        return safeCall {
            DB.getDB().getFirstObject(
                DBChannelMember.allFields(),
                tableName,
                DBChannelMember.id.eq(channelId)
                    .and(DBChannelMember.role.eq(ChannelMemberRole.OWNER.value))
            )
        }

    }

}