package io.mosavi.android.home.widget

import android.content.Context
import android.util.AttributeSet
import android.view.LayoutInflater
import androidx.constraintlayout.widget.ConstraintLayout
import com.drake.brv.utils.divider
import com.drake.brv.utils.linear
import com.drake.brv.utils.setup
import io.mosavi.android.base.util.drawableStart
import io.mosavi.android.home.R
import io.mosavi.android.home.databinding.LayoutHomeAddWindowViewBinding
import io.mosavi.android.home.databinding.RecyclerItemHomeAddItemBinding
import io.mosavi.android.home.model.HomeAddItem
import io.mosavi.android.sdk.model.getStr

class HomeAddWindowView(context: Context, attrs: AttributeSet? = null) :
    ConstraintLayout(context, attrs) {

    private var binding: LayoutHomeAddWindowViewBinding =
        LayoutHomeAddWindowViewBinding.inflate(LayoutInflater.from(context), this)

    init {
        setBackgroundResource(io.mosavi.android.resource.R.drawable.bg_home_add_window)
    }

    fun setItem(items: List<HomeAddItem>, onClick: (item: HomeAddItem) -> Unit) {
        binding.toolWindowRecycler.linear().divider {
            setDrawable(io.mosavi.android.resource.R.drawable.bg_home_add_divider)
        }.setup {
            addType<HomeAddItem>(R.layout.recycler_item_home_add_item)

            onBind {
                val m = getModel<HomeAddItem>()
                val binding = getBinding<RecyclerItemHomeAddItemBinding>()
                binding.root.text = getStr(m.title)
                binding.root.drawableStart(m.icon)
            }
            onClick(R.id.item_tool) {
                val m = getModel<HomeAddItem>()
                onClick(m)
            }
        }.models = items
    }
}