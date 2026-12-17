package io.mosavi.android.sdk.repo.search

import io.mosavi.android.sdk.model.dto.ContactItemDto
import io.mosavi.android.sdk.model.dto.DBContactItemDto
import io.mosavi.android.sdk.model.dto.DBGroupContactItemDto
import io.mosavi.android.sdk.model.dto.DBGroupMemberDto
import io.mosavi.android.sdk.model.dto.GroupContactItemDto
import io.mosavi.android.sdk.model.dto.GroupMemberDto
import io.mosavi.android.sdk.model.schema.ChannelMetadata
import io.mosavi.android.sdk.model.schema.Contact
import io.mosavi.android.sdk.model.schema.ContactRelationship
import io.mosavi.android.sdk.model.schema.DBChannelMetadata
import io.mosavi.android.sdk.model.schema.DBSearchContact
import io.mosavi.android.sdk.model.schema.DBSearchPyContact
import io.mosavi.android.sdk.model.schema.GroupMember
import io.mosavi.android.sdk.model.schema.GroupMetadata
import io.mosavi.android.sdk.model.schema.SearchContact
import io.mosavi.android.sdk.model.schema.SearchPyContact
import io.mosavi.android.sdk.model.schema.UserMetadata
import io.mosavi.android.sdk.nostr.model.ConversationRoomType
import io.mosavi.android.sdk.nostr.model.FriendType
import io.mosavi.android.sdk.repo.DB
import io.mosavi.android.sdk.repo.normal.ContactRepo
import io.mosavi.android.sdk.repo.normal.ConversationRoomRepo
import io.mosavi.android.sdk.repo.normal.ServerMetadataRepo
import io.mosavi.android.sdk.repo.normal.UserMetadataRepo
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.Language
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

private const val HIGHLIGHT_FONT_TAG = "<font"

class SearchContactRepo : BaseRepo() {

    private val tableName = SearchContact.TABLE_NAME

    companion object {
        val instance = SearchContactRepo()
    }

    /**
     * Kept for compatibility with legacy logic; should not be called anymore
     */
    fun createByBatch(cs: List<SearchContact>) {
        enqueueTask {
            DB.getDBSearch().insertObjects(
                cs, DBSearchContact.allBindingFields(), tableName
            )
            DB.getDBSearch().insertObjects(
                cs, DBSearchContact.allBindingFields(), SearchPyContact.TABLE_NAME
            )
        }
    }

    /**
     * Builds and writes the contact (TYPE_CONTACT) index row from UserMetadata.
     * Both write points, ContactRepo and UserMetadataRepo, must go through here
     * so the index content doesn't depend on the arrival order of Contact and UserMetadata.
     */
    fun createOrUpdateContact(u: UserMetadata) = createOrUpdate(contactRow(u))

    private fun contactRow(u: UserMetadata) = SearchContact().apply {
        id = u.pubkey
        alias = u.alias
        name = u.getRealName()
        type = SearchContact.TYPE_CONTACT
    }

    fun createOrUpdate(c: SearchContact) {
        enqueueTask { upsert(c) }
    }

    /** Must be called on the search write queue thread. */
    private fun upsert(c: SearchContact) {
        val data = get(c.id, c.type, c.groupId)
        if (data != null) {
            // Skip if the content is unchanged
            if (data.name != c.name || data.alias != c.alias || data.groupAlias != c.groupAlias) {
                update(c)
            }
        } else {
            create(c)
        }
    }

    /**
     * Batch write of group member indexes: during login sync, creates/updates indexes for a group's members at once, replacing per-item createOrUpdate.
     *
     * FTS5 virtual tables have no unique constraint, so insertOrReplace can't dedupe; existing indexes are batch-queried by group_id and diffed in memory,
     * new rows are batch-inserted into both tables and changed ones updated individually. On first login the index is empty, so everything is batch-inserted.
     */
    fun createOrUpdateGroupMemberBatch(members: List<SearchContact>) {
        if (members.isEmpty()) return
        enqueueTask {
            val existing = HashMap<String, SearchContact>()
            members.groupBy { it.groupId }.forEach { (groupId, ms) ->
                val ids = ms.mapNotNull { it.id }
                if (groupId != null && ids.isNotEmpty()) {
                    DB.getDBSearch().getAllObjects(
                        DBSearchContact.allBindingFields(), tableName,
                        DBSearchContact.type.eq(SearchContact.TYPE_GROUP_MEMBER)
                            .and(DBSearchContact.groupId.eq(groupId))
                            .and(DBSearchContact.id.`in`(ids))
                    ).forEach { existing["${it.id}|${it.groupId}"] = it }
                }
            }
            val toCreate = ArrayList<SearchContact>()
            members.forEach { c ->
                val old = existing["${c.id}|${c.groupId}"]
                if (old == null) {
                    toCreate.add(c)
                } else if (old.name != c.name || old.alias != c.alias || old.groupAlias != c.groupAlias) {
                    update(c)
                }
            }
            if (toCreate.isNotEmpty()) {
                DB.getDBSearch().insertObjects(
                    toCreate, DBSearchContact.allBindingFields(), tableName
                )
                DB.getDBSearch().insertObjects(
                    toCreate, DBSearchContact.allBindingFields(), SearchPyContact.TABLE_NAME
                )
            }
        }
    }

    fun updateName(id: String?, realName: String, alias: String?) {
        enqueueTask {
            if (id.isNullOrEmpty()) {
                return@enqueueTask
            }
            val c = SearchContact()
            c.name = realName
            c.id = id
            c.alias = alias
            DB.getDBSearch().updateObject(
                c,
                arrayOf(DBSearchContact.name, DBSearchContact.alias),
                tableName,
                DBSearchContact.id.eq(c.id)
            )
            DB.getDBSearch().updateObject(
                c,
                arrayOf(DBSearchContact.name, DBSearchContact.alias),
                SearchPyContact.TABLE_NAME,
                DBSearchContact.id.eq(c.id)
            )
        }
    }

    private fun update(c: SearchContact) {
        if (c.groupId != null) {
            DB.getDBSearch().updateObject(
                c,
                DBSearchContact.allBindingFields(),
                tableName,
                DBSearchContact.id.eq(c.id)
                    .and(DBSearchContact.groupId.eq(c.groupId))
                    .and(DBSearchContact.type.eq(c.type))
            )
            DB.getDBSearch().updateObject(
                c,
                DBSearchContact.allBindingFields(),
                SearchPyContact.TABLE_NAME,
                DBSearchContact.id.eq(c.id)
                    .and(DBSearchContact.groupId.eq(c.groupId))
                    .and(DBSearchContact.type.eq(c.type))
            )
        } else {
            DB.getDBSearch().updateObject(
                c,
                DBSearchContact.allBindingFields(),
                tableName,
                DBSearchContact.id.eq(c.id).and(DBSearchContact.type.eq(c.type))
            )
            DB.getDBSearch().updateObject(
                c,
                DBSearchContact.allBindingFields(),
                SearchPyContact.TABLE_NAME,
                DBSearchContact.id.eq(c.id).and(DBSearchContact.type.eq(c.type))
            )
        }
    }

    private fun create(c: SearchContact) {
        DB.getDBSearch().insertOrIgnoreObject(c, DBSearchContact.allBindingFields(), tableName)
        DB.getDBSearch().insertOrIgnoreObject(
            c, DBSearchContact.allBindingFields(), SearchPyContact.TABLE_NAME
        )
    }

    private fun get(pubkey: String?, type: Int, groupId: String? = null): SearchContact? {
        val data = if (groupId != null) {
            DB.getDBSearch().getFirstObject(
                DBSearchContact.allBindingFields(), tableName, DBSearchContact.id.eq(pubkey)
                    .and(DBSearchContact.type.eq(type))
                    .and(DBSearchContact.groupId.eq(groupId))
            )
        } else {
            DB.getDBSearch().getFirstObject(
                DBSearchContact.allBindingFields(),
                tableName,
                DBSearchContact.id.eq(pubkey).and(DBSearchContact.type.eq(type))
            )
        }
        return data
    }

    fun search(
        content: String,
        isBlock: Boolean,
        limit: Long?,
        isContainsTeam: Boolean = false
    ): List<ContactItemDto>? {
        return safeCall {
            val scs = getSearchAllObjects(
                "SELECT * FROM ${SearchContact.TABLE_NAME} WHERE group_id IS NULL AND ${SearchContact.TABLE_NAME} MATCH '${
                    ftsMatchLiteral(
                        content
                    )
                }' ORDER BY bm25(${SearchContact.TABLE_NAME})",
                DBSearchContact.allBindingFields()
            )
            val scsPy = getSearchAllObjects(
                "SELECT id,snippet(${SearchPyContact.TABLE_NAME}, 1, '<font color=\"#D54941\">', '</font>', '...', 16) AS name,snippet(${SearchPyContact.TABLE_NAME}, 2, '<font color=\"#D54941\">', '</font>', '...', 16) AS alias,snippet(${SearchPyContact.TABLE_NAME}, 3, '<font color=\"#D54941\">', '</font>', '...', 16) AS group_alias,group_id,type FROM ${SearchPyContact.TABLE_NAME} WHERE group_id IS NULL AND ${SearchPyContact.TABLE_NAME} MATCH '${
                    ftsMatchLiteral(
                        content
                    )
                }' ORDER BY bm25(${SearchPyContact.TABLE_NAME})",
                DBSearchPyContact.allBindingFields()
            )
            val map = scs.associateBy { it.id }.toMutableMap()
            val ids = scs.map { "'${it.id}'" }.toMutableList()

            val mapPy = scsPy.associateBy { it.id }.toMutableMap()
            val idsPy = scsPy.map { "'${it.id}'" }.toMutableList()
            ids.addAll(idsPy)
            if (ids.isNotEmpty()) {
                val uniIds = ids.toSet().joinToString(
                    ","
                )
                val limitSql = if (limit != null) "LIMIT $limit" else ""
                val blockSql =
                    if (isBlock) "JOIN ${ContactRelationship.TABLE_NAME} AS cr ON cr.target_key = um.pubkey AND cr.blocked = ${true} " else ""
                val res = getNormalAllObjects(
                    "SELECT um.pubkey,um.name,um.display_name,um.picture,c.type,um.alias,c.name_latin FROM ${UserMetadata.TABLE_NAME} AS um " + "LEFT JOIN ${Contact.TABLE_NAME} AS c ON c.pubkey = um.pubkey " + blockSql
                            + "WHERE um.pubkey IN (${uniIds}) "
                            + "GROUP BY um.pubkey " + limitSql, DBContactItemDto.allFields()
                ).toMutableList()
                var nameColor = "#14D282"
                if (isContainsTeam) {
                    val findScs = scs.find { it.type == SearchContact.TYPE_TEAM }
                    val findScsPy = scsPy.find { it.type == SearchContact.TYPE_TEAM }
                    if (findScs != null || findScsPy != null) {
                        findScs?.let { find ->
                            val index = res.indexOfFirst { it.pubkey == find.id }
                            val serverMetadata = ServerMetadataRepo.instance.queryByID(
                                find.id,
                                Language.getExportLanguage()
                            )
                            nameColor = serverMetadata?.nameColor ?: "#14D282"
                            if (index >= 0 && index < res.size)
                                res[index] = ContactItemDto().apply {
                                    this.pubkey = serverMetadata?.id
                                    this.name = serverMetadata?.name
                                    this.picture = serverMetadata?.avatarUrl
                                    this.alias = ""
                                    this.type = ConversationRoomType.TEAM.value.toString()
                                    this.nameLatin = serverMetadata?.nameLatin
                                }
                            else
                                res.add(0, ContactItemDto().apply {
                                    this.pubkey = serverMetadata?.id
                                    this.name = serverMetadata?.name
                                    this.picture = serverMetadata?.avatarUrl
                                    this.alias = ""
                                    this.type = ConversationRoomType.TEAM.value.toString()
                                    this.nameLatin = serverMetadata?.nameLatin
                                })
                        }
                        findScsPy?.let { find ->
                            val index = res.indexOfFirst { it.pubkey == find.id }
                            val serverMetadata = ServerMetadataRepo.instance.queryByID(
                                find.id,
                                Language.getExportLanguage()
                            )
                            nameColor = serverMetadata?.nameColor ?: "#14D282"
                            if (index >= 0 && index < res.size)
                                res[index] = ContactItemDto().apply {
                                    this.pubkey = serverMetadata?.id
                                    this.name = serverMetadata?.name
                                    this.picture = serverMetadata?.avatarUrl
                                    this.alias = ""
                                    this.type = ConversationRoomType.TEAM.value.toString()
                                    this.nameLatin = serverMetadata?.nameLatin
                                }
                            else
                                res.add(0, ContactItemDto().apply {
                                    this.pubkey = serverMetadata?.id
                                    this.name = serverMetadata?.name
                                    this.picture = serverMetadata?.avatarUrl
                                    this.alias = ""
                                    this.type = ConversationRoomType.TEAM.value.toString()
                                    this.nameLatin = serverMetadata?.nameLatin
                                })
                        }
                    }
                }
                val cs = getKeywords(content)
                res.forEach {
                    val v = map[it.pubkey]
                    if (v != null) {
                        it.name = getKeywordContextWithShader(v.name, cs)
                        it.alias = getKeywordContextWithShader(v.alias, cs)
                    }
                    val vPy = mapPy[it.pubkey]
                    if (vPy != null) {
                        it.name = vPy.name
                        it.alias = vPy.alias
                    }
                    if (isContainsTeam) {
                        try {
                            if (it.type == ConversationRoomType.TEAM.value.toString()) {
                                it.name = addColorToText(it.name ?: "", nameColor)
                            }
                        } catch (e: Exception) {
                            L.e(e)
                        }
                    }
                }
                res.sortedBy { mapPy.keys.indexOf(it.pubkey) }
            } else {
                return@safeCall null
            }
        }
    }

    private fun addColorToText(input: String, colorCode: String): String {
        // Match the preceding text first
        val regexBefore = Regex("([\\w\\u4e00-\\u9fa5]+)(?=<font color=\"#D54941\">)")
        val regexAfter = Regex("(?<=</font>)([\\w\\u4e00-\\u9fa5]+)")
        var result = input
        // Handle the text before <font color="#D54941">
        result = regexBefore.replace(result) { matchResult ->
            // Color each matched character
            "<font color=\"$colorCode\">${matchResult.value}</font>"
        }
        // Handle the text after <font color="#D54941">
        result = regexAfter.replace(result) { matchResult ->
            // Color each matched character
            "<font color=\"$colorCode\">${matchResult.value}</font>"
        }
        return result
    }

    fun searchGroup(
        currentUserId: String,
        groupId: String?,
        content: String,
        limit: Long?
    ): List<GroupContactItemDto>? {
        val searchCondition = if (groupId != null) " = '$groupId'" else "IS NOT NULL"
        return safeCall {
            runBlocking {
                val task1 = CompletableDeferred<List<SearchContact>>()
                val task2 = CompletableDeferred<List<SearchPyContact>>()
                launch {
                    val list = getSearchAllObjects(
                        "SELECT * FROM ${SearchContact.TABLE_NAME} WHERE (type = ${SearchContact.TYPE_GROUP} OR type = ${SearchContact.TYPE_GROUP_MEMBER}) AND group_id $searchCondition AND NOT ((group_alias IS NULL OR group_alias = '') AND id == '$currentUserId') AND ${SearchContact.TABLE_NAME} MATCH '${
                            ftsMatchLiteral(
                                content
                            )
                        }' ORDER BY bm25(${SearchContact.TABLE_NAME})",
                        DBSearchContact.allBindingFields()
                    )
                    task1.complete(list)
                }
                launch {
                    val list = getSearchAllObjects(
                        "SELECT id,snippet(${SearchPyContact.TABLE_NAME}, 1, '<font color=\"#D54941\">', '</font>', '...', 16) AS name,snippet(${SearchPyContact.TABLE_NAME}, 2, '<font color=\"#D54941\">', '</font>', '...', 16) AS alias,snippet(${SearchPyContact.TABLE_NAME}, 3, '<font color=\"#D54941\">', '</font>', '...', 16) AS group_alias,group_id,type FROM ${SearchPyContact.TABLE_NAME} WHERE (type = ${SearchContact.TYPE_GROUP} OR type = ${SearchContact.TYPE_GROUP_MEMBER}) AND group_id $searchCondition AND NOT ((group_alias IS NULL OR group_alias = '') AND id == '$currentUserId') AND ${SearchPyContact.TABLE_NAME} MATCH '${
                            ftsMatchLiteral(
                                content
                            )
                        }' ORDER BY bm25(${SearchPyContact.TABLE_NAME})",
                        DBSearchPyContact.allBindingFields()
                    )
                    task2.complete(list)
                }
                // Wait for both queries to finish
                val scs = task1.await()
                val scsPy = task2.await()
                val map =
                    if (groupId != null) scs.filter { it.type == SearchContact.TYPE_GROUP_MEMBER }
                        .associateBy { it.id }
                        .toMutableMap() else scs.associateBy { it.groupId }.toMutableMap()
                val ids =
                    if (groupId != null) scs.filter { it.type == SearchContact.TYPE_GROUP_MEMBER }
                        .mapNotNull { it.id }
                        .toMutableList() else scs.mapNotNull { it.groupId }.toMutableList()

                val mapPy = scsPy.associateBy { it.groupId }.toMutableMap()
                val idsPy = scsPy.mapNotNull { it.groupId }.toMutableList()
                ids.addAll(idsPy)
                if (ids.isNotEmpty()) {
                    val tempTableName = "temp_uni_ids"
                    val groupSQL =
                        if (groupId != null) "WHERE um.pubkey IS NOT NULL GROUP BY um.pubkey " else "WHERE gmd.id IS NOT NULL GROUP BY gmd.id "
                    val limitSql = if (limit != null) "LIMIT $limit" else ""
                    var res = listOf<GroupContactItemDto>()
                    DB.getDB().runTransaction { h ->
                        h.execute("CREATE TEMP TABLE IF NOT EXISTS $tempTableName (id TEXT)")
                        h.execute("DELETE FROM $tempTableName")
                        ids.forEach {
                            h.execute("INSERT INTO $tempTableName (id) VALUES ('$it')")
                        }
                        // TEMP tables are private to each connection, so the join must use the same handle as table creation/insertion
                        val st = h.getOrCreatePreparedStatement(
                            "SELECT gm.alias AS group_alias,CASE WHEN gmd.id IS NULL THEN um.pubkey ELSE gmd.id END AS pubkey,CASE WHEN gmd.remark != '' THEN gmd.remark ELSE gmd.name END AS name,um.name AS display_name,CASE WHEN gmd.id IS NULL THEN um.picture ELSE gmd.picture END AS picture,c.type,um.alias,c.name_latin FROM $tempTableName AS tm "
                                    + "LEFT JOIN ${Contact.TABLE_NAME} AS c ON c.pubkey = tm.id "
                                    + "LEFT JOIN ${UserMetadata.TABLE_NAME} AS um ON um.pubkey = c.pubkey AND um.pubkey = tm.id "
                                    + "LEFT JOIN ${GroupMember.TABLE_NAME} AS gm ON gm.pubkey = um.pubkey "
                                    + "LEFT JOIN ${GroupMetadata.TABLE_NAME} AS gmd ON gmd.id = tm.id "
                                    + groupSQL + limitSql
                        )
                        res = st.getAllObjects(DBGroupContactItemDto.allFields())
                        st.finalizeStatement()
                        h.close()
                        return@runTransaction true
                    }
                    val cs = getKeywords(content)
                    res.forEach {
                        val v = map[it.pubkey]
                        if (v != null) {
                            if (it.name.isNullOrEmpty()) {
                                it.name = v.name
                            }
                            it.name = getKeywordContextWithShader(it.name, cs)
                            if (v.type == SearchContact.TYPE_GROUP_MEMBER) {
                                it.displayName = getKeywordContextWithShader(v.name, cs)
                                val a = getKeywordContextWithShader(v.alias, cs)
                                if (a == v.alias) {
                                    it.alias = ""
                                } else {
                                    it.alias = a
                                }
                                val ga = getKeywordContextWithShader(v.groupAlias, cs)
                                if (ga == v.groupAlias) {
                                    it.groupAlias = ""
                                } else {
                                    it.groupAlias = ga
                                }
                            } else {
                                it.displayName = ""
                                it.alias = ""
                                it.groupAlias = ""
                            }
                        }
                        val vPy = mapPy[it.pubkey]
                        if (vPy != null) {
                            if (it.name.isNullOrEmpty()) {
                                it.name = vPy.name
                            }
                            if (vPy.type == SearchContact.TYPE_GROUP_MEMBER) {
                                it.displayName = if (isHtml(vPy.name)) vPy.name else ""
                                it.alias = if (isHtml(vPy.alias)) vPy.alias else ""
                                it.groupAlias = if (isHtml(vPy.groupAlias)) vPy.groupAlias else ""
                            } else {
                                it.name = vPy.name
                                it.displayName = ""
                                it.alias = ""
                                it.groupAlias = ""
                            }
                        }
                        it.type = FriendType.GROUP.value
                    }
                    res.sortedBy { mapPy.keys.indexOf(it.pubkey) }
                } else {
                    return@runBlocking null
                }
            }
        }
    }

    fun searchGroupFilterInvalid(
        currentUserId: String,
        groupId: String?,
        content: String,
        limit: Long?
    ): List<GroupContactItemDto>? {
        val searchCondition = if (groupId != null) " = '$groupId'" else "IS NOT NULL"
        return safeCall {
            runBlocking {
                val task1 = CompletableDeferred<List<SearchContact>>()
                val task2 = CompletableDeferred<List<SearchPyContact>>()
                launch {
                    val list = getSearchAllObjects(
                        "SELECT * FROM ${SearchContact.TABLE_NAME} WHERE (type = ${SearchContact.TYPE_GROUP} OR type = ${SearchContact.TYPE_GROUP_MEMBER}) AND group_id $searchCondition AND NOT ((group_alias IS NULL OR group_alias = '') AND id == '$currentUserId') AND ${SearchContact.TABLE_NAME} MATCH '${
                            ftsMatchLiteral(
                                content
                            )
                        }' ORDER BY bm25(${SearchContact.TABLE_NAME})",
                        DBSearchContact.allBindingFields()
                    )
                    task1.complete(list)
                }
                launch {
                    val list = getSearchAllObjects(
                        "SELECT id,snippet(${SearchPyContact.TABLE_NAME}, 1, '<font color=\"#D54941\">', '</font>', '...', 16) AS name,snippet(${SearchPyContact.TABLE_NAME}, 2, '<font color=\"#D54941\">', '</font>', '...', 16) AS alias,snippet(${SearchPyContact.TABLE_NAME}, 3, '<font color=\"#D54941\">', '</font>', '...', 16) AS group_alias,group_id,type FROM ${SearchPyContact.TABLE_NAME} WHERE (type = ${SearchContact.TYPE_GROUP} OR type = ${SearchContact.TYPE_GROUP_MEMBER}) AND group_id $searchCondition AND NOT ((group_alias IS NULL OR group_alias = '') AND id == '$currentUserId') AND ${SearchPyContact.TABLE_NAME} MATCH '${
                            ftsMatchLiteral(
                                content
                            )
                        }' ORDER BY bm25(${SearchPyContact.TABLE_NAME})",
                        DBSearchPyContact.allBindingFields()
                    )
                    task2.complete(list)
                }
                // Wait for both queries to finish
                val scs = task1.await()
                val scsPy = task2.await()
                val map =
                    if (groupId != null) scs.filter { it.type == SearchContact.TYPE_GROUP_MEMBER }
                        .associateBy { it.id }
                        .toMutableMap() else scs.associateBy { it.groupId }.toMutableMap()
                val ids =
                    if (groupId != null) scs.filter { it.type == SearchContact.TYPE_GROUP_MEMBER }
                        .mapNotNull { it.id }
                        .toMutableList() else scs.mapNotNull { it.groupId }.toMutableList()

                val mapPy = scsPy.associateBy { it.groupId }.toMutableMap()
                val idsPy = scsPy.mapNotNull { it.groupId }.toMutableList()
                ids.addAll(idsPy)
                if (ids.isNotEmpty()) {
                    val tempTableName = "temp_uni_ids"
                    val groupSQL =
                        if (groupId != null) "GROUP BY um.pubkey " else " GROUP BY gmd.id "
                    val limitSql = if (limit != null) "LIMIT $limit" else ""
                    var res = listOf<GroupContactItemDto>()
                    DB.getDB().runTransaction { h ->
                        h.execute("CREATE TEMP TABLE IF NOT EXISTS $tempTableName (id TEXT)")
                        h.execute("DELETE FROM $tempTableName")
                        ids.forEach {
                            h.execute("INSERT INTO $tempTableName (id) VALUES ('$it')")
                        }
                        // TEMP tables are private to each connection, so the join must use the same handle as table creation/insertion
                        val st = h.getOrCreatePreparedStatement(
                            "SELECT gm.alias AS group_alias,CASE WHEN gmd.id IS NULL THEN um.pubkey ELSE gmd.id END AS pubkey,CASE WHEN gmd.remark != '' THEN gmd.remark ELSE gmd.name END AS name,um.name AS display_name,CASE WHEN gmd.id IS NULL THEN um.picture ELSE gmd.picture END AS picture,c.type,um.alias,c.name_latin FROM $tempTableName AS tm "
                                    + "LEFT JOIN ${Contact.TABLE_NAME} AS c ON c.pubkey = tm.id "
                                    + "LEFT JOIN ${UserMetadata.TABLE_NAME} AS um ON um.pubkey = c.pubkey AND um.pubkey = tm.id "
                                    + "LEFT JOIN ${GroupMember.TABLE_NAME} AS gm ON gm.id = tm.id AND gm.pubkey = '${currentUserId}' "
                                    + "LEFT JOIN ${GroupMetadata.TABLE_NAME} AS gmd ON gmd.id = tm.id AND gmd.disbanded = 0 "
                                    + "WHERE gmd.id IS NOT NULL AND gm.id IS NOT NULL "
                                    + groupSQL + limitSql
                        )
                        res = st.getAllObjects(DBGroupContactItemDto.allFields())
                        st.finalizeStatement()
                        h.close()
                        return@runTransaction true
                    }
                    val cs = getKeywords(content)
                    res.forEach {
                        val v = map[it.pubkey]
                        if (v != null) {
                            if (it.name.isNullOrEmpty()) {
                                it.name = v.name
                            }
                            it.name = getKeywordContextWithShader(it.name, cs)
                            if (v.type == SearchContact.TYPE_GROUP_MEMBER) {
                                it.displayName = getKeywordContextWithShader(v.name, cs)
                                val a = getKeywordContextWithShader(v.alias, cs)
                                if (a == v.alias) {
                                    it.alias = ""
                                } else {
                                    it.alias = a
                                }
                                val ga = getKeywordContextWithShader(v.groupAlias, cs)
                                if (ga == v.groupAlias) {
                                    it.groupAlias = ""
                                } else {
                                    it.groupAlias = ga
                                }
                            } else {
                                it.displayName = ""
                                it.alias = ""
                                it.groupAlias = ""
                            }
                        }
                        val vPy = mapPy[it.pubkey]
                        if (vPy != null) {
                            if (it.name.isNullOrEmpty()) {
                                it.name = vPy.name
                            }
                            if (vPy.type == SearchContact.TYPE_GROUP_MEMBER) {
                                it.displayName = if (isHtml(vPy.name)) vPy.name else ""
                                it.alias = if (isHtml(vPy.alias)) vPy.alias else ""
                                it.groupAlias = if (isHtml(vPy.groupAlias)) vPy.groupAlias else ""
                            } else {
                                it.name = vPy.name
                                it.displayName = ""
                                it.alias = ""
                                it.groupAlias = ""
                            }
                        }
                        it.type = FriendType.GROUP.value
                    }
                    res.sortedBy { mapPy.keys.indexOf(it.pubkey) }
                } else {
                    return@runBlocking null
                }
            }
        }
    }

    private fun isHtml(text: String?): Boolean {
        return if (text.isNullOrEmpty())
            false
        else
            text.contains(Regex("<[^>]+>"))
    }


    fun searchGroup(
        currentUserId: String,
        content: String,
        limit: Long?
    ): List<GroupContactItemDto>? {
        return searchGroup(currentUserId, null, content, limit)
    }

    fun searchSavedGroup(content: String): List<GroupContactItemDto>? {
        val searchCondition = "IS NOT NULL"
        return safeCall {
            val scs = getSearchAllObjects(
                "SELECT * FROM ${SearchContact.TABLE_NAME} WHERE group_id $searchCondition AND type = ${SearchContact.TYPE_GROUP} AND ${SearchContact.TABLE_NAME} MATCH '${
                    ftsMatchLiteral(
                        content
                    )
                }' ORDER BY bm25(${SearchContact.TABLE_NAME})",
                DBSearchContact.allBindingFields()
            )
            val scsPy = getSearchAllObjects(
                "SELECT id,snippet(${SearchPyContact.TABLE_NAME}, 1, '<font color=\"#D54941\">', '</font>', '...', 16) AS name,snippet(${SearchPyContact.TABLE_NAME}, 2, '<font color=\"#D54941\">', '</font>', '...', 16) AS alias,snippet(${SearchPyContact.TABLE_NAME}, 3, '<font color=\"#D54941\">', '</font>', '...', 16) AS group_alias,group_id,type FROM ${SearchPyContact.TABLE_NAME} WHERE group_id $searchCondition AND type = ${SearchContact.TYPE_GROUP} AND ${SearchPyContact.TABLE_NAME} MATCH '${
                    ftsMatchLiteral(
                        content
                    )
                }' ORDER BY bm25(${SearchPyContact.TABLE_NAME})",
                DBSearchPyContact.allBindingFields()
            )
            val map = scs.associateBy { it.groupId }.toMutableMap()
            val ids = scs.map { "'${it.groupId}'" }.toMutableList()

            val mapPy = scsPy.associateBy { it.groupId }.toMutableMap()
            val idsPy = scsPy.map { "'${it.groupId}'" }.toMutableList()
            ids.addAll(idsPy)
            if (ids.isNotEmpty()) {
                val uniIds = ids.toSet().joinToString(
                    ","
                )
                val groupSQL = "OR gmd.id IN (${uniIds}) GROUP BY gmd.id"
                val res = getNormalAllObjects(
                    "SELECT gm.alias AS group_alias,CASE WHEN gmd.id IS NULL THEN um.pubkey ELSE gmd.id END AS pubkey,CASE WHEN gmd.remark != '' THEN gmd.remark ELSE gmd.name END AS name,um.name AS display_name,CASE WHEN gmd.id IS NULL THEN um.picture ELSE gmd.picture END AS picture,c.type,um.alias,c.name_latin FROM ${UserMetadata.TABLE_NAME} AS um "
                            + "LEFT JOIN ${Contact.TABLE_NAME} AS c ON c.pubkey = um.pubkey "
                            + "LEFT JOIN ${GroupMember.TABLE_NAME} AS gm ON gm.pubkey = um.pubkey "
                            + "LEFT JOIN ${GroupMetadata.TABLE_NAME} AS gmd ON gmd.id IN (${uniIds}) AND gmd.save_to_contacts = 1  "
                            + "WHERE um.pubkey IN (${uniIds})"
                            + groupSQL,
                    DBGroupContactItemDto.allFields()
                )
                val cs = getKeywords(content)
                res.forEach {
                    val v = map[it.pubkey]
                    if (v != null) {
                        it.name = getKeywordContextWithShader(it.name, cs)
                        it.displayName = ""
                        it.alias = ""
                        it.groupAlias = ""
                    }
                    val vPy = mapPy[it.pubkey]
                    if (vPy != null) {
                        it.name = vPy.name
                        it.displayName = ""
                        it.alias = ""
                        it.groupAlias = ""
                    }
                    it.type = FriendType.GROUP.value
                }
                res.sortedBy { mapPy.keys.indexOf(it.pubkey) }
            } else {
                return@safeCall null
            }
        }
    }

    fun searchGroupMember(groupId: String, content: String): List<GroupMemberDto>? {
        return safeCall {
            val scs = getSearchAllObjects(
                "SELECT * FROM ${SearchContact.TABLE_NAME} WHERE type = ${SearchContact.TYPE_GROUP_MEMBER} AND group_id = '$groupId' AND ${SearchContact.TABLE_NAME} MATCH '${
                    ftsMatchLiteral(
                        content
                    )
                }' ORDER BY bm25(${SearchContact.TABLE_NAME})",
                DBSearchContact.allBindingFields()
            )
            val scsPy = getSearchAllObjects(
                "SELECT id,snippet(${SearchPyContact.TABLE_NAME}, 1, '<font color=\"#D54941\">', '</font>', '...', 16) AS name,snippet(${SearchPyContact.TABLE_NAME}, 2, '<font color=\"#D54941\">', '</font>', '...', 16) AS alias,snippet(${SearchPyContact.TABLE_NAME}, 3, '<font color=\"#D54941\">', '</font>', '...', 16) AS group_alias,group_id,type FROM ${SearchPyContact.TABLE_NAME} WHERE type = ${SearchContact.TYPE_GROUP_MEMBER} AND group_id = '$groupId' AND ${SearchPyContact.TABLE_NAME} MATCH '${
                    ftsMatchLiteral(
                        content
                    )
                }' ORDER BY bm25(${SearchPyContact.TABLE_NAME})",
                DBSearchPyContact.allBindingFields()
            )
            if (scs.isNotEmpty() || scsPy.isNotEmpty()) {
                val res = getNormalAllObjects(
                    "SELECT gmr.pubkey,${ConversationRoomRepo.instance.prepareGroupShowName()} AS name,um.picture,gmr.role,gmr.name_latin FROM ${GroupMember.TABLE_NAME} AS gmr "
                            + "LEFT JOIN ${UserMetadata.TABLE_NAME} AS um ON um.pubkey = gmr.pubkey "
                            + "WHERE gmr.id = '$groupId' "
                            + "ORDER BY gmr.role DESC",
                    DBGroupMemberDto.allBindingFields()
                )
                val cs = getKeywords(content)
                val result = ArrayList<GroupMemberDto>()
                scs.forEach { item ->
                    val find = res.find { item.id == it.pubkey }
                    if (find != null) {
                        find.name = getKeywordContextWithShader(item.name, cs)
                        val alias = if (!item.alias.isNullOrEmpty()) {
                            item.alias
                        } else if (!item.groupAlias.isNullOrEmpty()) {
                            item.groupAlias
                        } else {
                            ""
                        }
                        find.nameLatin = if (isHtml(alias)) alias else
                            getKeywordContextWithShader(alias, cs)
                        result.add(find)
                    }
                }
                scsPy.forEach { item ->
                    val find = res.find { item.id == it.pubkey }
                    if (find != null) {
                        find.name = item.name
                        val alias = if (!item.alias.isNullOrEmpty()) {
                            item.alias
                        } else if (!item.groupAlias.isNullOrEmpty()) {
                            item.groupAlias
                        } else {
                            ""
                        }
                        find.nameLatin = if (isHtml(alias)) alias else
                            getKeywordContextWithShader(alias, cs)
                        result.add(find)
                    }
                }
                result.distinctBy { it.pubkey }
            } else {
                return@safeCall null
            }
        }
    }

    fun searchSavedGroupFilterInvalid(
        content: String,
        pubkey: String?
    ): List<GroupContactItemDto>? {
        val searchCondition = "IS NOT NULL"
        return safeCall {
            val scs = getSearchAllObjects(
                "SELECT * FROM ${SearchContact.TABLE_NAME} WHERE group_id $searchCondition AND type = ${SearchContact.TYPE_GROUP} AND ${SearchContact.TABLE_NAME} MATCH '${
                    ftsMatchLiteral(
                        content
                    )
                }' ORDER BY bm25(${SearchContact.TABLE_NAME})",
                DBSearchContact.allBindingFields()
            )
            val scsPy = getSearchAllObjects(
                "SELECT id,snippet(${SearchPyContact.TABLE_NAME}, 1, '<font color=\"#D54941\">', '</font>', '...', 16) AS name,snippet(${SearchPyContact.TABLE_NAME}, 2, '<font color=\"#D54941\">', '</font>', '...', 16) AS alias,snippet(${SearchPyContact.TABLE_NAME}, 3, '<font color=\"#D54941\">', '</font>', '...', 16) AS group_alias,group_id,type FROM ${SearchPyContact.TABLE_NAME} WHERE group_id $searchCondition AND type = ${SearchContact.TYPE_GROUP} AND ${SearchPyContact.TABLE_NAME} MATCH '${
                    ftsMatchLiteral(
                        content
                    )
                }' ORDER BY bm25(${SearchPyContact.TABLE_NAME})",
                DBSearchPyContact.allBindingFields()
            )
            val map = scs.associateBy { it.groupId }.toMutableMap()
            val ids = scs.map { "'${it.groupId}'" }.toMutableList()

            val mapPy = scsPy.associateBy { it.groupId }.toMutableMap()
            val idsPy = scsPy.map { "'${it.groupId}'" }.toMutableList()
            ids.addAll(idsPy)
            if (ids.isNotEmpty()) {
                val uniIds = ids.toSet().joinToString(
                    ","
                )
                val res = getNormalAllObjects(
                    "SELECT (SELECT COUNT(*) FROM ${GroupMember.TABLE_NAME} WHERE id = gmd.id) AS count,gmd.id,gmd.name,gmd.remark,gmd.picture,'${FriendType.GROUP.value}',gmd.remark,gmd.remark,gmd.remark FROM ${GroupMetadata.TABLE_NAME} AS gmd "
                            + "LEFT JOIN ${GroupMember.TABLE_NAME} AS gmr ON gmr.id IN (${uniIds}) AND gmr.id = gmd.id AND gmr.pubkey = '${pubkey}' "
                            + "WHERE gmd.id IN (${uniIds}) AND gmd.save_to_contacts = 1 AND gmd.disbanded = 0 AND gmr.pubkey IS NOT NULL "
                            + "ORDER BY gmd.created_at DESC",
                    DBGroupContactItemDto.allFields()
                )
                val cs = getKeywords(content)
                res.forEach {
                    val v = map[it.pubkey]
                    if (v != null) {
                        it.name = getKeywordContextWithShader(it.name, cs)
                        it.displayName = ""
                        it.alias = ""
                        it.groupAlias = ""
                    }
                    val vPy = mapPy[it.pubkey]
                    if (vPy != null) {
                        it.name = vPy.name
                        it.displayName = ""
                        it.alias = ""
                        it.groupAlias = ""
                    }
                    it.type = FriendType.GROUP.value
                }
                res.sortedBy { mapPy.keys.indexOf(it.pubkey) }
            } else {
                return@safeCall null
            }
        }
    }

    suspend fun updateTeamSearch() {
        deleteByTeam()
        ServerMetadataRepo.instance.searchByType(
            ConversationRoomType.TEAM.value.toString(), Language.getExportLanguage()
        ).catch {
            L.d(it)
        }.collect { scs ->
            if (!scs.isNullOrEmpty()) {
                val cs = mutableListOf<SearchContact>()
                scs.forEach { i ->
                    i.type = SearchContact.TYPE_TEAM
                }
                cs.addAll(scs)
                createByBatch(cs)
            }
        }
    }

    private fun getKeywords(content: String): MutableList<String> {
        val cs = mutableListOf<String>()
        val codePoints = content.codePoints().toArray()
        for (codePoint in codePoints) {
            val s = String(Character.toChars(codePoint))
            cs.add(s)
        }
        return cs
    }

    private fun getKeywordContextWithShader(text: String?, keywords: List<String>): String? {
        if (text == null || keywords.isEmpty()) return text
        getKeywordContext(text, keywords)?.let { substr ->
            val regex = keywords.joinToString(separator = "|", prefix = "(?i)(", postfix = ")") {
                Regex.escape(it)
            }.toRegex()
            val content = regex.replace(substr) { matchResult ->
                "<font color=\"#D54941\">${matchResult.value}</font>"
            }
            return content
        } ?: run {
            return null
        }
    }

    private fun getKeywordContext(
        text: String?,
        keywords: List<String>,
        contextLength: Int = 16,
    ): String? {
        text?.let {
            if (keywords.isEmpty()) {
                return null
            }
            val index = text.indexOf(keywords[0], ignoreCase = true)
            if (index == -1) {
                return text
            }
            val start = (index - contextLength).coerceAtLeast(0)
            val first = if (start > 0) "..." else ""
            return first + text.substring(start, text.length)
        } ?: run {
            return null
        }
    }


    /**
     * Deletes a single person
     */
    fun delete(type: Int, id: String?, groupId: String? = null) {
        enqueueTask {
            if (id != null && groupId != null) {
                DB.getDBSearch().deleteObjects(
                    tableName,
                    DBSearchContact.id.eq(id).and(DBSearchContact.groupId.eq(groupId))
                        .and(DBSearchContact.type.eq(type))
                )
                DB.getDBSearch().deleteObjects(
                    SearchPyContact.TABLE_NAME,
                    DBSearchContact.id.eq(id).and(DBSearchContact.groupId.eq(groupId))
                        .and(DBSearchContact.type.eq(type))
                )
            } else if (id != null) {
                DB.getDBSearch().deleteObjects(
                    tableName, DBSearchContact.id.eq(id).and(DBSearchContact.type.eq(type))
                )
                DB.getDBSearch().deleteObjects(
                    SearchPyContact.TABLE_NAME,
                    DBSearchContact.id.eq(id).and(DBSearchContact.type.eq(type))
                )
            }
        }
    }

    /**
     * Deletes everyone in the group
     */
    fun deleteGroupMember(groupId: String? = null) {
        enqueueTask {
            val type = SearchContact.TYPE_GROUP_MEMBER
            DB.getDBSearch().deleteObjects(
                tableName,
                DBSearchContact.groupId.eq(groupId).and(DBSearchContact.type.eq(type))
            )
            DB.getDBSearch().deleteObjects(
                SearchPyContact.TABLE_NAME,
                DBSearchContact.groupId.eq(groupId).and(DBSearchContact.type.eq(type))
            )
        }
    }

    fun deleteByBlock() {
        enqueueTask {
            DB.getDBSearch().deleteObjects(
                tableName, DBSearchContact.type.eq(SearchContact.TYPE_BLOCK)
            )
            DB.getDBSearch().deleteObjects(
                SearchPyContact.TABLE_NAME, DBSearchContact.type.eq(SearchContact.TYPE_BLOCK)
            )
        }
    }

    fun deleteByTeam() {
        enqueueTask {
            DB.getDBSearch().deleteObjects(
                tableName, DBSearchContact.type.eq(SearchContact.TYPE_TEAM)
            )
            DB.getDBSearch().deleteObjects(
                SearchPyContact.TABLE_NAME, DBSearchContact.type.eq(SearchContact.TYPE_TEAM)
            )
        }
    }

    /**
     * Syncs the search rows for this id after the friend relationship is saved: contacts get a guaranteed TYPE_CONTACT row, non-contacts have their TYPE_BLOCK row removed.
     *
     * Contacts always keep a TYPE_CONTACT row; blocked status is determined by joining relationships at search time. TYPE_BLOCK rows are only used for rebuilding blocklist search.
     * Also fills gaps left by older versions that mislabeled unblocked contacts as TYPE_BLOCK, which deleteByBlock then removed.
     */
    fun syncContactRow(id: String?) {
        enqueueTask {
            if (ContactRepo.instance.safeQuery(id) != null) {
                // Write directly within this task instead of enqueuing again: when deleting a friend, the row-deletion task posted by ContactRepo always comes after, so it never deletes before creating
                UserMetadataRepo.instance.safeQuery(id)?.let { upsert(contactRow(it)) }
            } else {
                delete(SearchContact.TYPE_BLOCK, id)
            }
        }
    }

    /**
     * Searches local channels (type=[SearchContact.TYPE_CHANNEL]) with pagination.
     *
     * Display order: verbatim-only matches first, the rest in pinyin match order. Pagination slices the "filtered, ordered results"
     * to keep order consistent across pages and page sizes stable (SQL LIMIT/OFFSET alone won't do, since the final order comes from in-memory sorting;
     * disbanded / save_to_contacts filtering must happen before slicing, otherwise distorted page sizes make callers stop paginating early).
     *
     * @param limit page size; `null` returns everything and ignores [page] (for the first screen).
     * @param isSaved when `true`, returns only channels saved to contacts (save_to_contacts = 1).
     * @param page  page number (starting at 1).
     * @return `null` if nothing matches; an empty list if the page is out of range; otherwise the page's [ChannelMetadata], where:
     *   - `name`: highlighted display name. A remark match shows the highlighted remark first; otherwise a name match shows the highlighted name;
     *     empty if neither name nor remark matches (e.g. the index has stale pre-rename data).
     *   - `remark`: replaced with the unhighlighted default display name (remark if non-empty, otherwise the channel name), for callers to
     *     fall back to when `name` is empty.
     */
    fun searchChannel(
        content: String,
        limit: Long?,
        isSaved: Boolean? = false,
        page: Long = 1
    ): List<ChannelMetadata>? {
        return safeCall {
            val scs = getSearchAllObjects(
                "SELECT * FROM ${SearchContact.TABLE_NAME} WHERE type = ${SearchContact.TYPE_CHANNEL} AND ${SearchContact.TABLE_NAME} MATCH '${
                    ftsMatchLiteral(
                        content
                    )
                }' ORDER BY bm25(${SearchContact.TABLE_NAME})",
                DBSearchContact.allBindingFields()
            )
            val scsPy = getSearchAllObjects(
                "SELECT id,snippet(${SearchPyContact.TABLE_NAME}, 1, '<font color=\"#D54941\">', '</font>', '...', 16) AS name,snippet(${SearchPyContact.TABLE_NAME}, 2, '<font color=\"#D54941\">', '</font>', '...', 16) AS alias,snippet(${SearchPyContact.TABLE_NAME}, 3, '<font color=\"#D54941\">', '</font>', '...', 16) AS group_alias,group_id,type FROM ${SearchPyContact.TABLE_NAME} WHERE type = ${SearchContact.TYPE_CHANNEL} AND ${SearchPyContact.TABLE_NAME} MATCH '${
                    ftsMatchLiteral(
                        content
                    )
                }' ORDER BY bm25(${SearchPyContact.TABLE_NAME})",
                DBSearchPyContact.allBindingFields()
            )
            val map = scs.associateBy { it.id }.toMutableMap()
            val mapPy = scsPy.associateBy { it.id }.toMutableMap()

            // Display order: verbatim-only first, the rest in pinyin match order (same as the old sortedBy{mapPy.indexOf})
            val orderedIds = mutableListOf<String>()
            scs.mapNotNull { it.id }.forEach {
                if (!mapPy.containsKey(it) && it !in orderedIds) orderedIds.add(it)
            }
            scsPy.mapNotNull { it.id }.forEach { if (it !in orderedIds) orderedIds.add(it) }
            if (orderedIds.isEmpty()) {
                return@safeCall null
            }

            // Filtering must precede pagination: if disbanded / save_to_contacts were filtered after slicing, page sizes would be distorted,
            // callers would disable load-more early on a "short page", and results on later pages would never be shown
            val uniIds = orderedIds.joinToString(",") { "'$it'" }
            val savedCondition = if (isSaved == true) " AND save_to_contacts = 1" else ""
            val all = getNormalAllObjects(
                "SELECT * FROM ${ChannelMetadata.TABLE_NAME} "
                        + "WHERE id IN (${uniIds}) AND disbanded = 0$savedCondition",
                DBChannelMetadata.allFields()
            ).sortedBy { orderedIds.indexOf(it.id) }
            val res = if (limit != null) {
                val from = ((page - 1) * limit).toInt().coerceAtLeast(0)
                if (from >= all.size) {
                    return@safeCall emptyList()
                }
                all.subList(from, (from + limit.toInt()).coerceAtMost(all.size))
            } else {
                all
            }
            val cs = getKeywords(content)
            res.forEach { cm ->
                val vPy = mapPy[cm.id]
                val hitVerbatim = map.containsKey(cm.id)
                // Each field's match is checked independently (a field matches only if its result contains highlight markers); pinyin snippets take precedence over verbatim
                val remarkHighlight = vPy?.alias?.takeIf { it.contains(HIGHLIGHT_FONT_TAG) }
                    ?: cm.remark?.takeIf { hitVerbatim }
                        ?.let { getKeywordContextWithShader(it, cs) }
                        ?.takeIf { it.contains(HIGHLIGHT_FONT_TAG) }
                val nameHighlight = vPy?.name?.takeIf { it.contains(HIGHLIGHT_FONT_TAG) }
                    ?: cm.name.takeIf { hitVerbatim }
                        ?.let { getKeywordContextWithShader(it, cs) }
                        ?.takeIf { it.contains(HIGHLIGHT_FONT_TAG) }
                // Write the unhighlighted default display name back to remark (remark first), as a fallback for callers when name is empty
                cm.remark = cm.remark?.takeIf { it.isNotEmpty() } ?: cm.name
                cm.name = remarkHighlight ?: nameHighlight ?: ""
            }
            res
        }
    }
}
