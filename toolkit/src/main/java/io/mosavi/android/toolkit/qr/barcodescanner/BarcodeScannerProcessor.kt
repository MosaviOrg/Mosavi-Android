/*
 * Copyright 2020 Google LLC. All rights reserved.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package io.mosavi.android.toolkit.qr.barcodescanner

import android.app.Activity
import android.os.SystemClock
import io.mosavi.android.media_preview.util.QrUtils
import io.mosavi.android.sdk.util.L
import io.mosavi.android.toolkit.qr.QRScanActivity
import io.mosavi.android.toolkit.qr.barcodescanner.BarcodeScannerProcessor.Companion.SCAN_DEBOUNCE_MS
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.ZoomSuggestionOptions
import com.google.mlkit.vision.barcode.ZoomSuggestionOptions.ZoomCallback
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage

/** Barcode Detector Demo. */
class BarcodeScannerProcessor(context: QRScanActivity, zoomCallback: ZoomCallback?) :
    VisionProcessorBase<List<Barcode>>(context) {
    val activity by lazy { context }

    private var barcodeScanner: BarcodeScanner = if (zoomCallback != null) {
        val options = BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE)
            .setZoomSuggestionOptions(
                ZoomSuggestionOptions.Builder(zoomCallback).build()
            ).build()
        BarcodeScanning.getClient(options)
    } else {
        BarcodeScanning.getClient()
    }

    override fun stop() {
        super.stop()
        barcodeScanner.close()
    }

    override fun detectInImage(image: InputImage): Task<List<Barcode>> {
        return barcodeScanner.process(image)
    }

    override fun onSuccess(barcodes: List<Barcode>, graphicOverlay: GraphicOverlay) {
        if (barcodes.isEmpty()) {
            L.v(MANUAL_TESTING_LOG, "No barcode has been detected")
        }
        for (i in barcodes.indices) {
            val barcode = barcodes[i]
            graphicOverlay.add(BarcodeGraphic(graphicOverlay, barcode))
            barcodeResult(barcode)
        }
    }

    override fun onFailure(e: Exception) {
        L.e("Barcode detection failed $e")
    }


    private var lastValue: String? = null
    private var lastScanAt: Long = 0L

    private fun barcodeResult(barcode: Barcode?) {
        val value = barcode?.rawValue ?: return
        if (!allowScan(value)) return
        if (activity.isForResult) {
            activity.setResult(
                Activity.RESULT_OK, activity.intent.putExtra(
                    QRScanActivity.RESULT_DATA, value
                )
            )
            activity.onBackPressedDispatcher.onBackPressed()
        } else {
            QrUtils.open(activity, value, finishHostOnOpen = true)
        }
    }

    /**
     * 3s debounce gate: the same result reappearing within 3s of leaving the frame is blocked; different results or timeouts pass.
     * The timestamp is refreshed on every call, so a result that stays in view passes only once, until it has left the frame for more than [SCAN_DEBOUNCE_MS].
     */
    private fun allowScan(value: String): Boolean {
        val now = SystemClock.elapsedRealtime()
        val blocked = value == lastValue && now - lastScanAt < SCAN_DEBOUNCE_MS
        lastValue = value
        lastScanAt = now
        return !blocked
    }

    companion object {
        private const val SCAN_DEBOUNCE_MS = 3000L
    }

}
