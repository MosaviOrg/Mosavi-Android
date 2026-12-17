package io.mosavi.android.base.activity

import android.os.Bundle
import androidx.lifecycle.ViewModel
import androidx.viewbinding.ViewBinding

abstract class BaseVMActivity<VM : ViewModel, Binding : ViewBinding> : BaseActivity<Binding>() {

    val viewModel: VM by lazy { obtainViewModel() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loadData()
    }

    abstract fun obtainViewModel(): VM

    abstract fun loadData()
}
