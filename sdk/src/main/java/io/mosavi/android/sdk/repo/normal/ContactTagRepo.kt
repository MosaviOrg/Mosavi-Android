package io.mosavi.android.sdk.repo.normal

import io.mosavi.android.sdk.model.schema.ContactTag
import io.mosavi.android.sdk.model.schema.DBContactTag
import io.mosavi.android.sdk.nostr.model.MetaDataExternalInfo
import io.mosavi.android.sdk.repo.DB
import io.mosavi.android.sdk.repo.normal.callback.contacttag.ContactTagOperateCallback
import io.mosavi.android.sdk.repo.normal.callback.contacttag.DBContactTagObserver
import kotlinx.coroutines.flow.Flow

class ContactTagRepo(
    override val tableName: String = ContactTag.TABLE_NAME,
    override val observer: DBContactTagObserver = DBContactTagObserver(),
) : BaseRepo<ContactTag, ContactTagOperateCallback>() {

    companion object {
        val instance = ContactTagRepo()
    }

    fun queryTags(pubkey: String): Flow<List<String>> {
        return safeFlowCall {
            query(pubkey)
        }
    }

    fun queryTagsSync(pubkey: String): List<String>? {
        return safeCall {
            query(pubkey)
        }
    }

    private fun query(pubkey: String): List<String> {
        val data = DB.getDB().getAllObjects(
            arrayOf(DBContactTag.tag), tableName, DBContactTag.pubkey.eq(pubkey)
        )
        val list: MutableList<String> = mutableListOf()
        data.forEach {
            it.tag?.let { it1 -> list.add(it1) }
        }
        return list.toList()
    }

    fun updateTags(pubkey: String, info: MetaDataExternalInfo) {
        enqueueTask {
            DB.getDB().deleteObjects(tableName, DBContactTag.pubkey.eq(pubkey))
        }
        enqueueTask {
            val contactTagList: MutableList<ContactTag> = mutableListOf()
            info.tags.forEach {
                val data = ContactTag()
                data.pubkey = pubkey
                data.tag = it
                contactTagList.add(data)
            }
            DB.getDB().insertObjects(contactTagList, DBContactTag.allFields(), tableName)
            observer.onUpdateAllTags(pubkey, info.tags)
        }
    }

    fun deleteTags(pubkey: String?) {
        enqueueTask {
            DB.getDB().deleteObjects(tableName, DBContactTag.pubkey.eq(pubkey))
        }
    }

}