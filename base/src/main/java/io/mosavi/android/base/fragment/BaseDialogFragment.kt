package io.mosavi.android.base.fragment

import android.content.DialogInterface
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.FragmentManager
import androidx.viewbinding.ViewBinding
import io.mosavi.android.base.widget.LoadingDialog
import com.xiaojinzi.component.Component

abstract class BaseDialogFragment<Binding : ViewBinding> : DialogFragment() {

    val binding: Binding by lazy {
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
                binding.root.setBackgroundColor(binding.root.context.getColor(io.mosavi.android.resource.R.color.bg_color_container))
            }
        }
        return binding.root
    }

    abstract fun obtainViewBinding(): Binding

    fun showLoadingDialog(isCanCancel: Boolean = true) {
        if (mLoadingDialog == null) {
            activity?.let {
                mLoadingDialog = LoadingDialog(it)
            }
        }
        mLoadingDialog?.setCanceledOnTouchOutside(isCanCancel)
        mLoadingDialog?.setCancelable(isCanCancel)
        mLoadingDialog?.show()
    }

    fun dismissLoadingDialog() {
        if (mLoadingDialog?.isShowing == true && activity?.isFinishing == false && activity?.isDestroyed == false) {
            mLoadingDialog?.dismiss()
        }
    }

    override fun onDismiss(dialog: DialogInterface) {
        super.onDismiss(dialog)
        dismissLoadingDialog()
    }

    override fun show(manager: FragmentManager, tag: String?) {
        if (!manager.isStateSaved) {
            super.show(manager, tag)
        }
    }

    fun safeDismiss() {
        if (isAdded && activity?.isFinishing == false && activity?.isDestroyed == false) {
            dismissAllowingStateLoss()
        }
    }

}