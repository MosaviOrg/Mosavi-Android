package io.mosavi.android.base.manager

import io.mosavi.android.sdk.nostr.model.ConversationRoomType

class RouterMap {

    object Tab {
        const val TAB_HOME = "home"
        const val TAB_CONTACT = "contact"
        const val TAB_DISCOVER = "discover"
        const val TAB_MY = "my"
    }

    object App {
        const val HOST = "app"
        const val PATH = "/"
    }

    object My {
        const val HOST = "my"
        const val PATH = "/"

        object ProfileInputEdit {
            const val PATH = "/profile-input-edit"

            object Params {
                const val TITLE = "title"
                const val CONTENT = "content"
            }
        }

        object Feedback {
            const val PATH = "/feedback"
        }
    }

    object Login {
        const val HOST = "login"
        const val PATH = "/"

        object Params {
            const val IS_SWITCH_ACCOUNT = "isSwitchAccount"
        }

        object Introduction {
            const val PATH = "/introduction"
        }

        object Signup {
            const val PATH = "/signup"

            object Params {
                const val IS_SWITCH_ACCOUNT = "isSwitchAccount"
            }
        }

        object SwitchAccount {
            const val PATH = "/switch-account"

            object Params {
                const val IS_LOGOUT = "isLogout"

            }
        }
    }

    object ToolKit {
        const val HOST = "toolkit"

    }

    object Contact {
        const val HOST = "contact"
        const val PATH = "/"

        object Profile {
            const val PATH = "/profile"

            object Params {
                const val PUBKEY = "pubkey"
                const val TYPE = "type"
            }

            object Type {
                var NORMAL = ConversationRoomType.PRIVATE.value
                var TEAM = ConversationRoomType.TEAM.value
            }
        }

        object Add {
            const val PATH = "/add"
        }

        object Apply {
            const val PATH = "/apply"

            object Params {
                const val PUBKEY = "pubkey"
            }
        }

        object Group {
            const val PATH = "/group"

            object Params {
                const val GROUP_ID = "groupId"
            }

            object Members {
                const val PATH = "/members"
            }

            object Manage {
                const val PATH = "/manage"
            }

            object Info {
                const val HOST_QR_HOST = "group_apply"
                const val PATH = "/info"

                object Params {
                    const val ACTION = "action"
                    const val GROUP_NAME = "name"
                    const val GROUP_PICTURE = "picture"
                    const val FROM = "from"
                    const val SHARED_PUB_KEY = "sharedPubkey"
                    const val SIG = "sig"
                    const val CREATED_AT = "createdAt"

                    const val VERSION = "version"
                }

                object Action {
                    const val CREATE = "create"
                    const val UPDATE_NAME = "update_name"
                    const val UPDATE_REMARK = "update_remark"
                    const val UPDATE_ALIAS = "update_alias"
                    const val JOIN = "join"

                    const val CHANNEL_UPDATE_REMARK = "channel_update_remark"
                    const val CHANNEL_UPDATE_ALIAS = "channel_update_alias"
                }

                object From {
                    const val CARD = "card"
                }
            }

            object Notice {
                const val PATH = "/notice"

                object Params {
                    const val CHAT_TYPE = "chatType"
                }
            }

            object Transfer {
                const val PATH = "/transfer"
            }

            object Admins {
                const val PATH = "/admins"
            }

            object JoinRequest {
                const val PATH = "/joinRequest"
            }
        }

        object Select {
            const val PATH = "/select"

            object Params {
                const val SOURCE_PUBKEY = "sourcePubkey"
                const val TYPE = "type"
                const val SELECTED_PUBKEYS = "selectedPubkeys"
                const val GROUP_ID = "groupId"
                const val ACTION = "selectAction"
                const val SHARE_TEXT = "shareText"
                const val SHARE_URIS = "shareUris"
            }

            object Type {
                const val NORMAL = 0
                const val SELECT_SINGLE = 1
                const val BLOCK = 2
                const val SELECT_MULTI = 3
                const val GROUPS = 4
            }

            object SelectAction {
                // Group-related
                const val GROUP_CREATE = "group_create"
                const val GROUP_ADD_MEMBER = "group_add_member"
                const val GROUP_MINUS_MEMBER = "group_minus_member"
                const val GROUP_MEMBER_MENTION = "group_member_mention"
                const val GROUP_MEMBER_SHARE = "group_member_share"
                const val GROUP_MEMBER_ADD_MEMBER = "group_member_add_member"
                const val GROUP_MEMBER_CREATE_CALL = "group_member_create_call"
                const val GROUP_MEMBER_ADD_CALL = "group_member_add_call"
                const val GROUP_TRANSFER = "group_transfer"
                const val GROUP_ADD_ADMIN = "group_add_admin"

                // Sharing-related
                const val SHARE_ROOM = "share_room"
                const val SHARE_CONTACT_ROOM = "share_contact_room"
                const val SHARE_GROUP_ROOM = "share_group_room"
                const val SHARE_CHANNEL_ROOM = "share_channel_room"

                // Other
                const val CONTACT_CARD_SHARE = "contact_card_share"
                const val IN_APP_FORWARD = "in_app_forward"

                // Channels
                const val CHANNEL_ADD_MEMBER = "channel_add_member"
            }

        }

        object Block {
            const val PATH = "/block"

        }

        object Channel {
            const val HOST = "channel"
            private const val CHANNEL_PATH = "/${HOST}"

            object Params {
                const val CHANNEL_ID = "channelId"
                const val CHANNEL_METADATA = "metadata"
            }

            object Admin {
                const val PATH = "${CHANNEL_PATH}/admin"
            }

            object Transfer {
                const val PATH = "${CHANNEL_PATH}/owner_transfer"
            }

            object Member {
                const val PATH = "${CHANNEL_PATH}/member"
            }

            object Blacklist {
                const val PATH = "${CHANNEL_PATH}/blacklist"

                object Params {
                    const val CHANNEL_ID = "channelId"
                }
            }

            object MemberSearch {
                const val PATH = "${CHANNEL_PATH}/member/search"

                object Params {
                    const val CHANNEL_ID = "channelId"

                    /** Whether in ChannelMemberEdit session embedded mode (true shows multi-select + bottom bar). */
                    const val EDIT_MODE = "editMode"

                    /** Search scope, see [Scope]; defaults to [Scope.MEMBER] (channel member search, `GET /v1/channels/{channelId}/members/search`). */
                    const val SCOPE = "scope"
                }

                /** Search scope: member search (`GET /v1/channels/{channelId}/members/search`) / blocklist search (`GET /v1/channels/{channelId}/blacklist/search`). */
                object Scope {
                    const val MEMBER = "member"
                    const val BLACKLIST = "blacklist"
                }
            }

            object MemberEdit {
                const val PATH = "${CHANNEL_PATH}/member/edit"

                object Params {
                    const val CHANNEL_ID = "channelId"
                    const val ACTION = "action"

                    /**
                     * Result for the MENTION scenario: array of selected members' pubkeys.
                     * When "@everyone" is chosen, it's the single element `[GROUP_MENTION_ALL_KEY]`.
                     */
                    const val SELECTED_PUBKEYS = "selectedPubkeys"

                    /**
                     * Result for the MENTION scenario: array of display names matching SELECTED_PUBKEYS one-to-one.
                     * Channel members may not be in the local DB, so names are returned with the result and the caller needn't look them up.
                     * Not needed when "@everyone" is chosen (the caller builds the name from a string resource).
                     */
                    const val SELECTED_NAMES = "selectedNames"
                }

                object Action {
                    /** Remove members (without blocking). */
                    const val REMOVE_MEMBER = "remove_member"

                    /** Block members: pick people from the member list to add to the channel blocklist (`POST /v1/channels/{channelId}/blacklist`). */
                    const val BLACKLIST_MEMBER = "blacklist_member"

                    /** Unblock: pick people from the channel blocklist (`GET /v1/channels/{channelId}/blacklist`) to remove (`POST /v1/channels/{channelId}/blacklist/remove`). */
                    const val REMOVE_BLACKLIST = "remove_blacklist"

                    /** Add admins (not implemented in this phase). */
                    const val ADD_ADMIN = "add_admin"

                    /** Transfer channel ownership: single-select the recipient from the member list (excluding the current owner). */
                    const val TRANSFER_OWNER = "transfer_owner"

                    /**
                     * Mention a member (triggered by typing `@`): single-select one member from the member list (excluding hidden members and yourself);
                     * tapping calls `setResult` with [Params.SELECTED_PUBKEYS] + [Params.SELECTED_NAMES] and finishes.
                     * The channel owner / admins can also choose "everyone" (returns GROUP_MENTION_ALL_KEY).
                     */
                    const val MENTION = "mention"
                }
            }
        }

    }

    object Conversation {
        const val HOST = "conversation"

        object Detail {
            const val PATH = "/"

            object Params {
                const val PUBKEY = "pubkey"

                const val TYPE = "type"

                /**
                 * Target message id
                 */
                const val MSG_ID = "msgId"
            }

            object Type {
                var NORMAL = ConversationRoomType.PRIVATE.value
                var GROUP = ConversationRoomType.PRIVATE_GROUP.value
                var TEAM = ConversationRoomType.TEAM.value
                var CHANNEL = ConversationRoomType.CHANNEL.value
            }
        }
    }

    object Call {
        const val HOST = "call"
        const val PATH = "/"

        object Params {
            const val PUBKEY = "pubkey"
            const val TYPE = "type"

            /** Passed when the callee enters from a notification / full-screen Intent; absent when the caller enters (the call isn't set up yet). */
            const val CALL_ID = "callId"
            const val ACTION = "action"
            const val IS_CALLER = "isCaller"
        }

        object Group {
            const val PATH = "/group"

            object Params {
                const val GROUP_ID = "groupId"
                const val PUBKEYS = "pubkeys"
                const val IS_OUTGOING = "isOutgoing"
                const val ACTION = "action"
                const val IS_ACTIVE = "isActive"
            }
        }

        object Permission {
            const val PATH = "/permission"

            object Params {
                const val NOT_GRANTED_PERMISSIONS = "notGrantedPermissions"
            }
        }
    }

    object Moments {
        const val HOST = "moments"
        const val PATH = "/"

        object Square {
            const val PATH = "/square"

            object Params {
                const val SOURCE = "source"
            }
        }

        object Create {
            const val PATH = "/create"

            object Params {
                const val MEDIA_LIST = "mediaList"
            }
        }
    }

    object UpgradeChecker {
        const val UPGRADE_CHECKER = "upgrade_checker"
    }
}

object RouterCheckInterceptor {
    /** Permission gate shared by 1v1 and group call routes (see `CallRouteInterceptor`). */
    const val CALL = "call_interceptor"
    const val GROUP_INFO = "group_info_interceptor"
    const val MOMENTS_CREATE = "moments_create_interceptor"
    const val MOMENTS_SQUARE = "moments_square_interceptor"
    const val CHANNEL_INFO_INTERCEPTOR = "channel_info_interceptor"
}
