package io.mosavi.android.moments.adapter

import androidx.recyclerview.widget.RecyclerView
import com.drake.brv.utils.linear
import com.drake.brv.utils.setup
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.model.eventbus.MomentsUnread
import io.mosavi.android.base.util.avatar
import io.mosavi.android.base.util.visible
import io.mosavi.android.moments.R
import io.mosavi.android.moments.databinding.RecyclerItemDiscoverMomentsBinding
import io.mosavi.android.moments.ui.moments.DiscoverFragment
import io.mosavi.android.moments.util.MomentsUtils
import io.mosavi.android.sdk.repo.normal.UserMetadataRepo
import com.xiaojinzi.component.impl.Router

class DiscoverAdapter(recycler: RecyclerView, fragment: DiscoverFragment) {

    private val adapter = recycler.linear().setup {
        addType<MomentsUnread>(R.layout.recycler_item_discover_moments)
        onBind {
            when (val m = getModel<Any>()) {
                is MomentsUnread -> {
                    val binding = getBinding<RecyclerItemDiscoverMomentsBinding>()
                    if (m.newPostPubkey != null) {
                        val pic = UserMetadataRepo.instance.safeQuery(m.newPostPubkey)?.picture
                        binding.ivMomentsPostAvatar.avatar(null, pic)
                    }
                    binding.ivMomentsPostBadge.visible(m.newPostPubkey != null)
                    binding.ivMomentsPostAvatar.visible(m.newPostPubkey != null)
                    binding.itemMomentsUnreadBadge.visible(m.unread > 0)
                    binding.itemMomentsUnreadBadge.text = MomentsUtils.parseUnread(m.unread)
                }
            }
        }

        onClick(R.id.cl_moments) {
            Router.with(fragment.requireActivity()).host(RouterMap.Moments.HOST)
                .path(RouterMap.Moments.Square.PATH)
                .forward()
        }
    }

    fun updateMoments(data: MomentsUnread) {
        adapter._data?.set(0, data)
        adapter.notifyItemChanged(0)
    }

    fun setData(items: List<Any>) {
        adapter.models = items
    }

    fun addData(items: List<Any>) {
        adapter._data?.let { list ->
            list.takeIf { 1 in it.indices }
                ?.subList(1, list.size)
                ?.clear()
            list.addAll(items)
            adapter.models = list
        }
    }
}