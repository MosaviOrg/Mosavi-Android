package io.mosavi.android.service_interface.contact

import android.net.Uri
import io.mosavi.android.sdk.model.vo.SelectConversationRoom
import com.google.android.material.bottomsheet.BottomSheetDialogFragment

interface ForwardMessageService {

    fun getFragment(
        shareText: String?,
        shareUris: ArrayList<Uri>?,
        rooms: ArrayList<SelectConversationRoom>,
        action: String?,
    ): BottomSheetDialogFragment

}