package io.mosavi.android.sdk.repo.normal

import io.mosavi.android.sdk.model.schema.DBSearchContact
import io.mosavi.android.sdk.model.schema.DBServerMetadata
import io.mosavi.android.sdk.model.schema.SearchContact
import io.mosavi.android.sdk.model.schema.ServerMetadata
import io.mosavi.android.sdk.nostr.model.ConversationRoomType
import io.mosavi.android.sdk.repo.DB
import io.mosavi.android.sdk.repo.normal.callback.team.DBServerMetadataObserver
import io.mosavi.android.sdk.repo.normal.callback.team.ServerMetadataOperateCallback
import kotlinx.coroutines.flow.Flow

class ServerMetadataRepo(
    override val tableName: String,
    override val observer: DBServerMetadataObserver,
) : BaseRepo<ServerMetadata, ServerMetadataOperateCallback>() {

    companion object {
        val instance = ServerMetadataRepo(ServerMetadata.TABLE_NAME, DBServerMetadataObserver())
    }

    fun createOrUpdate(metadata: ServerMetadata) {
        enqueueTask {
            val data = get(metadata.id, metadata.lang)
            if (data == null) {
                create(metadata)
            } else {
                metadata.nameLatin = data.nameLatin
                update(metadata)
            }
        }
    }

    private fun update(metadata: ServerMetadata) {
        DB.getDB().updateObject(
            metadata,
            DBServerMetadata.allBindingFields(),
            tableName,
            DBServerMetadata.id.eq(metadata.id).and(DBServerMetadata.lang.eq(metadata.lang))
        )
        observer.onUpdate(metadata)
    }

    private fun create(metadata: ServerMetadata) {
        DB.getDB().insertObject(metadata, DBServerMetadata.allBindingFields(), tableName)
        observer.onCreate(metadata)
    }

    private fun get(id: String?, lang: String?): ServerMetadata? {
        val data = DB.getDB().getFirstObject(
            DBServerMetadata.allFields(),
            tableName,
            DBServerMetadata.id.eq(id).and(DBServerMetadata.lang.eq(lang))
        )
        return data
    }

    fun queryByType(type: String?, lang: String?): ServerMetadata? {
        return safeCall {
            DB.getDB().getFirstObject(
                DBServerMetadata.allFields(),
                tableName,
                DBServerMetadata.type.eq(type).and(DBServerMetadata.lang.eq(lang))
            )
        }
    }

    fun queryByID(id: String?, lang: String?): ServerMetadata? {
        return safeCall {
            DB.getDB().getFirstObject(
                DBServerMetadata.allFields(),
                tableName,
                DBServerMetadata.id.eq(id).and(DBServerMetadata.lang.eq(lang))
            )
        }
    }

    fun searchByType(type: String?, lang: String?): Flow<List<SearchContact>?> {
        return safeFlowCall {
            getAllObjects(
                "SELECT sm.id,sm.name,'' AS alias,'' AS group_alias,${null} AS group_id,sm.type as type FROM $tableName AS sm " + "WHERE sm.lang = '$lang' AND sm.type = $type",
                DBSearchContact.allBindingFields()
            )
        }
    }

    fun queryTeamAllSync(lang: String): List<ServerMetadata>? {
        return safeCall {
            DB.getDB().getAllObjects(
                DBServerMetadata.allFields(),
                tableName,
                DBServerMetadata.lang.eq(lang)
                    .and(DBServerMetadata.type.eq(ConversationRoomType.TEAM.value.toString()))
            )
        }
    }

    fun updateAllNameLatin(data: List<Map<String, String>>) {
        enqueueTask {
            val cs = mutableListOf<ServerMetadata>()
            data.forEach {
                val c = ServerMetadata()
                it.entries.forEach { kv ->
                    c.id = kv.key
                    c.nameLatin = kv.value
                }
                cs.add(c)
            }
            executeTransition { handle ->
                cs.forEach { i ->
                    handle.updateObject(
                        i, DBServerMetadata.nameLatin, tableName, DBServerMetadata.id.eq(i.id)
                    )
                }
                return@executeTransition true
            }
        }
    }

}