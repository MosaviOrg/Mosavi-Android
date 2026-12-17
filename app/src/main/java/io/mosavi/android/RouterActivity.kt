package io.mosavi.android

import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import io.mosavi.android.sdk.util.L

/**
 * Route forwarding, preventing two task stacks from appearing in Recents.
 * URI readability / size checks are handled in [MainActivity.openShare]; this only passes through.
 */
class RouterActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            val mainIntent = Intent(intent).apply {
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
                component = ComponentName(this@RouterActivity, MainActivity::class.java)
            }
            startActivity(mainIntent)
        } catch (e: Exception) {
            L.reportLog("RouterActivity Exception: ${e.message}")
        } finally {
            finish()
        }
    }
}
