package io.mosavi.android.base.fragment

import android.os.Bundle
import android.view.View
import androidx.lifecycle.ViewModel
import androidx.viewbinding.ViewBinding

abstract class BaseVMFragment<VM : ViewModel, Binding : ViewBinding> : BaseFragment<Binding>() {

    val viewModel: VM by lazy { obtainViewModel() }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        loadData()
    }

    abstract fun obtainViewModel(): VM

    abstract fun loadData()

}
