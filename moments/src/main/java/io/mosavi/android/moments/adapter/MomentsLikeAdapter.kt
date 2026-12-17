package io.mosavi.android.moments.adapter

import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.RecyclerView
import com.drake.brv.utils.setup
import io.mosavi.android.base.manager.RouterMap
import io.mosavi.android.base.util.avatar
import io.mosavi.android.base.util.gone
import io.mosavi.android.base.util.visible
import io.mosavi.android.moments.R
import io.mosavi.android.moments.databinding.RecyclerItemMomentsDetailsLikeBinding
import io.mosavi.android.moments.model.MomentsRealLikeData
import com.google.android.flexbox.FlexDirection
import com.google.android.flexbox.FlexboxLayoutManager
import com.xiaojinzi.component.impl.Router

class MomentsLikeAdapter(recycler: RecyclerView, activity: AppCompatActivity) {

    init {
        recycler.layoutManager = FlexboxLayoutManager(activity, FlexDirection.ROW)
    }

    private val adapter = recycler.setup {
        addType<MomentsRealLikeData>(R.layout.recycler_item_moments_details_like)
        onBind {
            when (val m = getModel<Any>()) {
                is MomentsRealLikeData -> {
                    val binding = getBinding<RecyclerItemMomentsDetailsLikeBinding>()
                    if (m.likeId == "more likes") {
                        binding.tvMomentsMoreLikes.text = "+${m.publishedAt.toString()}"
                        binding.ivMomentsLike.gone()
                        binding.cvMomentsMoreLikes.visible()
                    } else {
                        binding.ivMomentsLike.avatar(m.authorPubkey, m.authorAvatar)
                        binding.ivMomentsLike.visible()
                        binding.cvMomentsMoreLikes.gone()
                    }
                }
            }
        }

        onClick(R.id.iv_moments_like) {
            val m = getModel<MomentsRealLikeData>()
            Router.with(activity).host(RouterMap.Contact.HOST)
                .path(RouterMap.Contact.Profile.PATH)
                .putString(
                    RouterMap.Contact.Profile.Params.PUBKEY, m.authorPubkey
                ).forward()
        }
    }

    fun addData(items: List<Any>) {
        adapter.addModels(items)
    }

}