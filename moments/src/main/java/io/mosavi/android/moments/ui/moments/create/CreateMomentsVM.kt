package io.mosavi.android.moments.ui.moments.create

import io.mosavi.android.base.vm.BaseVM
import io.mosavi.android.moments.manager.PublishMomentsManager
import io.mosavi.android.moments.util.MomentsDraftManager
import io.mosavi.android.sdk.model.req.CreateMomentsReq

class CreateMomentsVM : BaseVM<Any>() {

    fun publishMomentsPost(post: CreateMomentsReq) {
        MomentsDraftManager.clear()
        PublishMomentsManager.publishMoments(post)
    }

}