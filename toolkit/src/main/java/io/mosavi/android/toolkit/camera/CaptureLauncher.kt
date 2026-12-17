package io.mosavi.android.toolkit.camera

import androidx.activity.result.ActivityResultLauncher

class CaptureLauncher private constructor(
    private val config: CaptureConfig,
    private val launcher: ActivityResultLauncher<CaptureConfig>
) {
    fun launch() {
        launcher.launch(config)
    }

    class Builder(private val launcher: ActivityResultLauncher<CaptureConfig>) {
        private var config: CaptureConfig = CaptureConfig()

        fun config(config: CaptureConfig): Builder {
            this.config = config
            return this
        }

        fun build(): CaptureLauncher {
            return CaptureLauncher(config, launcher)
        }
    }
}