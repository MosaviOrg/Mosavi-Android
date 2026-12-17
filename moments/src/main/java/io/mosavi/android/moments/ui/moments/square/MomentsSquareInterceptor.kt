package io.mosavi.android.moments.ui.moments.square

import io.mosavi.android.base.activity.BaseActivity
import io.mosavi.android.base.manager.RouterCheckInterceptor
import io.mosavi.android.base.widget.LoadingDialog
import io.mosavi.android.moments.manager.RelationshipSyncManager
import com.xiaojinzi.component.anno.InterceptorAnno
import com.xiaojinzi.component.impl.RouterInterceptor
import com.xiaojinzi.component.impl.RouterResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@InterceptorAnno(value = RouterCheckInterceptor.MOMENTS_SQUARE)
class MomentsSquareInterceptor : RouterInterceptor {

    override suspend fun intercept(chain: RouterInterceptor.Chain): RouterResult {
        if (RelationshipSyncManager.isFullSyncUploaded()) {
            return chain.proceed(request = chain.request())
        } else {
            val activity = chain.request().aliveActivity
            var loading: LoadingDialog? = null
            if (activity is BaseActivity<*>) {
                CoroutineScope(Dispatchers.Main).launch {
                    loading = activity.showLoadingDialog()
                }
            }
            RelationshipSyncManager.syncFullRelationship()
            loading?.dismiss()
            return chain.proceed(request = chain.request())
        }
    }

}