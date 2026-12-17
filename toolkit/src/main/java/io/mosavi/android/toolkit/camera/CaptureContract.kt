package io.mosavi.android.toolkit.camera

import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.activity.result.contract.ActivityResultContract
import io.mosavi.android.sdk.util.L

class CaptureContract(
    private val onCancelled: (() -> Unit)? = null
) : ActivityResultContract<CaptureConfig, CaptureResult?>() {

    override fun createIntent(context: Context, input: CaptureConfig): Intent {
        return Intent(context, CaptureActivity::class.java).apply {
            putExtra("capture_config", input)
        }
    }

    override fun parseResult(resultCode: Int, intent: Intent?): CaptureResult? {
        L.d("CaptureContract parseResult() resultCode=$resultCode intent=$intent")
        if (resultCode == Activity.RESULT_CANCELED) {
            onCancelled?.invoke()
            return null
        }
        if (resultCode != Activity.RESULT_OK || intent == null) return null
        return intent.getParcelableExtra("capture_result")
    }
}