package io.mosavi.android.base.fragment


import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.graphics.Insets
import androidx.fragment.app.Fragment
import androidx.viewbinding.ViewBinding
import io.mosavi.android.base.widget.LoadingDialog
import com.xiaojinzi.component.Component

abstract class BaseFragment<Binding : ViewBinding> : Fragment() {

    protected val binding: Binding by lazy {
        obtainViewBinding()
    }

    private var mLoadingDialog: LoadingDialog? = null


    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Component.inject(this)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        binding.root.isClickable = true
        if (binding.root.background == null) {
            container?.let {
                binding.root.setBackgroundColor(binding.root.context.getColor(io.mosavi.android.resource.R.color.bg_color_page))
            }
        }
        return binding.root
    }

    abstract fun obtainViewBinding(): Binding

    fun showLoadingDialog() {
        if (mLoadingDialog == null) {
            activity?.let {
                mLoadingDialog = LoadingDialog(it)
            }
        }
        mLoadingDialog?.show()
    }

    fun dismissLoadingDialog() {
        if (mLoadingDialog?.isShowing == true && activity?.isFinishing == false && activity?.isDestroyed == false) {
            mLoadingDialog?.dismiss()
        }
    }

    open fun onEdge(systemBars: Insets) {}

}