package io.mosavi.android.moments.util

import android.os.Parcelable
import io.mosavi.android.base.util.AbsDraftManager
import io.mosavi.android.sdk.model.req.CreateMomentsReq
import kotlinx.parcelize.parcelableCreator


object MomentsDraftManager : AbsDraftManager<CreateMomentsReq>() {

    override fun getParcelableCreator(): Parcelable.Creator<CreateMomentsReq> {
        return parcelableCreator<CreateMomentsReq>()
    }

    override fun getDraftKey(): String {
        return "draft_moments"
    }

    fun save(req: CreateMomentsReq?) {
        clear()
        add(req)
    }

    fun getCurrentDraft(): CreateMomentsReq? {
        return getRealDrafts().getOrNull(0)
    }

}