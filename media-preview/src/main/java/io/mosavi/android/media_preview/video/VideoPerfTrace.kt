package io.mosavi.android.media_preview.video

import io.mosavi.android.sdk.util.L

/**
 * Video first-frame performance diagnostic logging.
 *
 * All logs are prefixed with `MossVideoPerf`; **logcat filter tag: `MossVideoPerf`**.
 *
 * Usage:
 *   - Call [resetAnchor] before each playback starts; every later [mark] / [markWith] outputs `elapsedMs` (millisecond offset from the anchor)
 *   - `elapsedMs == -1` means the anchor had not been reset when this log fired (usually incomplete debug instrumentation)
 *
 * When multiple videos play at once, the anchor is overwritten by the later playback and elapsedMs gets mixed up -- but first-frame diagnosis usually plays one at a time.
 */
internal object VideoPerfTrace {

    /** logcat filter tag (grep this string to get the full first-frame timeline) */
    const val TAG = "MossVideoPerf"

    @Volatile
    private var anchorNs: Long = 0L

    /** Call once before playback starts, as the zero point for elapsedMs. */
    fun resetAnchor() {
        anchorNs = System.nanoTime()
    }

    /** Mark: event name only. */
    fun mark(event: String) {
        val elapsedMs = elapsedMs()
        L.d { "$TAG event=$event elapsedMs=$elapsedMs" }
    }

    /** Mark: with structured details. `details` should use the `k=v k=v` form. */
    fun markWith(event: String, details: String) {
        val elapsedMs = elapsedMs()
        L.d { "$TAG event=$event elapsedMs=$elapsedMs $details" }
    }

    private fun elapsedMs(): Long {
        val anchor = anchorNs
        return if (anchor == 0L) -1L else (System.nanoTime() - anchor) / 1_000_000
    }
}
