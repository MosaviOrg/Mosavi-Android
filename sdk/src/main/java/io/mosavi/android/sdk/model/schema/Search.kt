package io.mosavi.android.sdk.model.schema

import com.tencent.wcdb.FTSModule
import com.tencent.wcdb.FTSVersion
import com.tencent.wcdb.WCDBField
import com.tencent.wcdb.WCDBTableCoding
import com.tencent.wcdb.fts.BuiltinTokenizer

@WCDBTableCoding(
    ftsModule = FTSModule(
        version = FTSVersion.FTS5, tokenizer = BuiltinTokenizer.Verbatim
    )
)
class SearchConversation {
    @WCDBField(isNotIndexed = true, isPrimary = true)
    var id: String = ""

    @WCDBField
    var content: String? = null

    @WCDBField(columnName = "chat_id", isNotIndexed = true)
    var chatId: String = ""

    @WCDBField(columnName = "create_at", isNotIndexed = true)
    var createAt: Long = 0L

    companion object {
        const val TABLE_NAME = "search_message"
    }
}

@WCDBTableCoding(
    ftsModule = FTSModule(
        version = FTSVersion.FTS5,
        tokenizer = BuiltinTokenizer.Pinyin,
    )
)
class SearchPyContact : SearchContact() {
    companion object {
        const val TABLE_NAME = "search_contact_py"
    }
}

@WCDBTableCoding(
    ftsModule = FTSModule(
        version = FTSVersion.FTS5, tokenizer = BuiltinTokenizer.Verbatim
    )
)
open class SearchContact {
    @WCDBField(isNotIndexed = true)
    var id: String? = ""

    @WCDBField
    var name: String? = null

    @WCDBField
    var alias: String? = null

    @WCDBField(columnName = "group_alias")
    var groupAlias: String? = null

    @WCDBField(columnName = "group_id", isNotIndexed = true)
    var groupId: String? = null

    @WCDBField(isNotIndexed = true)
    var type: Int = 0

    companion object {
        const val TABLE_NAME = "search_contact"

        const val TYPE_CONTACT = 1
        const val TYPE_GROUP = 2
        const val TYPE_GROUP_MEMBER = 3
        const val TYPE_BLOCK = 4
        const val TYPE_TEAM = 5
        const val TYPE_CHANNEL = 6
    }
}