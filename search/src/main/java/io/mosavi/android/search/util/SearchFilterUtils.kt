package io.mosavi.android.search.util

import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.manager.UserManager

object SearchFilterUtils {

    /**
     * Excludes self, the group owner, and admins
     */

    fun isOtherMember(
        action: String?,
        pubkey: String?,
        owner: String?,
        admins: List<String>?
    ): Boolean {
        return !(action == RouterMap.Contact.Select.SelectAction.GROUP_MINUS_MEMBER
                && (pubkey == UserManager.getCurrentUserProfile()?.pubkey
                || pubkey == owner
                || admins?.contains(pubkey) == true))
    }

    /**
     * Excludes self
     */
    fun isNotMe(
        action: String?,
        pubkey: String?,
        me: String?
    ): Boolean {
        return !((action == RouterMap.Contact.Select.SelectAction.GROUP_MEMBER_CREATE_CALL
                || action == RouterMap.Contact.Select.SelectAction.GROUP_TRANSFER
                || action == RouterMap.Contact.Select.SelectAction.GROUP_MEMBER_MENTION
                || action == RouterMap.Contact.Select.SelectAction.GROUP_MEMBER_ADD_CALL)
                && pubkey == (me ?: UserManager.getCurrentUserProfile()?.pubkey))
    }

}