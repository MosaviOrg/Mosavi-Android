package io.mosavi.android.base.fragment


import android.os.Bundle
import android.view.View
import androidx.lifecycle.ViewModel
import androidx.viewbinding.ViewBinding
import com.xiaojinzi.component.Component

abstract class BaseVMBottomSheetFragment<VM : ViewModel, Binding : ViewBinding> :
    BaseBottomSheetFragment<Binding>() {
    val viewModel: VM by lazy { obtainViewModel() }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        Component.inject(this)
        viewModel
        loadData()
    }

    abstract fun obtainViewModel(): VM

    abstract fun loadData()

}