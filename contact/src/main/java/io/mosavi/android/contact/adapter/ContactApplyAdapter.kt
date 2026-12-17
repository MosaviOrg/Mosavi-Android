package io.mosavi.android.contact.adapter

import android.app.Activity
import android.view.View
import androidx.recyclerview.widget.RecyclerView
import com.drake.brv.listener.OnHoverAttachListener
import com.drake.brv.utils.linear
import com.drake.brv.utils.setup
import io.mosavi.android.base.databinding.RecyclerItemResultNoBinding
import io.mosavi.android.base.manager.UserManager
import io.mosavi.android.base.model.Divider
import io.mosavi.android.base.model.EmptyItem
import io.mosavi.android.contact.ProfileActivity
import io.mosavi.android.contact.R
import io.mosavi.android.contact.databinding.RecyclerItemContactDividerBinding
import io.mosavi.android.contact.databinding.RecyclerItemContactStickyBinding
import io.mosavi.android.contact.databinding.RecyclerItemContactUserBinding
import io.mosavi.android.contact.model.IndexHover
import io.mosavi.android.sdk.model.dto.ContactRelationshipItemDto

class ContactApplyAdapter(activity: Activity, recycler: RecyclerView) {

    val adapter = recycler.linear().setup {
        addType<IndexHover>(R.layout.recycler_item_contact_sticky)
        addType<ContactRelationshipItemDto>(R.layout.recycler_item_contact_user)
        addType<Divider>(R.layout.recycler_item_contact_divider)
        addType<EmptyItem>(io.mosavi.android.base.R.layout.recycler_item_result_no)

        onBind {
            when (val m = getModel<Any>()) {

                is IndexHover -> {
                    val binding = getBinding<RecyclerItemContactStickyBinding>()
                    binding.contactIndex.text = m.index
                }

                is ContactRelationshipItemDto -> {
                    val binding = getBinding<RecyclerItemContactUserBinding>()
                    binding.contactItemUser.setContactApplyItem(m)
                }

                is Divider -> {
                    val binding = getBinding<RecyclerItemContactDividerBinding>()
                    if (m.start == Divider.DIVIDER_CONTACT) {
                        binding.root.setBackgroundResource(io.mosavi.android.resource.R.drawable.bg_contact_divider)
                    } else {
                        binding.root.setBackgroundResource(io.mosavi.android.resource.R.drawable.bg_middle_divider)
                    }
                }

                is EmptyItem -> {
                    val binding = getBinding<RecyclerItemResultNoBinding>()
                    binding.root.setTip(m.content)
                }
            }
        }
        onClick(R.id.contact_item_user) {
            val dto = getModel<ContactRelationshipItemDto>()
            val pub = if (UserManager.isMe(dto.sourceKey)) dto.targetKey else dto.sourceKey
            pub?.let {
                activity.startActivity(
                    ProfileActivity.intent(activity, pub)
                )
            }
        }
        onHoverAttachListener = object : OnHoverAttachListener {
            override fun attachHover(v: View) {
                v.alpha = 0.8f
            }

            override fun detachHover(v: View) {
                v.alpha = 1f
            }
        }
    }
}