package io.mosavi.android.home.spi

import android.net.Uri
import io.mosavi.android.home.conversation.ForwardMessageFragment
import io.mosavi.android.sdk.model.vo.SelectConversationRoom
import io.mosavi.android.service_interface.contact.ForwardMessageService
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.xiaojinzi.component.anno.ServiceAnno

@ServiceAnno(value = [ForwardMessageService::class])
class ForwardMessageServiceImpl : ForwardMessageService {

    override fun getFragment(
        shareText: String?,
        shareUris: ArrayList<Uri>?,
        rooms: ArrayList<SelectConversationRoom>,
        action: String?,
    ): BottomSheetDialogFragment {
        return ForwardMessageFragment.newInstance(
            shareText,
            shareUris,
            rooms,
            action,
        )
    }

}