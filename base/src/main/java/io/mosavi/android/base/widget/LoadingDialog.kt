package io.mosavi.android.base.widget

import android.app.Dialog
import android.content.Context
import android.os.Bundle
import androidx.annotation.StringRes
import io.mosavi.android.base.R

class LoadingDialog(context: Context) :
    Dialog(context, io.mosavi.android.resource.R.style.TransparentDialog) {

    @StringRes
    private var pendingTitleRes: Int? = null
    private var loadingView: LoadingView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.dialog_loading)
        setCanceledOnTouchOutside(false)
        loadingView = findViewById(R.id.loading_view)
        pendingTitleRes?.let { loadingView?.setTitle(it) }
    }

    /**
     * Sets the loading title text.
     *
     * Pass null to keep the current text (the first display uses the layout default; later displays keep the last setting).
     */
    fun setTitleRes(@StringRes titleRes: Int?) {
        pendingTitleRes = titleRes
        titleRes?.let { loadingView?.setTitle(it) }
    }
}
