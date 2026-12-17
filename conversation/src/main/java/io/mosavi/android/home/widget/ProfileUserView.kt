package io.mosavi.android.home.widget

import android.content.Context
import android.util.AttributeSet
import android.view.LayoutInflater
import android.widget.LinearLayout
import coil.load
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.util.avatar
import io.mosavi.android.base.util.invisible
import io.mosavi.android.base.util.setOnSingleClickListener
import io.mosavi.android.home.databinding.LayoutProfileUserBinding
import io.mosavi.android.home.model.ProfileItemAvatarType
import io.mosavi.android.home.model.ProfileItemUser
import io.mosavi.android.resource.R
import io.mosavi.android.sdk.nostr.model.ConversationRoomType
import io.mosavi.android.sdk.repo.normal.ChannelMetadataRepo
import io.mosavi.android.sdk.repo.normal.GroupMemberRepo
import io.mosavi.android.sdk.util.RemoteConfigUtils
import com.hjq.toast.Toaster
import com.xiaojinzi.component.impl.Router

class ProfileUserView(context: Context, attrs: AttributeSet? = null) :
    LinearLayout(context, attrs) {

    private var binding = LayoutProfileUserBinding.inflate(LayoutInflater.from(context), this)

    init {
        orientation = VERTICAL
    }

    fun setData(
        chatType: Int, id: String, user: ProfileItemUser
    ) {
        binding.profileUserName.text = ""
        when (user.type) {
            ProfileItemAvatarType.USER -> {
                binding.profileUserName.text = user.name
                binding.profileUserAvatar.avatar(user.pubkey, user.avatar)
                setOnSingleClickListener {
                    Router.with(context).host(RouterMap.Contact.HOST)
                        .path(RouterMap.Contact.Profile.PATH)
                        .putString(RouterMap.Contact.Profile.Params.PUBKEY, user.pubkey).forward()
                }
            }

            ProfileItemAvatarType.ADMIN_ADD, ProfileItemAvatarType.MEMBER_ADD -> {
                binding.profileUserAvatar.load(R.drawable.ic_conversation_profile_add)
                binding.profileUserAvatar.setBackgroundResource(R.drawable.bg_conversation_profile_add)
                setOnSingleClickListener {
                    val action = when (chatType) {

                        ConversationRoomType.PRIVATE.value -> {
                            RouterMap.Contact.Select.SelectAction.GROUP_CREATE
                        }

                        ConversationRoomType.PRIVATE_GROUP.value -> {
                            if (user.type == ProfileItemAvatarType.MEMBER_ADD) {
                                RouterMap.Contact.Select.SelectAction.GROUP_MEMBER_ADD_MEMBER
                            } else {
                                RouterMap.Contact.Select.SelectAction.GROUP_ADD_MEMBER
                            }
                        }

                        ConversationRoomType.CHANNEL.value -> {
                            if (user.isHidden) {
                                Toaster.show(io.mosavi.android.home.R.string.channel_invisible_restricted_action_toast)
                                return@setOnSingleClickListener
                            }
                            if ((ChannelMetadataRepo.instance.query(id)?.memberCount
                                    ?: 0) >= RemoteConfigUtils.getChatConfig().maxChannelMemberCount
                            ) {
                                Toaster.show(io.mosavi.android.home.R.string.channel_member_count_limit_reached_toast)
                                return@setOnSingleClickListener
                            }
                            RouterMap.Contact.Select.SelectAction.CHANNEL_ADD_MEMBER
                        }

                        else -> {
                            ""
                        }
                    }
                    Router.with(context).host(RouterMap.Contact.HOST)
                        .path(RouterMap.Contact.Select.PATH).putInt(
                            RouterMap.Contact.Select.Params.TYPE,
                            RouterMap.Contact.Select.Type.SELECT_MULTI
                        ).putString(RouterMap.Contact.Select.Params.GROUP_ID, id).putString(
                            RouterMap.Contact.Select.Params.ACTION, action
                        ).putStringArray(
                            RouterMap.Contact.Select.Params.SELECTED_PUBKEYS, getGroupMembers(id)
                        ).forward()
                }
            }

            ProfileItemAvatarType.MINUS -> {
                binding.profileUserAvatar.load(R.drawable.ic_conversation_profile_minus)
                binding.profileUserAvatar.setBackgroundResource(R.drawable.bg_conversation_profile_add)
                setOnSingleClickListener {
                    when (chatType) {
                        ConversationRoomType.PRIVATE.value -> {

                        }

                        ConversationRoomType.PRIVATE_GROUP.value -> {
                            Router.with(context).host(RouterMap.Contact.HOST)
                                .path(RouterMap.Contact.Select.PATH).putInt(
                                    RouterMap.Contact.Select.Params.TYPE,
                                    RouterMap.Contact.Select.Type.SELECT_MULTI
                                ).putString(RouterMap.Contact.Select.Params.GROUP_ID, id).putString(
                                    RouterMap.Contact.Select.Params.ACTION,
                                    RouterMap.Contact.Select.SelectAction.GROUP_MINUS_MEMBER
                                ).forward()
                        }

                        ConversationRoomType.CHANNEL.value -> {
                            Router.with(context)
                                .host(RouterMap.Contact.HOST)
                                .path(RouterMap.Contact.Channel.MemberEdit.PATH)
                                .putString(
                                    RouterMap.Contact.Channel.MemberEdit.Params.CHANNEL_ID,
                                    id
                                )
                                .putString(
                                    RouterMap.Contact.Channel.MemberEdit.Params.ACTION,
                                    RouterMap.Contact.Channel.MemberEdit.Action.REMOVE_MEMBER,
                                )
                                .forward()
                        }

                        else -> {

                        }
                    }
                }
            }

            ProfileItemAvatarType.SHARE -> {
                binding.profileUserAvatar.load(R.drawable.ic_conversation_profile_share)
                binding.profileUserAvatar.setBackgroundResource(R.drawable.bg_conversation_profile_add)
                setOnSingleClickListener {
                    Router.with(context).host(RouterMap.Contact.HOST)
                        .path(RouterMap.Contact.Select.PATH).putInt(
                            RouterMap.Contact.Select.Params.TYPE,
                            RouterMap.Contact.Select.Type.SELECT_SINGLE
                        ).putString(RouterMap.Contact.Select.Params.GROUP_ID, id).putString(
                            RouterMap.Contact.Select.Params.ACTION,
                            RouterMap.Contact.Select.SelectAction.GROUP_MEMBER_SHARE
                        ).putString(
                            RouterMap.Contact.Select.Params.SOURCE_PUBKEY,
                            UserManager.getCurrentUserProfile()?.pubkey
                        ).forward()
                }
            }
        }
    }

    private fun getGroupMembers(id: String): Array<String> {
        return GroupMemberRepo.instance.querySync(id)?.mapNotNull { it.pubkey }?.toTypedArray()
            ?: emptyArray()
    }

    fun clear() {
        invisible()
        binding.profileUserAvatar.setImageDrawable(null)
        binding.profileUserAvatar.background = null
        binding.profileUserName.text = ""
        setOnClickListener(null)
    }
}