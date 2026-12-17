package io.mosavi.android.sdk.model.res

import android.os.Parcelable
import io.mosavi.android.sdk.model.req.VersionNumberReq
import io.mosavi.android.sdk.nostr.data.nip.Nip44v2
import io.mosavi.android.sdk.nostr.model.BurnTTLConfig
import io.mosavi.android.sdk.nostr.model.Event
import io.mosavi.android.sdk.nostr.model.Tag
import kotlinx.parcelize.Parcelize

data class GroupCreateRes(
    val versionNumber: GroupVersion,
    val groupId: String,
    val owner: String?,
    val metadata: GroupMetaDataContentRes?,
    val memberList: List<GroupMemberRes>?,
    val adminList: List<String>?,
    val genkey: MemberGenKey?,
) {
    /**
     * When a member leaves, marks in the push whether the leaving member is an admin
     * If so, genkey must be upgraded
     */
    var isAdminQuit: Boolean? = false
}

data class MemberGenKey(val encryptedKey: String, val encryptPubkey: String)

data class GroupMemberRes(val sortId: Long, val pubkey: String)

data class GroupMetaDataContentRes(
    val encryptedMetadata: List<Tag>?,
    val requireReview: Boolean,
    val disbanded: Boolean,
    val version: String,
    val metadataEncryptPubkey: String,
    val createdAt: Long,
    val burnAfterRead: BurnTTLConfig?
) {

    private fun getValue(key: String): String? {
        return encryptedMetadata?.filter { it[0] == key }?.getOrNull(0)?.getOrNull(1)
    }

    private fun decrypt(content: String, genPriKey: String?): String? {
        if (genPriKey == null) return ""
        if (content.isEmpty()) return ""
        return Nip44v2.decrypt(content, genPriKey, metadataEncryptPubkey)
    }

    fun getName(genPriKey: String?): String? {
        return decrypt(getValue("name") ?: "", genPriKey)
    }

    fun getPicture(genPriKey: String?): String? {
        return decrypt(getValue("picture") ?: "", genPriKey)
    }

    fun getNotice(genPriKey: String?): String? {
        return decrypt(getValue("notice") ?: "", genPriKey)
    }

}

data class GroupMetadataUpdateRes(
    val groupId: String,
    val versionNumber: GroupVersion,
    val metadata: GroupMetaDataContentRes
)

data class GroupVersion(
    val memberVer: Long,
    val genkeyVer: Long,
    val metadataVer: Long,
)

data class ModifyGroupAdminRes(
    val versionNumber: GroupVersion,
    val groupId: String,
    val adminList: List<String>,
)

data class GroupGenkeyLatestRes(
    val index: String?,
    val genkeyList: List<GroupGenkeyResItem>
)

data class GroupGenkeyResItem(
    val groupId: String,
    val encryptedKey: String,
    val encryptPubkey: String,
    val genkeyVer: Long
)

data class GroupMetadataLatestRes(
    val index: String?,
    val metadataList: List<GroupMetadataResItem>
)

data class GroupMetadataResItem(
    val versionNumber: GroupVersion,
    val groupId: String,
    val owner: String,
    val metadata: GroupMetaDataContentRes,
    val adminList: List<String>?,
)

data class GroupMemberLatestRes(
    val index: String?,
    val memberList: List<GroupMemberResItem>
)

data class GroupMemberResItem(
    val groupId: String,
    val action: String,
    val sortId: Long,
    val pubkey: String,
    val memberVer: Long,
    /**
     * A value of unhandled means the group key was rotated and a manager needs to rotate genkey
     */
    val status: String?,
    /**
     * User's group nickname
     */
    val alias: String?,
    /**
     * User role
     * owner
     * admin
     * null means a regular member
     */
    val role: String?
)

enum class GroupMemberResRole(val role: String) {
    ADMIN("admin"),
    OWNER("owner");

    companion object {
        fun getRole(role: String?): GroupMemberResRole? {
            return entries.find { it.role == role }
        }
    }
}

enum class GroupMemberAction(val action: String) {

    JOIN("join"),
    LEFT("left"),
    ALIAS_RENAME("aliasRename"),
    CHANGE("change");

    companion object {
        fun getAction(action: String): GroupMemberAction? {
            return entries.find { it.action == action }
        }
    }
}

enum class GroupMemberStatus(val status: String) {

    UNHANDLED("unhandled");

    companion object {
        fun getStatus(status: String?): GroupMemberStatus? {
            return entries.find { it.status == status }
        }
    }
}

data class JoinGroupRes(
    val state: String,
    val versionNumber: GroupVersion?,
    val groupId: String?,
    val genkey: MemberGenKey?,
    val owner: String?,
    val metadata: GroupMetaDataContentRes?,
    val adminList: List<String>?,
)

data class UploadJoinKeyRes(
    val versionNumber: GroupVersion,
    val groupId: String
)

data class GroupMemberAddMemberRes(
    val versionNumber: VersionNumberReq,
    val groupId: String,
    val memberList: List<GroupMemberRes>
)

data class JoinRequestsRes(
    val page: Int,
    val pageSize: Int,
    val hasMore: Boolean,
    val list: List<JoinRequestData>
)

data class JoinRequestData(
    val groupId: String,
    val applicantPubkey: String,
    val applicationAt: Long,
) {
    var isSelected: Boolean = false
    var name: String? = null
    var picture: String? = null
}

data class GroupMemberAliasRes(
    val versionNumber: VersionNumberReq?,
    val groupId: String,
    val memberList: List<GroupMemberAliasItem>
)

data class GroupMemberAliasItem(val sortId: Long, val pubkey: String, val alias: String)

data class GroupDisbandRes(
    val versionNumber: VersionNumberReq?,
    val groupId: String,
    val owner: String,
    val disbanded: Boolean,
    val disbandedAt: Long,
)

data class UnUpgradeGroupRes(val genkeyList: List<UnUpgradeGroupResItem>)

data class UnUpgradeGroupResItem(
    val groupId: String,
    val encryptedKey: String,
    val encryptPubkey: String,
    val genkeyVer: Long,
    val metadataEvent: Event,
    val metadataEncryptedKey: String,
    val metadataEncryptPubkey: String,
)

data class UpgradeGroupRes(
    val upgradeResult: String,
    val successList: List<String>,
    val failedList: List<String>
)

data class GroupOwnerTransferRes(
    val versionNumber: VersionNumberReq?,
    val groupId: String,
    var applyId: String,
    val targetPubkey: String,
    val expiredAt: Long,
    val status: String,
)

enum class GroupOwnerTransferStatus(val status: String) {
    PENDING("pending"),
    ACCEPTED("accepted"),
    REJECTED("rejected"),
    EXPIRED("expired"),
    CANCELED("canceled");

    companion object {
        fun getStatus(status: String?): GroupOwnerTransferStatus? {
            return GroupOwnerTransferStatus.entries.find { it.status == status }
        }
    }
}

data class GroupOwnerTransferApplyRes(
    val versionNumber: GroupVersion?,
    val groupId: String?,
    val owner: String?,
    val metadata: GroupMetaDataContentRes?,
    val genkey: MemberGenKey?,
)

data class GroupSyncDataRes(
    val versionNumber: GroupVersion,
    val groupId: String,
    val owner: String?,
    val metadata: GroupMetaDataContentRes?,
    val genkeyList: List<GroupGenkeySyncResItem>?,
    val memberList: List<GroupMemberResItem>?,
    val adminList: List<String>?,
)

data class GroupGenkeySyncResItem(
    val encryptedKey: String,
    val encryptPubkey: String,
    val genkeyVer: Long
) {
    var groupId: String? = null
}

data class GroupNoticeRes(val notices: List<GroupNoticeItem>)

data class GroupNoticeItem(
    val noticeId: String,
    val noticeType: String,
    val content: GroupOwnerTransferItem
)

@Parcelize
data class GroupOwnerTransferItem(
    val groupId: String,
    val applyId: String,
    val fromOwnerPubkey: String,
    val toOwnerPubkey: String,
    var status: String,
    val createdAt: Long,
    val expiredAt: Long?,
    ) : Parcelable {
    var groupName: String? = null
    var picture: String? = null
    var hint: String? = null
    var statusTxt: String? = null
}