package io.mosavi.android.toolkit.qr.vm

import android.graphics.Bitmap
import io.mosavi.android.base.vm.EmptyBaseVM
import io.mosavi.android.toolkit.qr.util.QrCodeUtils

class QRCodeVM : EmptyBaseVM() {

    fun generateQRCode(text: String, width: Int, height: Int): Bitmap? {
        return QrCodeUtils.generateQRCode(text, width, height)
    }

}