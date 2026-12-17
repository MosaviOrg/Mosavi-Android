package io.mosavi.android.contact.adapter


import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.drake.brv.utils.linear
import com.drake.brv.utils.setup
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.model.EmptyItem
import io.mosavi.android.base.util.avatarGroup
import io.mosavi.android.base.util.gone
import io.mosavi.android.base.util.visible
import io.mosavi.android.contact.R
import io.mosavi.android.contact.databinding.RecyclerItemAddGroupManagerBinding
import io.mosavi.android.contact.databinding.RecyclerItemGroupManagerBinding
import io.mosavi.android.contact.group.admins.GroupAdminsActivity
import io.mosavi.android.contact.group.admins.RemoveGroupAdminFragment
import io.mosavi.android.sdk.model.dto.GroupMemberDto
import io.mosavi.android.sdk.util.RemoteConfigUtils
import com.xiaojinzi.component.impl.Router

class GroupManagersAdapter(
    val activity: GroupAdminsActivity,
    recycler: RecyclerView,
    val groupId: String?,
    isOwner: Boolean
) {

    val adapter = recycler.linear().setup {
        addType<GroupMemberDto>(R.layout.recycler_item_group_manager)
        addType<EmptyItem>(R.layout.recycler_item_add_group_manager)
        onBind {
            when (val m = getModel<Any>()) {
                is GroupMemberDto -> {
                    val binding = getBinding<RecyclerItemGroupManagerBinding>()
                    binding.ivAvatar.avatarGroup(m.picture)
                    binding.tvGroupManagerName.text = m.name
                    if (isOwner) {
                        binding.tvGroupManagerRemove.visible()
                    } else {
                        binding.tvGroupManagerRemove.gone()
                    }
                }

                is EmptyItem -> {
                    val binding = getBinding<RecyclerItemAddGroupManagerBinding>()
                    val ctx = binding.root.context
                    val maxCount = RemoteConfigUtils.getChatConfig().groupAdminMaxCount
                    val adminCount = adapter.models?.count { it is GroupMemberDto } ?: 0
                    val canAddMore = adminCount < maxCount
                    binding.tvGroupManagerName.text = if (canAddMore) {
                        ctx.getString(R.string.group_manage_admin_add_member)
                    } else {
                        ctx.getString(
                            R.string.channel_profile_manage_admin_limit_reached_tip,
                            maxCount.toString(),
                        )
                    }
                    val nameColorRes = if (canAddMore) {
                        io.mosavi.android.resource.R.color.text_color_secondary
                    } else {
                        io.mosavi.android.resource.R.color.text_color_disabled
                    }
                    binding.tvGroupManagerName.setTextColor(ContextCompat.getColor(ctx, nameColorRes))
                    binding.ivAvatar.setImageResource(
                        if (canAddMore) {
                            io.mosavi.android.resource.R.drawable.ic_group_managers_add
                        } else {
                            io.mosavi.android.resource.R.drawable.icon_add_member_disabled
                        },
                    )
                }
            }
        }

        onClick(R.id.group_manager_item) {
            when (val m = getModel<Any>()) {
                is GroupMemberDto -> {
                    Router.with(activity).host(RouterMap.Contact.HOST)
                        .path(RouterMap.Contact.Profile.PATH)
                        .putString(RouterMap.Contact.Profile.Params.PUBKEY, m.pubkey)
                        .forward()
                }

                is EmptyItem -> {
                    if (!isOwner) return@onClick
                    // When the limit is reached, the entry is grayed out and not clickable
                    val maxCount = RemoteConfigUtils.getChatConfig().groupAdminMaxCount
                    val adminCount = adapter.models?.count { it is GroupMemberDto } ?: 0
                    if (adminCount >= maxCount) return@onClick
                    Router.with(activity).host(RouterMap.Contact.HOST)
                        .path(RouterMap.Contact.Select.PATH)
                        .putInt(
                            RouterMap.Contact.Select.Params.TYPE,
                            RouterMap.Contact.Select.Type.SELECT_MULTI
                        ).putString(
                            RouterMap.Contact.Select.Params.ACTION,
                            RouterMap.Contact.Select.SelectAction.GROUP_ADD_ADMIN
                        ).putString(
                            RouterMap.Contact.Select.Params.GROUP_ID,
                            groupId
                        ).putStringArray(
                            RouterMap.Contact.Select.Params.SELECTED_PUBKEYS,
                            adapter.models?.filterIsInstance<GroupMemberDto>()
                                ?.mapNotNull { it.pubkey }
                                .orEmpty().toTypedArray()
                        ).forward()
                }
            }
        }

        onClick(R.id.tv_group_manager_remove) {
            (getModel<Any>() as? GroupMemberDto)?.let { member ->
                RemoveGroupAdminFragment.newInstance(member.pubkey, member.name)
                    .show(activity.supportFragmentManager, RemoveGroupAdminFragment.TAG)
            }
        }
    }
}