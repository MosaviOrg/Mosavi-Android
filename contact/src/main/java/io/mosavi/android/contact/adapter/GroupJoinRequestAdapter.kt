package io.mosavi.android.contact.adapter

import androidx.recyclerview.widget.RecyclerView
import com.drake.brv.utils.linear
import com.drake.brv.utils.setup
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.util.avatar
import io.mosavi.android.base.util.drawableEnd
import io.mosavi.android.base.util.drawableStart
import io.mosavi.android.base.util.gone
import io.mosavi.android.base.util.visible
import io.mosavi.android.contact.R
import io.mosavi.android.contact.databinding.RecyclerItemMultiSelectContactBinding
import io.mosavi.android.contact.group.GroupJoinRequestActivity
import io.mosavi.android.sdk.model.res.JoinRequestData
import io.mosavi.android.sdk.nostr.data.utils.EncodingUtils
import io.mosavi.android.sdk.repo.normal.UserMetadataRepo
import com.xiaojinzi.component.impl.Router

class GroupJoinRequestAdapter(
    val activity: GroupJoinRequestActivity,
    recycler: RecyclerView,
    val groupId: String?
) {

    val adapter = recycler.linear().setup {
        addType<JoinRequestData>(R.layout.recycler_item_multi_select_contact)
        onBind {
            when (val m = getModel<Any>()) {
                is JoinRequestData -> {
                    val binding = getBinding<RecyclerItemMultiSelectContactBinding>()
                    binding.contactItemAlias.drawableStart(0)
                    binding.contactItemAvatar.avatar(m.applicantPubkey, m.picture)
                    binding.contactItemName.text =
                        m.name ?: EncodingUtils.pubkeyShortKey(m.applicantPubkey)
                    binding.contactItemAlias.gone()
                    binding.contactItemSelected.isSelected = m.isSelected
                    binding.contactItemTime.drawableEnd(io.mosavi.android.resource.R.drawable.ic_select_user_profile)
                    binding.contactItemTime.visible()
                }
            }
        }

        onClick(R.id.contact_item) {
            val m = getModel<Any>()
            if (m is JoinRequestData) {
                m.isSelected = !m.isSelected
                adapter.notifyItemChanged(bindingAdapterPosition)
                if (m.isSelected)
                    activity.addSelected(listOf(m))
                else
                    activity.removeSelected(m)
            }
        }
        onClick(R.id.contact_item_time) {
            val m = getModel<Any>()
            if (m is JoinRequestData) {
                Router.with(activity).host(RouterMap.Contact.HOST)
                    .path(RouterMap.Contact.Profile.PATH)
                    .putString(RouterMap.Contact.Profile.Params.PUBKEY, m.applicantPubkey).forward()
            }
        }
    }

    fun selectedAll() {
        adapter.models?.filterIsInstance<JoinRequestData>()
            ?.filter { !it.isSelected }
            ?.onEach { it.isSelected = true }
            ?.also {
                adapter.notifyDataSetChanged()
                activity.addSelected(it)
            }
    }

    fun unselected(data: JoinRequestData) {
        adapter._data?.filterIsInstance<JoinRequestData>()
            ?.indexOfFirst { it.applicantPubkey == data.applicantPubkey }
            ?.takeIf { it >= 0 }
            ?.let { index ->
                (adapter._data?.get(index) as? JoinRequestData)?.isSelected = false
                adapter.notifyItemChanged(index)
            }
    }
}