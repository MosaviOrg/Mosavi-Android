package io.mosavi.android.base.fragment

import androidx.lifecycle.ViewModel
import androidx.viewbinding.ViewBinding

abstract class BaseLazyVMFragment<VM : ViewModel, Binding : ViewBinding> : BaseFragment<Binding>() {
    val viewModel: VM by lazy { obtainViewModel() }

    private var hasLoadedData = false   // Whether data has been loaded

    override fun onResume() {
        super.onResume()
        // Load data when the Fragment is shown in the foreground (only once)
        if (!hasLoadedData) {
            loadData()
            hasLoadedData = true
        }
    }

    abstract fun obtainViewModel(): VM

    /** Lazily loads data, only triggered the first time it becomes visible */
    abstract fun loadData()

}
