package io.mosavi.android.toolkit.text

import android.content.Context
import android.util.AttributeSet
import android.view.LayoutInflater
import androidx.constraintlayout.widget.ConstraintLayout
import com.drake.brv.utils.grid
import com.drake.brv.utils.setup
import io.mosavi.android.base.util.drawableTop
import io.mosavi.android.toolkit.R
import io.mosavi.android.toolkit.databinding.LayoutToolWindowViewBinding
import io.mosavi.android.toolkit.databinding.RecyclerItemToolWindowBinding
import io.mosavi.android.toolkit.text.model.ToolItem

class ToolWindowView(context: Context, attrs: AttributeSet? = null) :
    ConstraintLayout(context, attrs) {

    var binding: LayoutToolWindowViewBinding =
        LayoutToolWindowViewBinding.inflate(LayoutInflater.from(context), this)

    init {
        setBackgroundResource(io.mosavi.android.resource.R.drawable.bg_tool_window)
    }

    fun setItem(items: List<ToolItem>, onClick: (ToolItem) -> Unit) {
        var spanCount = 4
        if (items.size < 4) {
            spanCount = items.size
        }
        binding.toolWindowRecycler.grid(spanCount).setup {
            addType<ToolItem>(R.layout.recycler_item_tool_window)

            onBind {
                val m = getModel<ToolItem>()
                val binding = getBinding<RecyclerItemToolWindowBinding>()
                binding.root.text = context.getString(m.title)
                binding.root.drawableTop(m.icon)
            }
            onClick(R.id.item_tool) {
                val m = getModel<ToolItem>()
                onClick(m)
            }
        }.models = items
    }

}