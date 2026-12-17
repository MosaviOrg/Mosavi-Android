package io.mosavi.android.service_interface.contact

import android.net.Uri
import io.mosavi.android.sdk.model.res.FileUploadRes

interface ContactShareFilesService {
    fun getShareUris(): MutableMap<Uri, FileUploadRes>

    fun addShareFileUploadStateListener(listener: ShareFileUploadStateListener)

    fun removeShareFileUploadStateListener()

    fun onUploadCompleted()
}