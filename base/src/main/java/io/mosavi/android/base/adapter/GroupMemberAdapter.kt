package io.mosavi.android.base.adapter

import androidx.appcompat.app.AppCompatActivity
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.view.doOnPreDraw
import androidx.core.view.updateLayoutParams
import androidx.recyclerview.widget.RecyclerView
import coil.load
import coil.size.Size
import com.drake.brv.annotaion.DividerOrientation
import com.drake.brv.utils.dividerSpace
import com.drake.brv.utils.grid
import com.drake.brv.utils.setup
import io.mosavi.android.base.R
import io.mosavi.android.base.databinding.RecyclerItemProfileMemberBinding
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.model.ProfileActionType
import io.mosavi.android.base.model.ProfileUser
import io.mosavi.android.base.util.avatar
import io.mosavi.android.base.util.dp2px
import io.mosavi.android.sdk.nostr.data.utils.EncodingUtils
import com.xiaojinzi.component.impl.Router

class GroupMemberAdapter(
    activity: AppCompatActivity, groupId: String?, rv: RecyclerView
) {

    var isGroup = false

    private var totalModels: List<ProfileUser>? = null

    private val adapter = rv.dividerSpace(
        16.dp2px(), DividerOrientation.GRID
    ).grid(5).setup {
        addType<ProfileUser>(R.layout.recycler_item_profile_member)
        onBind {
            when (val m = getModel<Any>()) {

                is ProfileUser -> {
                    val binding = getBinding<RecyclerItemProfileMemberBinding>()
                    when (m.type) {
                        ProfileActionType.USER -> {
                            binding.conversationProfileAvatar.doOnPreDraw {
                                binding.conversationProfileAvatar.updateLayoutParams<ConstraintLayout.LayoutParams> {
                                    width = binding.conversationProfileAvatar.width
                                    height = binding.conversationProfileAvatar.width
                                    binding.conversationProfileAvatar.avatar(
                                        m.pubkey,
                                        m.avatar,
                                        Size(width, height)
                                    )
                                    if (m.avatar == null || (m.avatar is String && m.avatar.isEmpty())) {
                                        binding.conversationProfileAvatar.load(io.mosavi.android.resource.R.drawable.ic_avatar_default)
                                    }
                                }
                            }
                            binding.conversationProfileAvatar.setBackgroundResource(0)
                        }

                        ProfileActionType.ADMIN_ADD, ProfileActionType.MEMBER_ADD -> {
                            binding.conversationProfileAvatar.load(io.mosavi.android.resource.R.drawable.ic_conversation_profile_add)
                            binding.conversationProfileAvatar.setBackgroundResource(io.mosavi.android.resource.R.drawable.bg_conversation_profile_add)
                        }

                        ProfileActionType.MINUS -> {
                            binding.conversationProfileAvatar.load(io.mosavi.android.resource.R.drawable.ic_conversation_profile_minus)
                            binding.conversationProfileAvatar.setBackgroundResource(io.mosavi.android.resource.R.drawable.bg_conversation_profile_add)
                        }

                        ProfileActionType.SHARE -> {
                            binding.conversationProfileAvatar.load(io.mosavi.android.resource.R.drawable.ic_conversation_profile_share)
                            binding.conversationProfileAvatar.setBackgroundResource(io.mosavi.android.resource.R.drawable.bg_conversation_profile_add)
                        }
                    }
                    binding.conversationProfileName.text =
                        if (m.name.isNullOrEmpty()) EncodingUtils.pubkeyShortKey(m.pubkey) else m.name
                }
            }
        }
        onClick(R.id.conversation_profile_item) {
            val data = getModel<ProfileUser>()
            when (data.type) {
                ProfileActionType.USER -> {
                    Router.with(activity).host(RouterMap.Contact.HOST)
                        .path(RouterMap.Contact.Profile.PATH)
                        .putString(RouterMap.Contact.Profile.Params.PUBKEY, data.pubkey).forward()
                }

                ProfileActionType.ADMIN_ADD -> {
                    Router.with(activity).host(RouterMap.Contact.HOST)
                        .path(RouterMap.Contact.Select.PATH).putInt(
                            RouterMap.Contact.Select.Params.TYPE,
                            RouterMap.Contact.Select.Type.SELECT_MULTI
                        ).putString(RouterMap.Contact.Select.Params.GROUP_ID, groupId).putString(
                            RouterMap.Contact.Select.Params.ACTION,
                            if (isGroup) RouterMap.Contact.Select.SelectAction.GROUP_ADD_MEMBER else RouterMap.Contact.Select.SelectAction.GROUP_CREATE
                        ).putStringArray(
                            RouterMap.Contact.Select.Params.SELECTED_PUBKEYS, getUsers()
                        ).forward()
                }

                ProfileActionType.MINUS -> {
                    Router.with(activity).host(RouterMap.Contact.HOST)
                        .path(RouterMap.Contact.Select.PATH).putInt(
                            RouterMap.Contact.Select.Params.TYPE,
                            RouterMap.Contact.Select.Type.SELECT_MULTI
                        ).putString(RouterMap.Contact.Select.Params.GROUP_ID, groupId).putString(
                            RouterMap.Contact.Select.Params.ACTION,
                            RouterMap.Contact.Select.SelectAction.GROUP_MINUS_MEMBER
                        ).forward()
                }

                ProfileActionType.SHARE -> {
                    Router.with(activity).host(RouterMap.Contact.HOST)
                        .path(RouterMap.Contact.Select.PATH).putInt(
                            RouterMap.Contact.Select.Params.TYPE,
                            RouterMap.Contact.Select.Type.SELECT_SINGLE
                        ).putString(RouterMap.Contact.Select.Params.GROUP_ID, groupId)
                        .putString(
                            RouterMap.Contact.Select.Params.ACTION,
                            RouterMap.Contact.Select.SelectAction.GROUP_MEMBER_SHARE
                        ).putString(
                            RouterMap.Contact.Select.Params.SOURCE_PUBKEY,
                            UserManager.getCurrentUserProfile()?.pubkey
                        ).forward()
                }

                ProfileActionType.MEMBER_ADD -> {
                    Router.with(activity).host(RouterMap.Contact.HOST)
                        .path(RouterMap.Contact.Select.PATH).putInt(
                            RouterMap.Contact.Select.Params.TYPE,
                            RouterMap.Contact.Select.Type.SELECT_MULTI
                        ).putString(RouterMap.Contact.Select.Params.GROUP_ID, groupId).putString(
                            RouterMap.Contact.Select.Params.ACTION,
                            RouterMap.Contact.Select.SelectAction.GROUP_MEMBER_ADD_MEMBER
                        ).putStringArray(
                            RouterMap.Contact.Select.Params.SELECTED_PUBKEYS, getUsers()
                        ).forward()
                }
            }
        }
    }

    fun setTotalModels(total: List<ProfileUser>?) {
        totalModels = total
    }

    private fun getUsers(): Array<String>? {
        if (totalModels.isNullOrEmpty()) {
            return adapter.models?.filterIsInstance<ProfileUser>()?.mapNotNull { it.pubkey }
                ?.toTypedArray()
        } else {
            return totalModels?.mapNotNull { it.pubkey }
                ?.toTypedArray()
        }
    }

    fun updateModels(users: List<ProfileUser>) {
        val models = adapter.models
        if (models.isNullOrEmpty()) {
            adapter.models = users
        } else {
            val oldUsers = models.filterIsInstance<ProfileUser>()
            if (oldUsers != users) {
                adapter.models = users
            }
        }
    }

    fun updateSelfAlias(alias: String?) {
        val users = adapter.models?.filterIsInstance<ProfileUser>()
        users?.forEach { i ->
            if (i.pubkey == UserManager.getCurrentUserProfile()?.pubkey) {
                i.name = alias
            }
        }
        adapter.models = users
    }

    fun addModels(users: List<ProfileUser>) {
        adapter.addModels(users)
    }
}