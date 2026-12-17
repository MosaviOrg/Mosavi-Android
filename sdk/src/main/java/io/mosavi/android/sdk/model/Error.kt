package io.mosavi.android.sdk.model

import androidx.annotation.StringRes
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.R
import io.mosavi.android.sdk.net.http.ApiHttpException

fun getStr(@StringRes strRes: Int?): String {
    if (strRes == null || strRes == 0) {
        return ""
    }
    return try {
        MossSDK.getCurrentActivity()?.getString(strRes) ?: MossSDK.getContext().getString(strRes)
    } catch (e: Exception) {
        MossSDK.getContext().getString(strRes)
    }
}

fun getStr(@StringRes strRes: Int?, vararg formatArgs: Any): String {
    if (strRes == null || strRes == 0) {
        return ""
    }
    return try {
        MossSDK.getCurrentActivity()?.getString(strRes, *formatArgs)
            ?: MossSDK.getContext().getString(strRes, *formatArgs)
    } catch (e: Exception) {
        try {
            MossSDK.getContext().getString(strRes, *formatArgs)
        } catch (e: Exception) {
            ""
        }
    }
}

fun getStringByKey(key: String, placeHolder: String = ""): String {
    val resId = MossSDK.getContext().resources.getIdentifier(
        key, "string", MossSDK.getContext().packageName
    )
    return if (resId != 0) {
        getStr(resId)
    } else {
        placeHolder
    }
}

/**
 * [0,100]
 */
object MossError {
    object InternalError : UiError(1, getStr(R.string.toast_network_error))
    object PrivateKeyError : UiError(2, "Private key Error")
    object NotFoundActiveUserError : UiError(3, "Not fount active user Error")
}

/**
 * Database errors (100,300]
 */
object DBError {
    class DBError : UiError(100, "db error")
    class NotFoundError : UiError(101, "data not found")

}

/**
 * API errors (300,500]
 */

object ApiError {

    /**
     * Group member limit reached.
     */
    const val GROUP_JOIN_MEMBERS_LIMIT_ERROR = 6611

    /**
     * Group version number mismatch
     */
    const val GROUP_VERSION_MISMATCH_ERROR = 6621

    /**
     * Group member count mismatch
     */
    const val GROUP_MEMBER_MISMATCH_ERROR = 6626

    /**
     * App version too old
     */
    const val APP_VERSION_TOO_OLD_ERROR = 6405

    /**
     * Group does not exist
     */
    const val GROUP_NOT_FOUND_ERROR = 6601

    /**
     * Group already exists
     */
    const val GROUP_ALREADY_EXISTS_ERROR = 6602

    /**
     * Member does not exist
     */
    const val GROUP_MEMBER_NOT_FOUND_ERROR = 6603

    /**
     * Insufficient group permissions
     */
    const val GROUP_PERMISSION_DENIED = 6604

    /**
     * Only the group owner can perform this action
     */
    const val GROUP_NOT_GROUP_OWNER_ERROR = 6606

    /**
     * Join request does not exist
     */
    const val GROUP_JOIN_REQUEST_NOT_FOUND_ERROR = 6607

    /**
     * Join request has expired
     */
    const val GROUP_JOIN_REQUEST_EXPIRED_ERROR = 6610

    /**
     * Group has been disbanded
     */
    const val GROUP_ALREADY_DISBANDED_ERROR = 6612

    /**
     * Admin count limit exceeded
     */
    const val GROUP_ADMIN_LIMIT_EXCEEDED_ERROR = 6614

    /**
     * User's joined-group limit exceeded
     */
    const val GROUP_USER_GROUP_LIMIT_EXCEEDED_ERROR = 6615

    /**
     * User's owned-group limit exceeded
     */
    const val GROUP_USER_OWNED_GROUP_LIMIT_EXCEEDED_ERROR = 6616

    /**
     * User's managed-group limit exceeded
     */
    const val GROUP_USER_ADMIN_GROUP_LIMIT_EXCEEDED_ERROR = 6617

    /**
     * Group name too long
     */
    const val GROUP_NAME_TOO_LONG_ERROR = 6618

    /**
     * Group announcement too long
     */
    const val GROUP_NOTICE_TOO_LONG_ERROR = 6619

    /**
     * Member nickname too long
     */
    const val GROUP_MEMBER_ALIAS_TOO_LONG_ERROR = 6620

    /**
     * Group batch operation count exceeds the limit
     */
    const val GROUP_BATCH_SIZE_LIMIT_EXCEEDED_ERROR = 6625

    /**
     * An ownership transfer is already pending; duplicate request by the owner
     */
    const val GROUP_OWNER_TRANSFER_REPEAT_ERROR = 6628

    /**
     * This group transfer invitation is no longer valid
     */
    const val GROUP_OWNER_TRANSFER_INVALIDATE_ERROR = 6629

    /**
     * Invalid group request parameters
     */
    const val GROUP_REQUEST_PARAMS_ERROR = 6400

    /**
     * Feedback submission required
     */
    const val NEED_SUBMIT_FEEDBACK_ERROR = 6409

    /**
     * Channel inbox session expired error code: the server Redis session is invalid; resend the full body to rebuild the session.
     */
    const val CHAT_INBOX_SESSION_EXPIRED = 6703

    /**
     * Network timeout (local error code, not issued by the server). Split out from the generic network error -1
     * so callers can identify "request outcome unknown" cases; see NetworkTimeoutError.
     */
    const val NETWORK_TIMEOUT_ERROR = -2

    /**
     * This channel transfer invitation is no longer valid
     */
    const val CHANNEL_OWNER_TRANSFER_INVALIDATE_ERROR = 7608


    class NetworkError : UiError(-1, getStr(R.string.toast_network_error))

    /**
     * Network timeout. Separated from the generic -1 network error because a timeout means the request outcome is unknown:
     * the server may have processed it successfully, so callers need special handling (e.g. discard the idempotency key requestId after an order-creation timeout).
     */
    class NetworkTimeoutError :
        UiError(NETWORK_TIMEOUT_ERROR, getStr(R.string.universal_network_unstable_tip))

    class CommonServerError(code: Int, msg: String) : UiError(code, msg)

    class GroupJoinMembersLimitError :
        UiError(
            GROUP_JOIN_MEMBERS_LIMIT_ERROR,
            getStr(R.string.group_error_member_limit_reached_toast) + GROUP_JOIN_MEMBERS_LIMIT_ERROR
        )

    class GroupVersionMismatchError :
        UiError(
            GROUP_VERSION_MISMATCH_ERROR,
            getStr(R.string.group_error_version_mismatch_data_toast) + GROUP_VERSION_MISMATCH_ERROR
        )

    class GroupMemberMismatchError :
        UiError(
            GROUP_MEMBER_MISMATCH_ERROR,
            getStr(R.string.group_error_group_member_count_mismatch_toast) + GROUP_MEMBER_MISMATCH_ERROR
        )

    class GroupPermissionDeniedError :
        UiError(
            GROUP_PERMISSION_DENIED,
            getStr(R.string.group_error_no_permission_toast) + GROUP_PERMISSION_DENIED
        )

    class GroupNotFoundError :
        UiError(
            GROUP_NOT_FOUND_ERROR,
            getStr(R.string.group_error_group_not_found_toast) + GROUP_NOT_FOUND_ERROR
        )

    class GroupAlreadyExistsError :
        UiError(
            GROUP_ALREADY_EXISTS_ERROR,
            getStr(R.string.group_error_group_already_exists_toast) + GROUP_ALREADY_EXISTS_ERROR
        )

    class GroupMemberNotFoundError :
        UiError(
            GROUP_MEMBER_NOT_FOUND_ERROR,
            getStr(R.string.group_member_not_in_group_or_channel_toast) + GROUP_MEMBER_NOT_FOUND_ERROR
        )

    class GroupNotGroupOwnerError :
        UiError(
            GROUP_NOT_GROUP_OWNER_ERROR,
            getStr(R.string.group_error_owner_permission_required_toast) + GROUP_NOT_GROUP_OWNER_ERROR
        )

    class GroupAlreadyDisbandedError :
        UiError(
            GROUP_ALREADY_DISBANDED_ERROR,
            getStr(R.string.group_error_group_disbanded_toast) + GROUP_ALREADY_DISBANDED_ERROR
        )

    class GroupJoinRequestNotFoundError :
        UiError(
            GROUP_JOIN_REQUEST_NOT_FOUND_ERROR,
            getStr(R.string.group_error_join_request_not_found_toast) + GROUP_JOIN_REQUEST_NOT_FOUND_ERROR
        )

    class GroupJoinRequestExpiredError :
        UiError(
            GROUP_JOIN_REQUEST_EXPIRED_ERROR,
            getStr(R.string.group_error_join_request_expired_toast) + GROUP_JOIN_REQUEST_EXPIRED_ERROR
        )

    class GroupAdminLimitExceededError :
        UiError(
            GROUP_ADMIN_LIMIT_EXCEEDED_ERROR,
            getStr(R.string.group_error_admin_limit_reached_toast) + GROUP_ADMIN_LIMIT_EXCEEDED_ERROR
        )

    class GroupUserGroupLimitExceededError :
        UiError(
            GROUP_USER_GROUP_LIMIT_EXCEEDED_ERROR,
            getStr(R.string.group_error_joined_group_limit_reached_toast) + GROUP_USER_GROUP_LIMIT_EXCEEDED_ERROR
        )

    class GroupUserOwnedGroupLimitExceededError :
        UiError(
            GROUP_USER_OWNED_GROUP_LIMIT_EXCEEDED_ERROR,
            getStr(R.string.group_error_owned_group_limit_reached_toast) + GROUP_USER_OWNED_GROUP_LIMIT_EXCEEDED_ERROR
        )

    class GroupUserAdminGroupLimitExceededError :
        UiError(
            GROUP_USER_ADMIN_GROUP_LIMIT_EXCEEDED_ERROR,
            getStr(R.string.group_error_admin_role_limit_reached_toast) + GROUP_USER_ADMIN_GROUP_LIMIT_EXCEEDED_ERROR
        )

    class GroupNameTooLongError :
        UiError(
            GROUP_NAME_TOO_LONG_ERROR,
            getStr(R.string.group_error_group_name_too_long_toast) + GROUP_NAME_TOO_LONG_ERROR
        )

    class GroupNoticeTooLongError :
        UiError(
            GROUP_NOTICE_TOO_LONG_ERROR,
            getStr(R.string.group_error_announcement_too_long_toast) + GROUP_NOTICE_TOO_LONG_ERROR
        )

    class GroupMemberAliasTooLongError :
        UiError(
            GROUP_MEMBER_ALIAS_TOO_LONG_ERROR,
            getStr(R.string.group_error_member_group_nickname_too_long_toast) + GROUP_MEMBER_ALIAS_TOO_LONG_ERROR
        )

    class GroupBatchSizeLimitExceededError :
        UiError(
            GROUP_BATCH_SIZE_LIMIT_EXCEEDED_ERROR,
            getStr(R.string.group_error_batch_operation_limit_exceeded_toast) + GROUP_BATCH_SIZE_LIMIT_EXCEEDED_ERROR
        )

    class GroupRequestParamsError :
        UiError(
            GROUP_REQUEST_PARAMS_ERROR,
            getStr(R.string.universal_fallback_action_failed_with_error_code_tip) + GROUP_REQUEST_PARAMS_ERROR
        )

    class GroupOwnerTransferRepeatError :
        UiError(
            GROUP_OWNER_TRANSFER_REPEAT_ERROR,
            getStr(R.string.group_transfer_ownership_invitation_duplicate_request_toast) + GROUP_OWNER_TRANSFER_REPEAT_ERROR
        )

    class GroupOwnerTransferInvalidateError :
        UiError(
            GROUP_OWNER_TRANSFER_INVALIDATE_ERROR,
            getStr(R.string.group_transfer_invite_unavailable_toast) + GROUP_OWNER_TRANSFER_INVALIDATE_ERROR
        )

    class NeedSubmitFeedbackError : UiError(
        NEED_SUBMIT_FEEDBACK_ERROR,
        getStr(R.string.universal_service_error_submit_feedback_toast) + NEED_SUBMIT_FEEDBACK_ERROR
    )

    class ChatInboxSessionExpiredError : UiError(
        CHAT_INBOX_SESSION_EXPIRED,
        getStr(R.string.toast_network_error)
    )

    fun convert(code: Int, message: String): UiError {
        if (code > 7000) {
            // Channel service error codes above 7000: use the message returned by the backend directly
            return CommonServerError(
                code, "${getStr(R.string.universal_server_error_generic_tip)}$code\n$message"
            )
        }
        return when (code) {
            GROUP_JOIN_MEMBERS_LIMIT_ERROR -> GroupJoinMembersLimitError()
            GROUP_VERSION_MISMATCH_ERROR -> GroupVersionMismatchError()
            GROUP_PERMISSION_DENIED -> GroupPermissionDeniedError()
            GROUP_MEMBER_MISMATCH_ERROR -> GroupMemberMismatchError()
            GROUP_NOT_FOUND_ERROR -> GroupNotFoundError()
            GROUP_ALREADY_EXISTS_ERROR -> GroupAlreadyExistsError()
            GROUP_MEMBER_NOT_FOUND_ERROR -> GroupMemberNotFoundError()
            GROUP_NOT_GROUP_OWNER_ERROR -> GroupNotGroupOwnerError()
            GROUP_ALREADY_DISBANDED_ERROR -> GroupAlreadyDisbandedError()
            GROUP_JOIN_REQUEST_NOT_FOUND_ERROR -> GroupJoinRequestNotFoundError()
            GROUP_JOIN_REQUEST_EXPIRED_ERROR -> GroupJoinRequestExpiredError()
            GROUP_ADMIN_LIMIT_EXCEEDED_ERROR -> GroupAdminLimitExceededError()
            GROUP_USER_GROUP_LIMIT_EXCEEDED_ERROR -> GroupUserGroupLimitExceededError()
            GROUP_USER_OWNED_GROUP_LIMIT_EXCEEDED_ERROR -> GroupUserOwnedGroupLimitExceededError()
            GROUP_USER_ADMIN_GROUP_LIMIT_EXCEEDED_ERROR -> GroupUserAdminGroupLimitExceededError()
            GROUP_NAME_TOO_LONG_ERROR -> GroupNameTooLongError()
            GROUP_NOTICE_TOO_LONG_ERROR -> GroupNoticeTooLongError()
            GROUP_MEMBER_ALIAS_TOO_LONG_ERROR -> GroupMemberAliasTooLongError()
            GROUP_BATCH_SIZE_LIMIT_EXCEEDED_ERROR -> GroupBatchSizeLimitExceededError()
            GROUP_REQUEST_PARAMS_ERROR -> GroupRequestParamsError()
            GROUP_OWNER_TRANSFER_REPEAT_ERROR -> GroupOwnerTransferRepeatError()
            GROUP_OWNER_TRANSFER_INVALIDATE_ERROR -> GroupOwnerTransferInvalidateError()
            NEED_SUBMIT_FEEDBACK_ERROR -> NeedSubmitFeedbackError()
            CHAT_INBOX_SESSION_EXPIRED -> ChatInboxSessionExpiredError()
            -1 -> NetworkError()
            NETWORK_TIMEOUT_ERROR -> NetworkTimeoutError()
            else -> CommonServerError(
                code, "${getStr(R.string.universal_server_error_generic_tip)}$code"
            )
        }
    }

    fun convert(error: ApiHttpException): UiError {
        return convert(error.code, error.message)
    }
}

/**
 * Nostr errors (500,800]
 */
object NostrError {
    class DeletedAccountError : UiError(500, getStr(R.string.sign_in_invalid_account_delete))

}
