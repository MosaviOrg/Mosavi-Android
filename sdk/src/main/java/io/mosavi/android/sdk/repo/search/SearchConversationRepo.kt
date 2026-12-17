package io.mosavi.android.sdk.repo.search

import io.mosavi.android.sdk.model.dto.DBSearchConversationDto
import io.mosavi.android.sdk.model.dto.DBSearchConversionResultDto
import io.mosavi.android.sdk.model.dto.SearchConversationDto
import io.mosavi.android.sdk.model.dto.SearchConversionResultDto
import io.mosavi.android.sdk.model.schema.ChannelMember
import io.mosavi.android.sdk.model.schema.ChannelMetadata
import io.mosavi.android.sdk.model.schema.Contact
import io.mosavi.android.sdk.model.schema.Conversation
import io.mosavi.android.sdk.model.schema.DBSearchConversation
import io.mosavi.android.sdk.model.schema.GroupMember
import io.mosavi.android.sdk.model.schema.GroupMetadata
import io.mosavi.android.sdk.model.schema.SearchConversation
import io.mosavi.android.sdk.model.schema.UserMetadata
import io.mosavi.android.sdk.nostr.data.utils.EncodingUtils
import io.mosavi.android.sdk.nostr.model.ConversationRoomType
import io.mosavi.android.sdk.repo.DB
import io.mosavi.android.sdk.repo.normal.ConversationRepo
import io.mosavi.android.sdk.repo.normal.DBWriteQueueManager

class SearchConversationRepo : BaseRepo() {

    private val tableName = SearchConversation.TABLE_NAME

    companion object {
        val instance = SearchConversationRepo()
    }

    fun create(chatId: String?, id: String?, content: String?, createdAt: Long?) {
        enqueueTask {
            id?.let {
                val conversation = SearchConversation()
                conversation.id = id
                conversation.content = content
                conversation.chatId = chatId ?: ""
                conversation.createAt = createdAt ?: 0L
                DB.getDBSearch().insertObject(
                    conversation, DBSearchConversation.allBindingFields(), tableName
                )
            }
        }
    }

    fun update(id: String?, content: String?) {
        enqueueTask {
            val conversation = SearchConversation()
            conversation.content = content
            DB.getDBSearch().updateObject(
                conversation,
                DBSearchConversation.content,
                tableName,
                DBSearchConversation.id.eq(id)
            )
        }
    }

    fun deleteDuplicateIdData() {
        enqueueTask {
            // Deduplicate rows with duplicate ids
            DB.getDBSearch()
                .execute("DELETE FROM $tableName WHERE ROWID IN (SELECT ROWID FROM (SELECT id, ROWID, ROW_NUMBER() OVER (PARTITION BY id ORDER BY ROWID DESC) AS rn FROM $tableName) WHERE rn > 1)")
        }
    }

    fun search(
        roomId: String?,
        content: String,
        limit: Long? = null,
        resultCb: (List<SearchConversionResultDto>?) -> Unit,
    ) {
        val (ids, map) = getSearchResult(content, roomId?.let { Pair(roomId, 1L) })
        if (map.isNotEmpty()) {
            DBWriteQueueManager.enqueueTask {
                val tempTableName = "temp_ids4"
                val limitSql = if (limit != null) "LIMIT $limit" else ""
                val condition =
                    if (roomId.isNullOrEmpty()) "" else "AND (gm.id = '$roomId' OR c.pubkey = '$roomId') "
                var res = listOf<SearchConversionResultDto>()
                DB.getDB().runTransaction { h ->
                    h.execute("CREATE TEMP TABLE IF NOT EXISTS $tempTableName (id TEXT,chat_id TEXT,count INTEGER)")
                    h.execute("DELETE FROM  $tempTableName")
                    map.forEach {
                        h.execute("INSERT INTO  $tempTableName (id,chat_id,count) VALUES ('${it.value.id}','${it.value.chatId}',${it.value.count})")
                    }
                    // TEMP tables are private to each connection, so the join must use the same handle as table creation/insertion
                    val st = h.getOrCreatePreparedStatement(
                        "SELECT m.id,ti.count,m.plaintext,m.type AS msg_type,m.chat_id,m.created_at,CASE WHEN gm.id IS NOT NULL THEN ${ConversationRoomType.PRIVATE_GROUP.value} WHEN chm.id IS NOT NULL THEN ${ConversationRoomType.CHANNEL.value} ELSE ${ConversationRoomType.PRIVATE.value} END AS room_type,c.pubkey,CASE WHEN chm.id IS NOT NULL THEN CASE WHEN chm.remark IS NOT NULL AND chm.remark != '' THEN chm.remark ELSE chm.name END WHEN gm.name IS NOT NULL THEN CASE WHEN gm.remark != '' THEN gm.remark ELSE gm.name END ELSE um.name END AS name,um.display_name,CASE WHEN chm.id IS NOT NULL THEN chm.picture WHEN um.picture IS NOT NULL THEN um.picture ELSE gm.picture END AS picture,c.type,um.alias,c.name_latin FROM $tempTableName AS ti "
                                + "LEFT JOIN ${Conversation.TABLE_NAME} AS m ON ti.id = m.id "
                                + "LEFT JOIN ${UserMetadata.TABLE_NAME} AS um ON um.pubkey = m.chat_id "
                                + "LEFT JOIN ${Contact.TABLE_NAME} AS c ON c.pubkey = um.pubkey "
                                + "LEFT JOIN ${GroupMetadata.TABLE_NAME} AS gm ON gm.id = m.chat_id "
                                + "LEFT JOIN ${ChannelMetadata.TABLE_NAME} AS chm ON chm.id = m.chat_id "
                                + "WHERE um.pubkey = m.chat_id OR gm.id = m.chat_id OR chm.id = m.chat_id "
                                + condition
                                + "GROUP BY ti.chat_id "
                                + "ORDER BY m.created_at DESC "
                                + limitSql
                    )
                    res = st.getAllObjects(DBSearchConversionResultDto.allFields())
                    st.finalizeStatement()
                    h.close()
                    return@runTransaction true
                }
                val cs = getKeywords(content)
                res.forEach {
                    val v = map[it.chatId]
                    if (v != null && it.count == 1) {
                        it.plaintext = getKeywordContextWithShader(v.content, cs)
                    }
                    if (it.name.isNullOrEmpty() && it.displayName.isNullOrEmpty() && it.alias.isNullOrEmpty()) {
                        it.name = EncodingUtils.pubkeyShortKey(it.chatId)
                    }
                }
                resultCb.invoke(res)
            }
        } else {
            resultCb.invoke(null)
        }
    }

    private fun getKeywordContext(
        text: String?,
        keywords: List<String>,
        contextLength: Int = 20,
    ): String? {
        text?.let {
            if (keywords.isEmpty()) {
                return null
            }
            val index = text.indexOf(keywords[0], ignoreCase = true)
            if (index == -1) {
                return null
            }
            val start = (index - contextLength).coerceAtLeast(0)
            val first = if (start > 0) "..." else ""
            return first + text.substring(start, text.length)
        } ?: run {
            return null
        }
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
            return text
        }
    }

    private fun getSearchResult(
        content: String,
        room: Pair<String, Long>? = null,
    ): Pair<Set<String>, Map<String, SearchConversationDto>> {
        try {
            var roomSql = ""
            var paging = ""
            room?.let {
                roomSql = " AND chat_id = '${room.first}' ORDER BY create_at DESC"
                paging =
                    "LIMIT ${ConversationRepo.DEFAULT_PAGE_SIZE} OFFSET ${(room.second - 1) * ConversationRepo.DEFAULT_PAGE_SIZE}"
            }
            val data = if (content.isNotEmpty()) getSearchAllObjects(
                "SELECT id,snippet(${SearchConversation.TABLE_NAME}, 1, '', '', '...', 30) AS name,chat_id,create_at FROM $tableName WHERE $tableName MATCH 'content:${ftsMatchLiteral(content)}' $roomSql $paging",
                DBSearchConversationDto.allFields()
            ) else emptyList()
            val ids = data.map { "'${it.id}'" }.toSet()
            if (room == null) {
                val countMap =
                    data.groupBy { it.chatId }.mapValues { (_, messages) -> messages.size }
                val map = data.asReversed().associateBy { it.chatId }
                map.mapValues { it.value.count = countMap[it.value.chatId] ?: 0 }
                return Pair(ids, map)
            } else {
                val map = data.associateBy { it.id }
                return Pair(ids, map)
            }
        } catch (e: Exception) {
            return Pair(setOf(), mapOf())
        }
    }


    fun getSearchResult(content: String): Pair<Set<String>, Map<String, SearchConversationDto>> {
        try {
            val data = if (content.isNotEmpty()) getSearchAllObjects(
                "SELECT id,snippet(${SearchConversation.TABLE_NAME}, 1, '', '', '...', 30) AS name,chat_id,create_at FROM $tableName WHERE $tableName MATCH 'content:${ftsMatchLiteral(content)}' ORDER BY create_at DESC",
                DBSearchConversationDto.allFields()
            ) else emptyList()
            val ids = data.map { "'${it.id}'" }.toSet()
            val countMap =
                data.groupBy { it.chatId }.mapValues { (_, messages) -> messages.size }
            val map = data.asReversed().associateBy { it.chatId }
            map.mapValues { it.value.count = countMap[it.value.chatId] ?: 0 }
            return Pair(ids, map)
        } catch (e: Exception) {
            return Pair(setOf(), mapOf())
        }
    }

    fun searchByRoomId(
        content: String,
        roomId: String,
        page: Long,
    ): List<SearchConversionResultDto>? {
        return safeCall {
            val (ids, map) = getSearchResult(content, Pair(roomId, page))
            if (ids.isNotEmpty()) {
                val res = getNormalAllObjects(
                    "SELECT m.id,1 AS count,m.plaintext,m.type AS msg_type,m.chat_id,m.created_at,CASE WHEN gm.id IS NOT NULL THEN ${ConversationRoomType.PRIVATE_GROUP.value} WHEN chm.id IS NOT NULL THEN ${ConversationRoomType.CHANNEL.value} ELSE ${ConversationRoomType.PRIVATE.value} END AS room_type,c.pubkey,um.name,um.display_name,um.picture,c.type,CASE WHEN chmm.alias IS NOT NULL THEN chmm.alias WHEN gmr.alias IS NOT NULL THEN gmr.alias ELSE um.alias END AS alias,c.name_latin FROM ${Conversation.TABLE_NAME} AS m "
                            + "LEFT JOIN ${UserMetadata.TABLE_NAME} AS um ON m.pubkey=um.pubkey "
                            + "LEFT JOIN ${Contact.TABLE_NAME} AS c ON um.pubkey = c.pubkey "
                            + "LEFT JOIN ${GroupMetadata.TABLE_NAME} AS gm ON gm.id = m.chat_id "
                            + "LEFT JOIN ${GroupMember.TABLE_NAME} AS gmr ON gmr.id = m.chat_id AND gmr.pubkey = um.pubkey "
                            + "LEFT JOIN ${ChannelMetadata.TABLE_NAME} AS chm ON chm.id = m.chat_id "
                            + "LEFT JOIN ${ChannelMember.TABLE_NAME} AS chmm ON chmm.id = m.chat_id AND chmm.pubkey = um.pubkey "
                            + "WHERE m.id IN (${ids.joinToString(",")}) AND m.chat_id = '$roomId' "
                            + "ORDER BY m.created_at DESC ",
                    DBSearchConversionResultDto.allFields()
                )
                val cs = getKeywords(content)
                res.forEach {
                    val v = map[it.id]
                    if (v != null && it.count == 1) {
                        it.plaintext = getKeywordContextWithShader(v.content, cs)
                    }
                    if (it.name.isNullOrEmpty() && it.displayName.isNullOrEmpty() && it.alias.isNullOrEmpty()) {
                        it.name = EncodingUtils.pubkeyShortKey(it.chatId)
                    }
                }
                return@safeCall res.sortedBy {
                    map.keys.indexOf(it.id)
                }
            } else {
                return@safeCall null
            }
        }
    }

    fun searchByContent(
        content: String,
        list: List<Pair<String, SearchConversationDto>>,
        resultCb: (List<SearchConversionResultDto>?) -> Unit,
    ) {
        safeCall {
            if (list.isNotEmpty()) {
                DBWriteQueueManager.enqueueTask {
                    val tempTableName = "temp_ids4"
                    var res = listOf<SearchConversionResultDto>()
                    DB.getDB().runTransaction { h ->
                        h.execute("CREATE TEMP TABLE IF NOT EXISTS $tempTableName (id TEXT,chat_id TEXT,count INTEGER)")
                        h.execute("DELETE FROM  $tempTableName")
                        list.forEach {
                            h.execute("INSERT INTO  $tempTableName (id,chat_id,count) VALUES ('${it.second.id}','${it.second.chatId}',${it.second.count})")
                        }
                        // TEMP tables are private to each connection, so the join must use the same handle as table creation/insertion
                        val st = h.getOrCreatePreparedStatement(
                            "SELECT m.id,ti.count,m.plaintext,m.type AS msg_type,m.chat_id,m.created_at,CASE WHEN gm.id IS NOT NULL THEN ${ConversationRoomType.PRIVATE_GROUP.value} WHEN chm.id IS NOT NULL THEN ${ConversationRoomType.CHANNEL.value} ELSE ${ConversationRoomType.PRIVATE.value} END AS room_type,c.pubkey,CASE WHEN chm.id IS NOT NULL THEN CASE WHEN chm.remark IS NOT NULL AND chm.remark != '' THEN chm.remark ELSE chm.name END WHEN gm.name IS NOT NULL THEN CASE WHEN gm.remark != '' THEN gm.remark ELSE gm.name END ELSE um.name END AS name,um.display_name,CASE WHEN chm.id IS NOT NULL THEN chm.picture WHEN um.picture IS NOT NULL THEN um.picture ELSE gm.picture END AS picture,c.type,um.alias,c.name_latin FROM $tempTableName AS ti "
                                    + "LEFT JOIN ${Conversation.TABLE_NAME} AS m ON ti.id = m.id "
                                    + "LEFT JOIN ${UserMetadata.TABLE_NAME} AS um ON um.pubkey = m.chat_id "
                                    + "LEFT JOIN ${Contact.TABLE_NAME} AS c ON c.pubkey = um.pubkey "
                                    + "LEFT JOIN ${GroupMetadata.TABLE_NAME} AS gm ON gm.id = m.chat_id "
                                    + "LEFT JOIN ${ChannelMetadata.TABLE_NAME} AS chm ON chm.id = m.chat_id "
                                    + "WHERE um.pubkey = m.chat_id OR gm.id = m.chat_id OR chm.id = m.chat_id "
                                    + "GROUP BY ti.chat_id "
                                    + "ORDER BY m.created_at DESC"
                        )
                        res = st.getAllObjects(DBSearchConversionResultDto.allFields())
                        st.finalizeStatement()
                        h.close()
                        return@runTransaction true
                    }
                    val cs = getKeywords(content)
                    res.forEach {
                        val v = list.find { item -> it.chatId == item.first }
                        if (v != null && it.count == 1) {
                            it.plaintext = getKeywordContextWithShader(v.second.content, cs)
                        }
                        if (it.name.isNullOrEmpty() && it.displayName.isNullOrEmpty() && it.alias.isNullOrEmpty()) {
                            it.name = EncodingUtils.pubkeyShortKey(it.chatId)
                        }
                    }
                    resultCb.invoke(res)
                }
            } else {
                resultCb.invoke(null)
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

    fun delete(id: String?) {
        enqueueTask {
            DB.getDBSearch().deleteObjects(tableName, DBSearchConversation.id.eq(id))
        }
    }

    fun deleteByIds(ids: List<String>) {
        enqueueTask {
            DB.getDBSearch().deleteObjects(tableName, DBSearchConversation.id.`in`(ids))
        }
    }

    fun deleteByRoom(roomId: String?) {
        enqueueTask {
            DB.getDBSearch().deleteObjects(tableName, DBSearchConversation.chatId.eq(roomId))
        }
    }

    fun deleteByRoomBefore(roomId: String?, time: Long) {
        enqueueTask {
            DB.getDBSearch().deleteObjects(
                tableName, DBSearchConversation.chatId.eq(roomId).and(DBSearchConversation.createAt.le(time))
            )
        }
    }

}