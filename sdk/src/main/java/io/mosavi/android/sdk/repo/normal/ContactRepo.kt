package io.mosavi.android.sdk.repo.normal

import io.mosavi.android.sdk.model.DBException
import io.mosavi.android.sdk.model.dto.ContactItemDto
import io.mosavi.android.sdk.model.dto.DBContactItemDto
import io.mosavi.android.sdk.model.schema.Contact
import io.mosavi.android.sdk.model.schema.ContactRelationship
import io.mosavi.android.sdk.model.schema.DBContact
import io.mosavi.android.sdk.model.schema.SearchContact
import io.mosavi.android.sdk.model.schema.UserMetadata
import io.mosavi.android.sdk.repo.DB
import io.mosavi.android.sdk.repo.normal.callback.contact.ContactOperateCallback
import io.mosavi.android.sdk.repo.normal.callback.contact.DBContactObserver
import io.mosavi.android.sdk.repo.search.SearchContactRepo
import com.tencent.wcdb.winq.Order
import kotlinx.coroutines.flow.Flow

class ContactRepo(
    override val tableName: String,
    override val observer: DBContactObserver,
) : BaseRepo<Contact, ContactOperateCallback>() {

    companion object {
        val instance = ContactRepo(Contact.TABLE_NAME, DBContactObserver())
    }

    fun createOrUpdate(c: Contact) {
        enqueueTask {
            val data = get(c.pubkey)
            if (data != null) {
                if (c.nameLatin == null) c.nameLatin = data.nameLatin
                update(c)
            } else {
                create(c)
                UserMetadataRepo.instance.safeQuery(c.pubkey)?.let { u ->
                    SearchContactRepo.instance.createOrUpdateContact(u)
                }
            }
        }
    }

    private fun get(pubkey: String?): Contact? {
        val data = DB.getDB().getFirstObject(
            DBContact.allFields(), tableName, DBContact.pubkey.eq(pubkey)
        )
        return data
    }

    fun safeQuery(pubkey: String?): Contact? {
        return safeCall { get(pubkey) }
    }

    private fun create(contact: Contact) {
        DB.getDB().insertObject(contact, DBContact.allBindingFields(), tableName)
        observer.onCreate(contact)
    }

    private fun update(contact: Contact) {
        DB.getDB().updateObject(
            contact, DBContact.allBindingFields(), tableName, DBContact.pubkey.eq(contact.pubkey)
        )
        observer.onUpdate(contact)
    }

    fun delete(pubkey: String?) {
        enqueueTask {
            DB.getDB().deleteObjects(tableName, DBContact.pubkey.eq(pubkey))
            val c = Contact()
            c.pubkey = pubkey
            observer.onDelete(c)
            SearchContactRepo.instance.delete(SearchContact.TYPE_CONTACT, pubkey)
        }
    }

    fun queryAll(): Flow<List<ContactItemDto>> {
        return safeFlowCall {
            queryAllSync() ?: emptyList()
        }
    }

    fun queryAllSync(): List<ContactItemDto>? {
        return safeCall {
            getAllObjects(
                "SELECT c.pubkey,um.name,um.display_name,um.picture,c.type,um.alias,c.name_latin FROM  ${Contact.TABLE_NAME} AS c "
                        + "LEFT JOIN ${UserMetadata.TABLE_NAME} AS um ON c.pubkey = um.pubkey "
                        + "JOIN ${ContactRelationship.TABLE_NAME} AS cr ON cr.target_key = c.pubkey AND cr.blocked = ${false} AND cr.deleted = ${false} "
                        + "GROUP BY c.pubkey "
                        + "ORDER BY c.name_latin",
                DBContactItemDto.allFields()
            )
        }
    }

    fun queryAllBySearch(): Flow<List<ContactItemDto>> {
        return safeFlowCall {
            getAllObjects(
                "SELECT c.pubkey,um.name,um.display_name,um.picture,c.type,um.alias,c.name_latin FROM  ${Contact.TABLE_NAME} AS c "
                        + "LEFT JOIN ${UserMetadata.TABLE_NAME} AS um ON c.pubkey = um.pubkey "
                        + "GROUP BY c.pubkey "
                        + "ORDER BY c.name_latin",
                DBContactItemDto.allFields()
            )
        }
    }

    fun queryAsync(pubkey: String?): Flow<ContactItemDto> {
        return safeFlowCall {
            query(pubkey) ?: throw DBException(false, -1, "Contact not found")
        }
    }

    fun querySync(pubkey: String?): ContactItemDto? {
        return safeCall {
            query(pubkey)
        }
    }

    private fun query(pubkey: String?): ContactItemDto? {
        return getObject(
            "SELECT c.pubkey,um.name,um.display_name,um.picture,c.type,um.alias,c.name_latin FROM ${Contact.TABLE_NAME} AS c "
                    + "LEFT JOIN ${UserMetadata.TABLE_NAME} AS um ON c.pubkey = um.pubkey "
                    + "WHERE c.pubkey = '$pubkey' "
                    + "ORDER BY c.name_latin",
            DBContactItemDto.allFields()
        )
    }

    fun updateAllNameLatin(data: List<Map<String, String>>, cb: () -> Unit) {
        val cs = mutableListOf<Contact>()
        data.forEach {
            val c = Contact()
            it.entries.forEach { kv ->
                c.pubkey = kv.key
                c.nameLatin = kv.value
            }
            cs.add(c)
        }
        enqueueTask {
            cs.forEach {
                DB.getDB().updateObject(
                    it, DBContact.nameLatin, tableName, DBContact.pubkey.eq(it.pubkey)
                )
            }
            cb.invoke()
        }
    }

    fun queryAll(page: Long, limit: Long): List<Contact>? {
        return safeCall {
            DB.getDB().getAllObjects(
                DBContact.allFields(), tableName,
                DBContact.pubkey.order(Order.Asc),
                limit,
                (page - 1) * limit,
            )
        }
    }

    fun querySyncAll(): List<Contact>? {
        return safeCall {
            DB.getDB().getAllObjects(
                DBContact.allFields(), tableName,
                DBContact.pubkey.order(Order.Asc),
            )
        }
    }

    /**
     * Returns basic user info even if the contact was deleted
     */
    fun getUserMetadataWithContact(pubkey: String?): ContactItemDto? {
        return safeCall {
            getObject(
                "SELECT um.pubkey,um.name,um.display_name,um.picture,c.type,um.alias,c.name_latin FROM ${UserMetadata.TABLE_NAME} AS um "
                        + "LEFT JOIN ${Contact.TABLE_NAME} AS c ON c.pubkey = um.pubkey "
                        + "WHERE um.pubkey = '$pubkey' ",
                DBContactItemDto.allFields()
            )
        }
    }
}