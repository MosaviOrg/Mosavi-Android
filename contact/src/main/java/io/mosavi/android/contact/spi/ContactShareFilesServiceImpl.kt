package io.mosavi.android.contact.spi

import android.net.Uri
import io.mosavi.android.media_preview.util.ShareFilesUploadHelper
import io.mosavi.android.sdk.model.res.FileUploadRes
import io.mosavi.android.service_interface.contact.ContactShareFilesService
import io.mosavi.android.service_interface.contact.ShareFileUploadStateListener
import com.xiaojinzi.component.anno.ServiceAnno

@ServiceAnno(value = [ContactShareFilesService::class])
class ContactShareFilesServiceImpl : ContactShareFilesService {
    private var uploadListeners: ShareFileUploadStateListener? = null

    override fun getShareUris(): MutableMap<Uri, FileUploadRes> {
        return ShareFilesUploadHelper.uploadedFileUrls
    }

    override fun addShareFileUploadStateListener(listener: ShareFileUploadStateListener) {
        uploadListeners = listener
    }

    override fun removeShareFileUploadStateListener() {
        uploadListeners = null
    }

    override fun onUploadCompleted() {
        uploadListeners?.onCompleted()
    }
}