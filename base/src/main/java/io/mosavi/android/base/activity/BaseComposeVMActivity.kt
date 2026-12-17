package io.mosavi.android.base.activity

import androidx.lifecycle.ViewModel

abstract class BaseComposeVMActivity<VM : ViewModel> : BaseComposeActivity() {

    protected val viewModel: VM by lazy { obtainViewModel() }

    abstract fun obtainViewModel(): VM

}