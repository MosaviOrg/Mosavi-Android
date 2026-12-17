package io.mosavi.android.sdk.repo.normal

import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.model.dto.ContactItemDto
import io.mosavi.android.sdk.model.dto.DBContactItemDto
import io.mosavi.android.sdk.model.schema.Contact
import io.mosavi.android.sdk.model.schema.DBUserMetadata
import io.mosavi.android.sdk.model.schema.SearchContact
import io.mosavi.android.sdk.model.schema.UserMetadata
import io.mosavi.android.sdk.nostr.model.MetaDataExternalInfo
import io.mosavi.android.sdk.repo.DB
import io.mosavi.android.sdk.repo.normal.callback.usermetadata.DBUserMetadataObserver
import io.mosavi.android.sdk.repo.normal.callback.usermetadata.UserMetadataOperateCallback
import io.mosavi.android.sdk.repo.search.SearchContactRepo
import com.tencent.wcdb.core.Handle
import kotlinx.coroutines.flow.Flow

class UserMetadataRepo(
    override val tableName: String,
    override val observer: DBUserMetadataObserver,
) : BaseRepo<UserMetadata, UserMetadataOperateCallback>() {

    private val oneDayTimestamp = 60 * 60 * 24

    companion object {
        val instance = UserMetadataRepo(UserMetadata.TABLE_NAME, DBUserMetadataObserver())
    }

    fun updateAliasAndRemark(pubkey: String, info: MetaDataExternalInfo) {
        enqueueTask {
            val u = UserMetadata()
            u.pubkey = pubkey
            u.alias = info.alias
            u.remark = info.remark
            val oldUserMetadata = get(u)
            if (oldUserMetadata != null) {
                if (oldUserMetadata.alias != u.alias || oldUserMetadata.remark != u.remark) {
                    val c = isContact(u.pubkey)
                    DB.getDB().updateObject(
                        u,
                        arrayOf(DBUserMetadata.alias, DBUserMetadata.remark),
                        tableName,
                        DBUserMetadata.pubkey.eq(u.pubkey)
                    )
                    oldUserMetadata.alias = u.alias
                    oldUserMetadata.remark = u.remark
                    if (c != null && needUpdateShowName(c, u.getShowName())) {
                        observer.onContactShowNameChanged(c)
                    }
                    createSearch(oldUserMetadata)
                    observer.onUpdate(oldUserMetadata)
                }
            } else {
                create(u)
                createSearch(u)
            }
        }
    }

    private fun createSearch(oldUserMetadata: UserMetadata) {
        SearchContact().apply {
            id = oldUserMetadata.pubkey
            alias = oldUserMetadata.alias
            name = oldUserMetadata.getRealName()
            SearchContactRepo.instance.updateName(
                oldUserMetadata.pubkey,
                oldUserMetadata.getRealName(),
                oldUserMetadata.alias
            )
        }
    }

    private fun needUpdateShowName(
        c: ContactItemDto,
        showName: String,
    ) = !c.pubkey.isNullOrEmpty() && c.getShowName() != showName

    fun queryByFlow(pubkey: String?): Flow<UserMetadata?> {
        return safeFlowCall {
            query(pubkey)
        }
    }

    private fun query(pubkey: String?): UserMetadata? {
        return DB.getDB().getFirstObject(
            DBUserMetadata.allFields(), tableName, DBUserMetadata.pubkey.eq(pubkey)
        )
    }

    fun safeQuery(pubkey: String?): UserMetadata? {
        return safeCall {
            query(pubkey)
        }
    }

    fun createOrUpdate(u: UserMetadata) {
        enqueueTask {
            val data = get(u)
            if (data != null) {
                u.remark = data.remark
                u.alias = data.alias
                if (data.createdAt < u.createdAt) {
                    update(u)
                }
                if (data.lastFetchAt == 0L || data.lastFetchAt < (u.lastFetchAt - oneDayTimestamp)) {
                    update(u)
                }
            } else {
                create(u)
                observer.onCreate(u)
            }
            // When the name changes (or on first save), updateName refreshes all index rows of every type for this id (contact and group member rows);
            // skip if unchanged, so batch profile fetches at login don't flood the search write queue with full scans of both tables.
            // Enqueued before createOrUpdateContact: on rename the contact row is fixed here first, so the fallback check below skips it without a duplicate write
            if (data == null || data.getRealName() != u.getRealName()) {
                SearchContactRepo.instance.updateName(u.pubkey, u.getRealName(), u.alias)
            }
            // Fallback for contact row existence: updateName can't create a missing row (contact saved before metadata, or legacy gaps)
            val c = isContact(u.pubkey)
            if (!c?.pubkey.isNullOrEmpty()) {
                SearchContactRepo.instance.createOrUpdateContact(u)
            }
            if (c != null && data != null && needUpdateShowName(c, data.getShowName())) {
                observer.onContactShowNameChanged(c)
            }
        }
    }

    private fun get(u: UserMetadata, h: Handle? = null): UserMetadata? {
        val data = DB.getDB().getFirstObject(
            DBUserMetadata.allFields(), tableName, DBUserMetadata.pubkey.eq(u.pubkey)
        )
        return data
    }

    private fun update(u: UserMetadata) {
        u.lastFetchAt = MossSDK.getTimestamp()
        DB.getDB().updateObject(
            u, DBUserMetadata.allFields(), tableName, DBUserMetadata.pubkey.eq(u.pubkey)
        )
        observer.onUpdate(u)
    }

    private fun create(u: UserMetadata) {
        u.lastFetchAt = MossSDK.getTimestamp()
        DB.getDB().insertOrIgnoreObject(u, DBUserMetadata.allFields(), tableName)
    }

    private fun isContact(pubkey: String?): ContactItemDto? {
        val data = getObject(
            "SELECT um.pubkey,um.name,um.display_name,um.picture,c.type,um.alias,c.name_latin FROM ${UserMetadata.TABLE_NAME} AS um " + "JOIN ${Contact.TABLE_NAME} AS c ON c.pubkey = um.pubkey " + "WHERE c.pubkey = '$pubkey'",
            DBContactItemDto.allFields()
        )
        return data
    }

    fun queryNeedRefresh(pubkey: String?): Boolean {
        return safeCall {
            val u = DB.getDB().getFirstObject(
                DBUserMetadata.allFields(), tableName, DBUserMetadata.pubkey.eq(pubkey)
            )
            if (u == null) {
                return@safeCall true
            } else {
                u.lastFetchAt < (MossSDK.getTimestamp() - oneDayTimestamp)
            }
        } == true
    }

    fun queryByPubkeys(pubkeys: List<String?>): List<UserMetadata>? {
        return safeCall {
            DB.getDB().getAllObjects(
                DBUserMetadata.allFields(), tableName, DBUserMetadata.pubkey.`in`(pubkeys)
            )
        }
    }

    /**
     * Deletes invalid UserMetadata
     */
    fun deleteInvalidUserMetadata() {
        enqueueTask {
            DB.getDB().deleteObjects(tableName, DBUserMetadata.createdAt.eq(0))
        }
    }
}