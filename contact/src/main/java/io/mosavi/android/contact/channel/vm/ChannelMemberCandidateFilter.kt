package io.mosavi.android.contact.channel.vm

import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.sdk.model.res.ChannelMemberRes
import io.mosavi.android.sdk.model.res.ChannelMemberRoleRes
import io.mosavi.android.sdk.model.schema.ChannelMemberRole
import io.mosavi.android.sdk.repo.normal.ChannelMemberRepo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Shared per-action configuration for filtering candidates in channel member "selection lists".
 *
 * The edit page [ChannelMemberEditVM] and the search page [ChannelMemberSearchVM] share the same rules so candidates are consistent.
 * To add a filter dimension, just register the action in the sets below and both pages pick it up.
 */
object ChannelMemberCandidateFilter {

    /** Actions that must exclude "the owner / yourself" (edit operations that can't be applied to yourself or the owner). */
    private val EXCLUDE_OWNER_SELF_ACTIONS = setOf(
        RouterMap.Contact.Channel.MemberEdit.Action.REMOVE_MEMBER,
        RouterMap.Contact.Channel.MemberEdit.Action.ADD_ADMIN,
        RouterMap.Contact.Channel.MemberEdit.Action.TRANSFER_OWNER,
        // Block: the owner can't be blocked; the owner also can't block themselves (they are the sole owner, already covered by excluding the owner role).
        RouterMap.Contact.Channel.MemberEdit.Action.BLACKLIST_MEMBER,
    )

    /** Actions that must exclude "invisible members" (add any future action that should hide invisible members here). */
    private val EXCLUDE_HIDDEN_ACTIONS = setOf(
        RouterMap.Contact.Channel.MemberEdit.Action.ADD_ADMIN,
        // @ mention: invisible members can't be @-mentioned by anyone, so they don't appear in the candidate list.
        RouterMap.Contact.Channel.MemberEdit.Action.MENTION,
        // Transfer ownership: invisible members can't become the owner, so they don't appear in the candidate list.
        RouterMap.Contact.Channel.MemberEdit.Action.TRANSFER_OWNER,
    )

    /**
     * Actions that must exclude "yourself" but **keep the owner**.
     *
     * Difference from [EXCLUDE_OWNER_SELF_ACTIONS]: MENTION allows @-mentioning the owner, just not yourself.
     */
    private val EXCLUDE_SELF_ACTIONS = setOf(
        RouterMap.Contact.Channel.MemberEdit.Action.MENTION,
    )

    /**
     * Filters the candidate member list by the current edit [action] and the viewer's role [viewerRole]. Members matching any exclusion rule are removed.
     *
     * @param members raw candidates (one page or the full list; each is checked individually).
     * @param action action of the current edit session; null means no exclusion rules.
     * @param viewerRole the current user's role in the channel, resolved by [resolveViewerRole]; null disables role-based exclusion.
     */
    fun filter(
        members: List<ChannelMemberRes>,
        action: String?,
        viewerRole: ChannelMemberRoleRes? = null,
    ): List<ChannelMemberRes> {
        val excludeOwnerSelf = action in EXCLUDE_OWNER_SELF_ACTIONS
        val excludeSelf = action in EXCLUDE_SELF_ACTIONS
        val excludeHidden = action in EXCLUDE_HIDDEN_ACTIONS
        // When an admin removes/blocks members, it can't apply to other admins (only the owner can remove/block admins).
        // The list page is already filtered by the server with role=member; this mainly guards the search page (keyword and role are mutually exclusive, so the server doesn't filter by role).
        val excludeAdmins = (
            action == RouterMap.Contact.Channel.MemberEdit.Action.REMOVE_MEMBER ||
                action == RouterMap.Contact.Channel.MemberEdit.Action.BLACKLIST_MEMBER
            ) && viewerRole == ChannelMemberRoleRes.ADMIN
        if (!excludeOwnerSelf && !excludeSelf && !excludeHidden && !excludeAdmins) return members
        val self = UserManager.getCurrentUserProfile()?.pubkey
        return members.filter { m ->
            when {
                excludeOwnerSelf && (m.role == ChannelMemberRoleRes.OWNER || m.pubkey == self) -> false
                excludeSelf && m.pubkey == self -> false
                excludeHidden && m.isHidden -> false
                excludeAdmins && m.role == ChannelMemberRoleRes.ADMIN -> false
                else -> true
            }
        }
    }

    /**
     * Resolves the current user's role in the [channelId] channel (from the local DB). Used to decide request params / candidate filtering by role,
     * e.g. an admin removing members can only remove regular members. Returns null if the current user isn't a member of the channel.
     */
    suspend fun resolveViewerRole(channelId: String): ChannelMemberRoleRes? =
        withContext(Dispatchers.IO) {
            val me = UserManager.getCurrentUserProfile()?.pubkey ?: return@withContext null
            when (ChannelMemberRepo.instance.query(channelId, me)?.role) {
                ChannelMemberRole.OWNER.value -> ChannelMemberRoleRes.OWNER
                ChannelMemberRole.ADMIN.value -> ChannelMemberRoleRes.ADMIN
                ChannelMemberRole.NORMAL.value -> ChannelMemberRoleRes.MEMBER
                else -> null
            }
        }
}
