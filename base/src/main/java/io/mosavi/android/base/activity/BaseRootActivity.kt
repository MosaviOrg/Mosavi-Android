package io.mosavi.android.base.activity

import android.content.Intent
import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.BaseContextWrappingDelegate
import io.mosavi.android.base.widget.LoadingDialog
import com.xiaojinzi.component.Component

abstract class BaseRootActivity : AppCompatActivity() {

    private var mLoadingDialog: LoadingDialog? = null

    override fun getDelegate() = BaseContextWrappingDelegate(super.getDelegate())

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        Component.inject(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        Component.injectAttrValueFromIntent(this, intent)
    }

    /**
     * Shows the shared loading dialog.
     *
     * Note: tapping outside the dialog **never** dismisses it (to avoid accidentally interrupting loading).
     * @param isCanCancel only controls whether the back key can dismiss the dialog:
     *  - true (default): the user can dismiss it with the back key;
     *  - false: the user cannot dismiss it at all; call [dismissLoadingDialog].
     * @param titleRes string resource id for the loading text; pass null to keep the current text
     *  (the first display uses the layout default; later displays keep the last setting).
     */
    fun showLoadingDialog(
        isCanCancel: Boolean = true,
        @StringRes titleRes: Int? = null,
    ): LoadingDialog? {
        if (mLoadingDialog == null) {
            mLoadingDialog = LoadingDialog(this)
        }
        mLoadingDialog?.setTitleRes(titleRes)
        mLoadingDialog?.setCanceledOnTouchOutside(false)
        mLoadingDialog?.setCancelable(isCanCancel)
        mLoadingDialog?.show()
        return mLoadingDialog
    }

    fun dismissLoadingDialog() {
        if (mLoadingDialog?.isShowing == true) {
            mLoadingDialog?.dismiss()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        dismissLoadingDialog()
    }
}
