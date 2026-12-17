package io.mosavi.android.sdk.model.res

import io.mosavi.android.sdk.nostr.model.Filter

class BotProfile(val nostrPubkey: String)

class GroupGenerateKeyResult(val sessionKeysList: List<GroupGenerate>?)

class GroupGenerate(val groupId: String, val sessionKeys: List<GroupGenerateKey>?)

class GroupGenerateKey(
    val encryptPubkey: String,
    val encryptedSessionKey: String,
    val createdAt: Long,
    val decryptType: Int
)

enum class GroupGenerateKeyDecryptType(val value: Int) {
    USER(0),
    CLIENT(1);

    companion object {
        fun valueOf(value: Int): GroupGenerateKeyDecryptType =
            GroupGenerateKeyDecryptType.entries.find { it.value == value } ?: USER
    }
}

class GroupAdminKeyResult(val adminKeysList: List<GroupAdmin>?)

class GroupAdmin(val groupId: String, val adminPrivateKeys: List<GroupAdminKey>?)

class GroupAdminKey(
    val encryptPubkey: String,
    val encryptedPrivateKey: String,
    val createdAt: Long
)

class FetchEventsRequest(
    val filters: List<Filter>
)
