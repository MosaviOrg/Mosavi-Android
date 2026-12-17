package io.mosavi.android.toolkit.camera

import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.Bundle
import androidx.activity.addCallback
import androidx.core.graphics.Insets
import androidx.fragment.app.commitNow
import androidx.navigation.fragment.NavHostFragment
import io.mosavi.android.base.activity.BaseActivity
import io.mosavi.android.toolkit.R
import io.mosavi.android.toolkit.camera.fragments.ImageViewerFragment
import io.mosavi.android.toolkit.camera.fragments.VideoTrimmingFragment
import io.mosavi.android.toolkit.camera.fragments.VideoViewerFragment
import io.mosavi.android.toolkit.databinding.ActivityCaptureBinding

class CaptureActivity : BaseActivity<ActivityCaptureBinding>(),
    ImageViewerFragment.OnPhotoCapturedListener,
    VideoViewerFragment.OnVideoCapturedListener,
    VideoTrimmingFragment.OnVideoTrimmedListener {

    override fun obtainViewBinding(): ActivityCaptureBinding {
        return ActivityCaptureBinding.inflate(layoutInflater)
    }

    @SuppressLint("SourceLockedOrientationActivity")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Fix the screen orientation for this sample to focus on cameraX API
        // rather than UI
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT

        // NavHostFragment is created in code rather than via app:navGraph in the layout: a library module layout referencing
        // a navigation resource makes :toolkit:verifyReleaseResources fail to link (see the comment in that layout).
        // It must be registered before the back callback below -- callbacks are last-in-first-out, so changing the order changes back behavior.
        if (savedInstanceState == null) {
            val navHost = NavHostFragment.create(R.navigation.nav_graph)
            supportFragmentManager.commitNow {
                replace(R.id.fragment_container, navHost)
                // Equivalent to app:defaultNavHost="true" in the layout
                setPrimaryNavigationFragment(navHost)
            }
        }

        onBackPressedDispatcher.addCallback {
            finish()
        }
    }

    override fun onPhotoCaptured(result: CaptureResult.ImageResult) {
        val resultIntent = Intent().apply {
            putExtra("capture_result", result)
        }
        setResult(RESULT_OK, resultIntent)
        finish()
    }

    override fun onVideoCaptured(result: CaptureResult.VideoResult) {
        val resultIntent = Intent().apply {
            putExtra("capture_result", result)
        }
        setResult(RESULT_OK, resultIntent)
        finish()
    }

    override fun onVideoTrimmed(result: CaptureResult.VideoResult) {
        val resultIntent = Intent().apply {
            putExtra("capture_result", result)
        }
        setResult(RESULT_OK, resultIntent)
        finish()
    }

    override fun getEdge(systemBars: Insets): Insets {
        return Insets.of(systemBars.left, 0, systemBars.right, 0)
    }
}