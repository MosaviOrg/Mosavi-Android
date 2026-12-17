package io.mosavi.android.home.conversation.vm

import android.os.Environment
import io.mosavi.android.base.vm.BaseVM
import io.mosavi.android.home.util.RecorderHelper
import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.nostr.data.Pubkey
import io.mosavi.android.sdk.nostr.data.utils.Sha256Utils
import io.mosavi.android.sdk.util.L
import io.mosavi.android.sdk.util.toHexString
import java.io.File

class VoiceVM : BaseVM<String>() {

    fun record(pubkey: Pubkey) {
        val file = MossSDK.getContext().getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS)
        val dir = File("${file?.absolutePath}/Record")
        if (!dir.exists()) {
            dir.mkdirs()
        }
        val op = "$pubkey${System.currentTimeMillis()}"
        val p = Sha256Utils.digest(op.toByteArray()).toHexString()
        val path = "${dir}/${p}"
        RecorderHelper.startRecording(path)
    }

    fun stopRecord(): Boolean {
        try {
            RecorderHelper.stopRecording()
            return true
        } catch (e: Exception) {
            L.e(e)
            return false
        }
    }

    fun getFilePath() = RecorderHelper.getFilePath()

}