package io.mosavi.android.base.ktx

import androidx.activity.ComponentActivity
import androidx.activity.addCallback


fun ComponentActivity.addBackPressedCallback(
    enabled: Boolean = true,
    finishActivity: Boolean = true,
    onBackPressed: () -> Unit = {}
) {
    onBackPressedDispatcher.addCallback(this, enabled) {
        onBackPressed()
        if (finishActivity) {
            finish()
        }
    }
}