package io.mosavi.android.moments.adapter

import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.view.updateLayoutParams
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.drake.brv.annotaion.ItemOrientation
import com.drake.brv.listener.DefaultItemTouchCallback
import com.drake.brv.utils.setup
import io.mosavi.android.base.model.CreateMomentsMedia
import io.mosavi.android.base.util.FileUtils
import io.mosavi.android.base.util.MediaUtil
import io.mosavi.android.base.util.gone
import io.mosavi.android.base.util.momentsLocalLoad
import io.mosavi.android.base.util.visible
import io.mosavi.android.moments.R
import io.mosavi.android.moments.databinding.RecyclerItemCreateMomentsImageBinding
import io.mosavi.android.sdk.nostr.model.MomentsMediaType

class CreateMomentsMediaAdapter(
    recycler: RecyclerView, onItemClickListener: OnItemClickListener
) {

    var isDragging = false
    var canDeletePosition = -1

    private val adapter = recycler.setup {
        addType<CreateMomentsMedia>(R.layout.recycler_item_create_moments_image)
        itemTouchHelper = ItemTouchHelper(object : DefaultItemTouchCallback() {
            override fun canDropOver(
                recyclerView: RecyclerView,
                current: RecyclerView.ViewHolder,
                target: RecyclerView.ViewHolder
            ): Boolean {
                val m = models?.getOrNull(target.bindingAdapterPosition)
                return if (m is CreateMomentsMedia && m.type == MomentsMediaType.ADD.type) {
                    false
                } else {
                    super.canDropOver(recyclerView, current, target)
                }
            }

            override fun onSelectedChanged(vh: RecyclerView.ViewHolder?, actionState: Int) {
                super.onSelectedChanged(vh, actionState)
                if (actionState == ItemTouchHelper.ACTION_STATE_DRAG && vh != null) {
                    canDeletePosition = vh.bindingAdapterPosition
                    isDragging = true
                    vh.itemView.elevation = 10f
                    vh.itemView.animate().scaleX(1.05f).scaleY(1.05f).setDuration(150).start()
                } else if (actionState == ItemTouchHelper.END || actionState == ItemTouchHelper.ANIMATION_TYPE_SWIPE_CANCEL) {
                    isDragging = false
                }
            }

            override fun onMove(
                recyclerView: RecyclerView,
                source: RecyclerView.ViewHolder,
                target: RecyclerView.ViewHolder
            ): Boolean {
                canDeletePosition = target.bindingAdapterPosition
                return super.onMove(recyclerView, source, target)
            }

            override fun clearView(
                recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder
            ) {
                super.clearView(recyclerView, viewHolder)
                viewHolder.itemView.elevation = 0f
                viewHolder.itemView.animate().scaleX(1f).scaleY(1f).setDuration(150).start()
            }
        })
        onBind {
            val m = getModel<Any>()
            when (m) {
                is CreateMomentsMedia -> {
                    val binding = getBinding<RecyclerItemCreateMomentsImageBinding>()
                    when (m.type) {
                        MomentsMediaType.VIDEO.type -> {
                            binding.createMomentsItemMedia.updateLayoutParams<ConstraintLayout.LayoutParams> {
                                this.width = m.showWidth
                                this.height = m.showHeight
                                dimensionRatio = null
                            }
                            binding.createMomentsItemMedia.momentsLocalLoad(m.url)
                            binding.createMomentsItemPlay.visible()
                            binding.createMomentsItemPlay.load(io.mosavi.android.resource.R.drawable.ic_video_play)
                        }

                        MomentsMediaType.ADD.type -> {
                            binding.createMomentsItemPlay.gone()
                            binding.createMomentsItemMedia.load(io.mosavi.android.resource.R.drawable.bg_moments_create_media)
                            binding.createMomentsItemMedia.updateLayoutParams<ConstraintLayout.LayoutParams> {
                                width = ConstraintLayout.LayoutParams.MATCH_PARENT
                                height = 0
                                dimensionRatio = "W,1:1"
                            }
                        }

                        else -> {
                            binding.createMomentsItemMedia.momentsLocalLoad(m.url)
                            binding.createMomentsItemPlay.gone()
                            binding.createMomentsItemMedia.updateLayoutParams<ConstraintLayout.LayoutParams> {
                                width = ConstraintLayout.LayoutParams.MATCH_PARENT
                                height = 0
                                dimensionRatio = "W,1:1"
                            }
                        }
                    }
                }
            }

        }
        onFastClick(R.id.create_moments_item_media) {
            val m = getModel<CreateMomentsMedia>()
            onItemClickListener.onItemClick(modelPosition, m)
        }
    }

    fun initData() {
        adapter.models = listOf(
            CreateMomentsMedia(
                "", MomentsMediaType.ADD.type, ItemOrientation.NONE, 0, 0, "", null, 0
            )
        )
    }

    fun getMediaModels(): List<CreateMomentsMedia>? {
        return adapter.models?.filterIsInstance<CreateMomentsMedia>()
            ?.filter { it.type != MomentsMediaType.ADD.type }
    }

    fun addMediaData(items: List<CreateMomentsMedia>) {
        var oldItems = adapter.models?.filterIsInstance<CreateMomentsMedia>()
            ?.filter { it.type != MomentsMediaType.ADD.type }?.toMutableList()
        oldItems?.addAll(items)
        oldItems = oldItems?.filter { FileUtils.canRead(it.url) }?.toMutableList()
        if ((oldItems?.size
                ?: 0) < 9 && oldItems?.find { it.type == MomentsMediaType.VIDEO.type } == null
        ) {
            oldItems?.add(
                CreateMomentsMedia(
                    "",
                    MomentsMediaType.ADD.type,
                    ItemOrientation.NONE,
                    0,
                    0,
                    "",
                    null,
                    0,
                )
            )
        }
        oldItems?.map {
            if (it.type == MomentsMediaType.VIDEO.type) {
                val size = MediaUtil.getMomentsMediaRatio(it.width, it.height, true)
                it.showWidth = size.first
                it.showHeight = size.second
            }
        }
        adapter.models = oldItems
    }

    fun remove(position: Int) {
        val items = adapter.models?.toMutableList()
        if ((items?.size ?: 0) > position && position >= 0) {
            items?.removeAt(position)
        }
        if (items?.find { it is CreateMomentsMedia && it.type == MomentsMediaType.ADD.type } == null) {
            items?.add(
                CreateMomentsMedia(
                    "", MomentsMediaType.ADD.type, ItemOrientation.NONE, 0, 0, "", null, 0
                )
            )
        }
        adapter.models = items
    }

    interface OnItemClickListener {
        fun onItemClick(position: Int, item: CreateMomentsMedia)
    }
}