package io.mosavi.android.media_preview.filetrasnfer

import io.mosavi.android.sdk.util.RemoteConfigUtils

object FileRepository {

    fun getFileMaxSize(): Int {
        return getFileMaxSizeByMB() * 1024 * 1024
    }

    fun getFileMaxSizeByMB(): Int {
        return RemoteConfigUtils.getChatConfig().maxMbOfMsgFile
    }
}
