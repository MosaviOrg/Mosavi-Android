package io.mosavi.android.home.adapter

import android.content.Intent
import androidx.recyclerview.widget.RecyclerView
import com.drake.brv.utils.linear
import com.drake.brv.utils.setup
import io.mosavi.android.base.compose.nav.Nav3Launcher
import io.mosavi.android.base.manager.ChannelRoute
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.ui.fragment.AlertDialogFragment
import io.mosavi.android.base.ui.fragment.GroupLeaveFragment
import io.mosavi.android.base.util.gone
import io.mosavi.android.base.util.visible
import io.mosavi.android.home.R
import io.mosavi.android.home.conversation.profile.ConversationDeleteSheetFragment
import io.mosavi.android.home.conversation.profile.ConversationProfileActivity
import io.mosavi.android.home.conversation.profile.GroupNormalAlertUserFragment
import io.mosavi.android.home.conversation.profile.ReportBottomSheetFragment
import io.mosavi.android.home.databinding.RecyclerItemConversationProfileAvatarsBinding
import io.mosavi.android.home.databinding.RecyclerItemConversationProfileCommonBinding
import io.mosavi.android.home.databinding.RecyclerItemConversationProfileDeleteBinding
import io.mosavi.android.home.databinding.RecyclerItemConversationProfileHeightDividerBinding
import io.mosavi.android.home.databinding.RecyclerItemConversationProfileNormalDividerBinding
import io.mosavi.android.home.databinding.RecyclerItemConversationProfileNoticeBinding
import io.mosavi.android.home.databinding.RecyclerItemConversationProfileQrCodeBinding
import io.mosavi.android.home.databinding.RecyclerItemConversationProfileSubCommonBinding
import io.mosavi.android.home.databinding.RecyclerItemConversationProfileUserMoreBinding
import io.mosavi.android.home.model.ProfileItemAction
import io.mosavi.android.home.model.ProfileItemDelete
import io.mosavi.android.home.model.ProfileItemHeightDivider
import io.mosavi.android.home.model.ProfileItemNormal
import io.mosavi.android.home.model.ProfileItemNormalDivider
import io.mosavi.android.home.model.ProfileItemNotice
import io.mosavi.android.home.model.ProfileItemQrCode
import io.mosavi.android.home.model.ProfileItemSubText
import io.mosavi.android.home.model.ProfileItemSwitch
import io.mosavi.android.home.model.ProfileItemText
import io.mosavi.android.home.model.ProfileItemUserMore
import io.mosavi.android.home.model.ProfileItemUsers
import io.mosavi.android.home.model.ReportType
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.model.getStr
import io.mosavi.android.sdk.model.schema.ChannelMemberRole
import io.mosavi.android.sdk.nostr.data.utils.SchnorrUtils
import io.mosavi.android.sdk.nostr.data.utils.Sha256Utils
import io.mosavi.android.sdk.nostr.model.ConversationRoomType
import io.mosavi.android.sdk.nostr.model.GroupMemberRole
import io.mosavi.android.sdk.repo.normal.GroupMetadataRepo
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.toHexString
import io.mosavi.android.search.SearchActivity
import io.mosavi.android.toolkit.qr.QRCodeActivity
import com.xiaojinzi.component.impl.Router
import fr.acinq.secp256k1.Hex

class ConversationProfileAdapter(
    val pubkey: String,
    activity: ConversationProfileActivity,
    recycler: RecyclerView,
    val onSwitchChanged: (ProfileItemAction, Boolean) -> Boolean
) {

    private var meRole = 0

    private val adapter = recycler.linear().setup {
        addType<ProfileItemNormal>(R.layout.recycler_item_conversation_profile_common)
        addType<ProfileItemText>(R.layout.recycler_item_conversation_profile_common)
        addType<ProfileItemSubText>(R.layout.recycler_item_conversation_profile_sub_common)
        addType<ProfileItemSwitch>(R.layout.recycler_item_conversation_profile_common)
        addType<ProfileItemNormalDivider>(R.layout.recycler_item_conversation_profile_normal_divider)
        addType<ProfileItemHeightDivider>(R.layout.recycler_item_conversation_profile_height_divider)
        addType<ProfileItemUsers>(R.layout.recycler_item_conversation_profile_avatars)
        addType<ProfileItemNotice>(R.layout.recycler_item_conversation_profile_notice)
        addType<ProfileItemQrCode>(R.layout.recycler_item_conversation_profile_qr_code)
        addType<ProfileItemUserMore>(R.layout.recycler_item_conversation_profile_user_more)
        addType<ProfileItemDelete>(R.layout.recycler_item_conversation_profile_delete)
        onBind {
            when (val m = getModel<Any>()) {
                is ProfileItemNormal -> {
                    val binding = getBinding<RecyclerItemConversationProfileCommonBinding>()
                    binding.conversationProfileItemCommon.setItem(m.title)
                    binding.conversationProfileItemCommon.hideArrow()
                }

                is ProfileItemText -> {
                    val binding = getBinding<RecyclerItemConversationProfileCommonBinding>()
                    binding.conversationProfileItemCommon.setItem(m.title, m.content)
                }

                is ProfileItemSubText -> {
                    val binding = getBinding<RecyclerItemConversationProfileSubCommonBinding>()
                    binding.conversationProfileItemCommon.setItem(m.title, m.content)
                }

                is ProfileItemSwitch -> {
                    val binding = getBinding<RecyclerItemConversationProfileCommonBinding>()
                    binding.conversationProfileItemCommon.setItemSwitch(
                        m.title, m.isChecked
                    ) { _, isChecked ->
                        val result = onSwitchChanged(m.action, isChecked)
                        binding.conversationProfileItemCommon.rollbackSwitch(result)
                    }
                }

                is ProfileItemNormalDivider -> {
                    val binding = getBinding<RecyclerItemConversationProfileNormalDividerBinding>()
                    binding.conversationProfileItemNormalDivider.setBackgroundResource(io.mosavi.android.resource.R.drawable.bg_middle_divider)
                }

                is ProfileItemHeightDivider -> {
                    val binding = getBinding<RecyclerItemConversationProfileHeightDividerBinding>()
                }

                is ProfileItemUsers -> {
                    val binding = getBinding<RecyclerItemConversationProfileAvatarsBinding>()
                    val uis = listOf(
                        binding.conversationProfileItemUser1,
                        binding.conversationProfileItemUser2,
                        binding.conversationProfileItemUser3,
                        binding.conversationProfileItemUser4,
                        binding.conversationProfileItemUser5
                    )
                    uis.forEach { it.clear() }
                    m.users.forEachIndexed { index, u ->
                        val view = uis.getOrNull(index)
                        view?.visible()
                        view?.setData(activity.getChatType(), pubkey, u)
                    }
                }

                is ProfileItemNotice -> {
                    val binding = getBinding<RecyclerItemConversationProfileNoticeBinding>()
                    if (m.content.isBlank()) {
                        binding.conversationProfileNoticeArrow.text =
                            getStr(R.string.group_detail_not_set)
                        binding.conversationProfileNotice.text = ""
                        binding.conversationProfileNotice.gone()
                    } else {
                        binding.conversationProfileNotice.text = m.content
                        binding.conversationProfileNoticeArrow.text = ""
                        binding.conversationProfileNotice.visible()
                    }
                    binding.conversationProfileNoticeLabel.text = getStr(m.title)
                }

                is ProfileItemQrCode -> {
                    val binding = getBinding<RecyclerItemConversationProfileQrCodeBinding>()
                    binding.conversationProfileQrCode.setItem(m.title)
                }

                is ProfileItemUserMore -> {
                    val binding = getBinding<RecyclerItemConversationProfileUserMoreBinding>()

                }

                is ProfileItemDelete -> {
                    val binding = getBinding<RecyclerItemConversationProfileDeleteBinding>()
                    binding.groupChatLeave.text = getStr(m.title)
                }
            }
        }

        onClick(R.id.conversation_profile_item_common) {
            when (val m = getModel<Any>()) {
                is ProfileItemNormal -> {
                    when (m.action) {
                        ProfileItemAction.CLEAR_HISTORY -> {
                            val popUpFragment = ConversationDeleteSheetFragment.newInstance(pubkey)
                            popUpFragment.show(
                                activity.supportFragmentManager, ConversationDeleteSheetFragment.TAG
                            )
                        }

                        ProfileItemAction.REPORT -> {
                            val type = when (activity.getChatType()) {
                                ConversationRoomType.PRIVATE.value -> ReportType.contact.name
                                ConversationRoomType.PRIVATE_GROUP.value -> ReportType.group.name
                                ConversationRoomType.CHANNEL.value -> ReportType.channel.name
                                else -> ReportType.contact.name
                            }
                            val popUpFragment = ReportBottomSheetFragment.newInstance(
                                pubkey,
                                type
                            )
                            popUpFragment.show(
                                activity.supportFragmentManager, ReportBottomSheetFragment.TAG
                            )
                        }

                        else -> {
                            L.e("click action ${m.action} not handle")
                        }
                    }
                }

                is ProfileItemText -> {
                    when (m.action) {
                        ProfileItemAction.MEMBER -> {
                            Router.with(activity).host(RouterMap.Contact.HOST)
                                .path(RouterMap.Contact.Channel.Member.PATH)
                                .putString(RouterMap.Contact.Channel.Params.CHANNEL_ID, pubkey)
                                .forward()
                        }

                        ProfileItemAction.INFO -> {
                            if (activity.isGroup()) {
                                Router.with(activity).host(RouterMap.Contact.HOST)
                                    .path(RouterMap.Contact.Group.Info.PATH).putString(
                                        RouterMap.Contact.Group.Params.GROUP_ID, pubkey
                                    ).putString(
                                        RouterMap.Contact.Group.Info.Params.ACTION,
                                        RouterMap.Contact.Group.Info.Action.UPDATE_NAME
                                    ).forward()
                            } else if (activity.isChannel()) {
                                Nav3Launcher.launch(
                                    context,
                                    ChannelRoute.CreateOrDetail(
                                        isModify = true, channelId = pubkey
                                    ),
                                )
                            }
                        }

                        ProfileItemAction.MANAGE -> {
                            if (activity.isChannel()) {
                                Nav3Launcher.launch(
                                    activity,
                                    ChannelRoute.Management(channelId = pubkey),
                                )
                            } else {
                                Router.with(activity).host(RouterMap.Contact.HOST)
                                    .path(RouterMap.Contact.Group.Manage.PATH)
                                    .putString(RouterMap.Contact.Group.Params.GROUP_ID, pubkey)
                                    .forward()
                            }
                        }

                        ProfileItemAction.REMARK -> {
                            Router.with(activity).host(RouterMap.Contact.HOST)
                                .path(RouterMap.Contact.Group.Info.PATH)
                                .putString(RouterMap.Contact.Group.Params.GROUP_ID, pubkey)
                                .putString(
                                    RouterMap.Contact.Group.Info.Params.ACTION,
                                    if (activity.isChannel()) RouterMap.Contact.Group.Info.Action.CHANNEL_UPDATE_REMARK else RouterMap.Contact.Group.Info.Action.UPDATE_REMARK
                                ).forward()
                        }

                        ProfileItemAction.SEARCH_HISTORY -> {
                            activity.startActivity(
                                SearchActivity.intentByRoom(
                                    activity, true, "", pubkey
                                )
                            )
                        }

                        ProfileItemAction.GROUP_ALIAS -> {
                            Router.with(activity).host(RouterMap.Contact.HOST)
                                .path(RouterMap.Contact.Group.Info.PATH)
                                .putString(RouterMap.Contact.Group.Params.GROUP_ID, pubkey)
                                .putString(
                                    RouterMap.Contact.Group.Info.Params.ACTION,
                                    if (activity.isChannel()) RouterMap.Contact.Group.Info.Action.CHANNEL_UPDATE_ALIAS else RouterMap.Contact.Group.Info.Action.UPDATE_ALIAS
                                ).forward()
                        }

                        else -> {
                            L.e("click action ${m.action} not handle")
                        }
                    }
                }

                is ProfileItemSubText -> {
                    when (m.action) {
                        ProfileItemAction.BURN_DETAIL -> {
                            activity.openBurnSetting()
                        }

                        else -> {
                            L.e("click action ${m.action} not handle")
                        }
                    }
                }

                is ProfileItemNotice -> {
                    if (m.content.isBlank() && activity.isChannel() && meRole == ChannelMemberRole.NORMAL.value) {
                        AlertDialogFragment.newInstance(
                            R.string.channel_profile_announcement_edit_permission_footer_label,
                            0,
                            null,
                            R.string.universal_ok_button,
                        ).show(activity.supportFragmentManager, AlertDialogFragment.TAG)
                    } else if (m.content.isBlank() && activity.isGroup() && meRole == GroupMemberRole.NORMAL.value) {
                        GroupNormalAlertUserFragment.newInstance().show(
                            activity.supportFragmentManager, GroupNormalAlertUserFragment.TAG
                        )
                    } else {
                        Router.with(activity).host(RouterMap.Contact.HOST)
                            .path(RouterMap.Contact.Group.Notice.PATH).putString(
                                RouterMap.Contact.Group.Params.GROUP_ID, pubkey
                            ).putInt(
                                RouterMap.Contact.Group.Notice.Params.CHAT_TYPE, activity.chatType
                            ).forward()
                    }
                }

                is ProfileItemQrCode -> {
                    if (activity.isGroup()) {
                        val u = UserManager.getCurrentUserProfile()
                        u ?: return@onClick
                        val crt = MossSDK.getTimestamp()
                        val g = GroupMetadataRepo.instance.querySync(pubkey)
                        g ?: return@onClick
                        val version = g.version
                        val sig = SchnorrUtils.sign(
                            Sha256Utils.digest((g.id + crt + version).toByteArray()),
                            Hex.decode(u.secretKey)
                        ).toHexString()
                        activity.startActivity(
                            QRCodeActivity.intentGroup(
                                activity,
                                g.id,
                                "${getStr(io.mosavi.android.toolkit.R.string.APP_SCHEME)}://${RouterMap.Contact.Group.Info.HOST_QR_HOST}?" + "groupId=${g.id}" + "&name=${g.name}" + "&picture=${g.picture}" + "&createdAt=${crt}" + "&sharedPubkey=${u.pubkey}" + "&sig=${sig}" + "&version=${version}",
                                crt,
                            )
                        )
                    } else if (activity.isChannel()) {
                        activity.startActivity(
                            QRCodeActivity.intentChannel(
                                activity,
                                pubkey,
                                "${getStr(io.mosavi.android.toolkit.R.string.APP_SCHEME)}://${RouterMap.Contact.Channel.HOST}?${RouterMap.Contact.Channel.Params.CHANNEL_ID}=${pubkey}",
                            )
                        )
                    }
                }

                is ProfileItemUserMore -> {
                    Router.with(activity).host(RouterMap.Contact.HOST)
                        .path(RouterMap.Contact.Group.Members.PATH)
                        .putString(RouterMap.Contact.Group.Params.GROUP_ID, pubkey).forward()
                }

                is ProfileItemDelete -> {
                    if (m.isDisbanded) {
                        GroupLeaveFragment.newInstance(
                            m.groupName,
                            GroupLeaveFragment.TYPE_DELETE,
                            m.chatType
                        ).show(activity.supportFragmentManager, GroupLeaveFragment.TAG)
                        activity.supportFragmentManager.setFragmentResultListener(
                            GroupLeaveFragment.REQUEST_KEY, activity
                        ) { _, bundle ->
                            if (bundle.getBoolean(GroupLeaveFragment.IS_CLEAR_CHAT)) {
                                activity.showLoadingDialog()
                                activity.clearChatHistory(m.chatType)
                                Router.with(activity)
                                    .addIntentFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
                                    .host(RouterMap.App.HOST).path(RouterMap.App.PATH).forward()
                            }
                        }
                    } else {
                        GroupLeaveFragment.newInstance(
                            m.groupName, m.leftType, m.chatType
                        ).show(activity.supportFragmentManager, GroupLeaveFragment.TAG)
                        activity.supportFragmentManager.setFragmentResultListener(
                            GroupLeaveFragment.REQUEST_KEY, activity
                        ) { _, bundle ->
                            activity.showLoadingDialog()
                            if (bundle.getBoolean(GroupLeaveFragment.IS_LEAVE)) {
                                if (m.chatType == ConversationRoomType.PRIVATE_GROUP) {
                                    activity.leaveGroup(bundle.getBoolean(GroupLeaveFragment.IS_CLEAR_CHAT))
                                } else if (m.chatType == ConversationRoomType.CHANNEL) {
                                    activity.leaveChannel(bundle.getBoolean(GroupLeaveFragment.IS_CLEAR_CHAT))
                                }
                            }
                        }
                    }
                }

            }
        }
    }

    fun setData(data: List<Any>) {
        adapter.models = data
    }

    fun setMeRole(role: Int) {
        this.meRole = role
    }

}