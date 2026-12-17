package io.mosavi.android.sdk.model.req

import io.mosavi.android.sdk.model.res.GroupVersion
import io.mosavi.android.sdk.nostr.data.nip.Nip44v2
import io.mosavi.android.sdk.nostr.model.BurnTTLConfig
import io.mosavi.android.sdk.nostr.model.Tag

data class GroupCreateReq(
    /**
     * Random 64-char hex string
     */
    val seed: String,
    /**
     * Public key corresponding to encryptedKey
     */
    val genPubkey: String,
    /**
     * Member list, including owner/admins/regular members
     */
    val memberGenkeyList: List<MemberGenKey>,
    /**
     * Group info
     */
    val metadata: GroupMetaDataContentReq,
    /**
     * relay events
     */
    val eventList: List<String>
)

data class MemberGenKey(
    val pubkey: String,
) {

    var encryptedKey: String? = null
    var action: String? = null

    /**
     * @param priKey The owner's private key when creating a group; the admin's private key when an admin adds members
     */
    fun genEncryptKey(content: String, priKey: String) {
        encryptedKey = Nip44v2.encrypt(content, priKey, pubkey)
    }
}

enum class MemberGenKeyAction(val action: String) {
    ADD("add"), REMOVE("remove")
}

data class GroupMetaDataContentReq(
    val requireReview: Boolean,
    val metadataEncryptPubkey: String,
) {
    lateinit var name: String
    var picture: String? = null
    var notice: String? = null
    var encryptedGenkeyWithClientKey: String? = null
    var createdAt: Long? = null
    var isDisbanded: Boolean? = null

    fun genName(n: String, genPriKey: String) {
        name = if (n.isEmpty()) {
            ""
        } else {
            Nip44v2.encrypt(n, genPriKey, metadataEncryptPubkey)
        }
    }

    fun genPicture(p: String?, genPriKey: String) {
        picture = if (p.isNullOrEmpty()) {
            null
        } else {
            Nip44v2.encrypt(p, genPriKey, metadataEncryptPubkey)
        }
    }

    fun genNotice(n: String?, genPriKey: String?) {
        if (genPriKey == null) return
        notice = if (n == null) {
            null
        } else if (n.isEmpty()) {
            ""
        } else {
            Nip44v2.encrypt(n, genPriKey, metadataEncryptPubkey)
        }
    }

}

data class GroupMetadataUpdateReq(
    val versionNumber: VersionNumberReq?,
    val metadataEncryptPubkey: String,
    val eventList: List<String>
) {
    var name: String? = null
    var picture: String? = null
    var notice: String? = null
    var burnAfterRead: BurnTTLConfig? = null
    var requireReview: Boolean? = null
    var encryptedGenkeyWithClientKey: String? = null

    fun genName(n: String, genPriKey: String?) {
        if (genPriKey == null) return
        name = Nip44v2.encrypt(n, genPriKey, metadataEncryptPubkey)
    }

    fun genPicture(p: String?, genPriKey: String?) {
        if (genPriKey == null) return
        picture = if (p.isNullOrEmpty()) {
            null
        } else {
            Nip44v2.encrypt(p, genPriKey, metadataEncryptPubkey)
        }
    }

    fun genNotice(n: String?, genPriKey: String?) {
        if (genPriKey == null) return
        notice = if (n == null) {
            null
        } else if (n.isEmpty()) {
            ""
        } else {
            Nip44v2.encrypt(n, genPriKey, metadataEncryptPubkey)
        }
    }
}

data class ModifyGroupAdminsReq(
    /**
     * Group version info
     */
    val versionNumber: VersionNumberReq?,
    /**
     * Public keys of admins being added or removed
     */
    val adminList: List<String>,
    /**
     * relay events
     */
    val eventList: List<String>
)

data class VersionNumberReq(
    val genkeyVer: Long, val metadataVer: Long, val memberVer: Long
)

data class GroupMemberUpdateReq(
    val versionNumber: VersionNumberReq?,
    val genPubkey: String,
    val memberGenkeyList: List<MemberGenKey>,
    val metadata: GroupMetadataMemberChange,
    val eventList: List<String>
)

data class GroupMetadataMemberChange(
    val encryptedMetadata: List<Tag>,
    val metadataEncryptPubkey: String,
    var requireReview: Boolean?,
    val encryptedGenkeyWithClientKey: String?
)

data class GroupGenkeyLatestReq(
    val groupList: List<GroupGenkeyReqItem>?,
)

data class GroupMetadataLatestReq(val groupList: List<GroupMetadataReqItem>?)

data class GroupBatchReq(
    val requestId: String,
    val index: String?,
)

data class GroupGenkeyReqItem(val groupId: String, val versionNumber: VersionNumberReq)

data class GroupMetadataReqItem(val groupId: String, val versionNumber: GroupMetadataReqVersionItem)

data class GroupMetadataReqVersionItem(val metadataVer: Long)

data class GroupMemberLatestReq(val groupList: List<GroupMemberReqItem>?)

data class GroupMemberReqItem(val groupId: String, val versionNumber: VersionNumberReq)

data class JoinGroupReq(
    /**
     * Sharer's public key
     */
    val sharedPubkey: String,
    /**
     * createdAt: in seconds
     */
    val createdAt: Long,
    /**
     * Signature of sha256(groupId + createdAt) using the sharing member's key
     */
    val sig: String,
    /**
     * Version of the metadata
     */
    val version: String
)

data class UploadJoinKeyReq(
    val versionNumber: GroupVersion,
    val genPubkey: String,
    val memberGenkey: MemberGenKey,
    val eventList: List<String>,
)

data class GroupMemberAddMemberReq(
    val versionNumber: VersionNumberReq?,
    val genPubkey: String,
    val inviteeGenkeyList: List<MemberGenKey>,
    val eventList: List<String>
)

data class GroupMemberQuitReq(
    val versionNumber: VersionNumberReq?,
    val eventList: List<String> = listOf(),
    // Data below is required when an admin leaves the group
    var genPubkey: String? = null,
    var memberGenkeyList: List<MemberGenKey>? = null,
    var metadata: GroupMetadataMemberChange? = null,
)

data class HandleJoinRequestsReq(
    var versionNumber: VersionNumberReq? = null,
    var genPubkey: String? = null,
    var memberGenkeyList: List<MemberGenKey>? = null,
    var metadata: GroupMetadataMemberChange? = null,
    var eventList: List<String>? = null,
    var rejectList: List<String>? = null
)

data class GroupMemberAliasReq(
    val versionNumber: VersionNumberReq?, val alias: String
)

data class GroupDisbandReq(
    val versionNumber: VersionNumberReq?, val eventList: List<String>
)

data class UpgradeGroupReq(
    val groupList: List<UnUpgradeGroupItemReq>,
)

data class UnUpgradeGroupItemReq(
    val groupId: String,
    val seed: String,
    val metadata: GroupMetaDataContentReq,
    val genkeyVer: Long,
)

data class GroupMemberUpdateTask(val groupId: String, val req: GroupMemberUpdateReq)

data class GroupOwnerTransferReq(
    val versionNumber: VersionNumberReq?,
    val targetPubkey: String,
    val ownerSig: String,
    val createdAt: Long
)

data class GroupOwnerTransferApplyReq(
    val versionNumber: VersionNumberReq?,
    val action: String,
) {
    var genPubkey: String? = null
    var memberGenkeyList: List<MemberGenKey>? = null
    var metadata: GroupMetadataMemberChange? = null
    var eventList: List<String>? = null
}

enum class GroupOwnerTransferActionReq(val action: String) {
    ACCEPT("accept"),
    REJECT("reject"),
    CANCEL("cancel");
}

data class GroupSyncDataReq(
    val versionNumber: VersionNumberReq
)

data class GroupNoticeDeleteReq(
    val noticeIds: List<String> = listOf(),
)
