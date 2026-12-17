package io.mosavi.android.base.fragment


import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.viewbinding.ViewBinding
import io.mosavi.android.base.ktx.isFragmentActive
import io.mosavi.android.base.util.isLightTheme
import io.mosavi.android.base.widget.LoadingDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.xiaojinzi.component.Component

abstract class BaseBottomSheetFragment<Binding : ViewBinding> : BottomSheetDialogFragment() {

    val binding: Binding by lazy { obtainViewBinding() }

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
                binding.root.setBackgroundColor(binding.root.context.getColor(io.mosavi.android.resource.R.color.bg_color_container))
            }
        }
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        dialog?.window?.run {
            WindowCompat.getInsetsController(this, binding.root).isAppearanceLightNavigationBars =
                binding.root.context.isLightTheme()
            ViewCompat.setOnApplyWindowInsetsListener(this.decorView) { _, insets ->
                insets
            }
        }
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

    fun safeDismiss() {
        if (isFragmentActive() && activity?.isFinishing == false && activity?.isDestroyed == false) {
            dismissAllowingStateLoss()
        }
    }

}