package io.mosavi.android.sdk.repo.normal

import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.model.dto.DBGroupVersionDto
import io.mosavi.android.sdk.model.dto.GroupVersionDto
import io.mosavi.android.sdk.model.schema.DBGroupKey
import io.mosavi.android.sdk.model.schema.GroupKey
import io.mosavi.android.sdk.model.schema.GroupMember
import io.mosavi.android.sdk.model.schema.GroupMetadata
import io.mosavi.android.sdk.repo.DB
import io.mosavi.android.sdk.repo.normal.callback.group.DBGroupKeyObserver
import io.mosavi.android.sdk.repo.normal.callback.group.GroupKeyOperateCallback
import com.tencent.wcdb.winq.Order

class GroupKeyRepo(
    override val tableName: String,
    override val observer: DBGroupKeyObserver,
) : BaseRepo<GroupKey, GroupKeyOperateCallback>() {

    companion object {
        val instance = GroupKeyRepo(GroupKey.TABLE_NAME, DBGroupKeyObserver())
    }

    /**
     * Inserts a genkey and sends a notification
     */
    fun create(gk: GroupKey) {
        enqueueTask {
            val data = get(gk.id, gk.privkey)
            if (data == null) {
                createGk(gk)
            }
        }
    }

    /**
     * Only inserts a genkey
     */
    fun createByNotObserver(gk: GroupKey) {
        enqueueTask {
            val data = get(gk.id, gk.privkey)
            if (data == null) {
                createNotObserver(gk)
            }
        }
    }

    /**
     * Notifies that batch genkey insertion is complete
     */
    fun notifyBatchInsertFinish() {
        enqueueTask {
            observer.onBatchInsertGenkeys()
        }
    }

    private fun createGk(gk: GroupKey) {
        createNotObserver(gk)
        observer.onCreate(gk)
    }

    private fun createNotObserver(gk: GroupKey) {
        DB.getDB().insertObject(gk, DBGroupKey.allBindingFields(), tableName)
    }

    private fun get(id: String?, priKey: String?): GroupKey? {
        return safeCall {
            DB.getDB().getFirstObject(
                DBGroupKey.allBindingFields(),
                tableName,
                DBGroupKey.privkey.eq(priKey).and(DBGroupKey.id.eq(id))
            )
        }
    }

    fun queryNormalKeyByPubKeySync(pubkey: String): GroupKey? {
        return safeCall {
            DB.getDB().getFirstObject(
                DBGroupKey.allBindingFields(), tableName, DBGroupKey.pubkey.eq(pubkey)
            )
        }
    }

    /**
     * Queries the latest genkey of every group you have joined
     * You have joined a group if you are in the group_member table
     */
    fun queryHasMeAllLastGroupNormalKeySync(): List<GroupKey>? {
        return safeCall {
            getAllObjects(
                "SELECT g.* FROM (SELECT ${DBGroupKey.id.name},MAX(${DBGroupKey.genkeyVer.name}) AS ${DBGroupKey.genkeyVer.name} FROM $tableName GROUP BY ${DBGroupKey.id.name}) AS m "
                        + "JOIN $tableName AS g ON g.${DBGroupKey.id.name} = m.${DBGroupKey.id.name} AND g.${DBGroupKey.genkeyVer.name} = m.${DBGroupKey.genkeyVer.name} "
                        + "JOIN ${GroupMember.TABLE_NAME} AS gm ON gm.id = g.${DBGroupKey.id.name} AND gm.pubkey = '${MossSDK.keys?.pubkey}'",
                DBGroupKey.allBindingFields()
            )
        }
    }

    /**
     * Queries the five most recent genkey generations of all your groups
     */
    fun queryHasMeAllGroupRecentFiveGenkeysSync(): List<GroupKey>? {
        return safeCall {
            getAllObjects(
                "SELECT * " +
                        "FROM (SELECT g.*,ROW_NUMBER() OVER (PARTITION BY g.id ORDER BY g.genkey_ver DESC) AS rn FROM $tableName g " +
                        "JOIN ${GroupMember.TABLE_NAME} gm ON gm.id = g.id  AND gm.pubkey = '${MossSDK.keys?.pubkey}' ) t " +
                        "WHERE t.rn <= 5", DBGroupKey.allBindingFields()
            )
        }
    }

    /**
     * Queries a group's latest genkey
     */
    fun queryLastGroupNormalKeySync(id: String?): GroupKey? {
        return safeCall {
            DB.getDB().getFirstObject(
                DBGroupKey.allBindingFields(),
                tableName,
                DBGroupKey.id.eq(id),
                DBGroupKey.genkeyVer.order(Order.Desc),
            )
        }
    }

    /**
     * Queries all genkeys of a group
     */
    fun queryAllGroupNormalKeySync(id: String?): List<GroupKey>? {
        return safeCall {
            DB.getDB().getAllObjects(
                DBGroupKey.allBindingFields(),
                tableName,
                DBGroupKey.id.eq(id),
                DBGroupKey.genkeyVer.order(Order.Desc)
            )
        }
    }

    /**
     * Queries a genkey by gen pubkey
     */
    fun queryKey(pubkey: String?): GroupKey? {
        return safeCall {
            DB.getDB().getFirstObject(
                DBGroupKey.allBindingFields(), tableName, DBGroupKey.pubkey.eq(pubkey)
            )
        }
    }

    fun query30NormalKeySync(groupId: String?): List<GroupKey>? {
        return safeCall {
            DB.getDB().getAllObjects(
                DBGroupKey.allBindingFields(),
                tableName,
                DBGroupKey.id.eq(groupId),
                DBGroupKey.genkeyVer.order(Order.Desc),
                30
            ).distinctBy { it.pubkey }
        }
    }

    fun queryAllGroupId(): List<GroupKey>? {
        return safeCall {
            getAllObjects(
                "SELECT * FROM $tableName GROUP BY id ORDER BY id DESC",
                DBGroupKey.allBindingFields()
            )
        }
    }

    /**
     * Gets a group's genkeyVer
     */
    fun queryGroupGenkeyVer(groupId: String?): Long? {
        return safeCall {
            DB.getDB().getFirstObject(
                DBGroupKey.allBindingFields(),
                tableName,
                DBGroupKey.id.eq(groupId),
                DBGroupKey.genkeyVer.order(Order.Desc)
            )?.genkeyVer
        }
    }

    fun queryAllGroupVersions(): List<GroupVersionDto>? {
        return safeCall {
            getAllObjects(
                "SELECT gk.id,gk.genkey_ver,gmt.metadata_ver,gm.member_ver FROM (SELECT id,MAX(genkey_ver) AS genkey_ver FROM $tableName GROUP BY id) AS gk " +
                        "LEFT JOIN ${GroupMetadata.TABLE_NAME} AS gmt ON gmt.id = gk.id " +
                        "LEFT JOIN (SELECT id, MIN(member_ver) AS member_ver FROM ${GroupMember.TABLE_NAME} GROUP BY id) AS gm ON gm.id=gk.id ",
                DBGroupVersionDto.allBindingFields()
            )
        }
    }
}