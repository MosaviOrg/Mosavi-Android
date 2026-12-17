package io.mosavi.android.base.compose.ext

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState

/** Default click throttle window (milliseconds). */
const val DEFAULT_THROTTLE_MS = 500L

/**
 * Wraps a click callback with time-window throttling: drops the later click if two valid clicks are less than [intervalMs] apart.
 *
 * Works for any click entry point:
 * ```
 * Button(onClick = throttleClick { submit() }) { ... }
 * Modifier.noRippleClickable(onClick = throttleClick { open() })
 * ```
 *
 * Uses the monotonic clock [SystemClock.elapsedRealtime], unaffected by system time changes.
 * Throttle state is remembered with the composable and resets when it leaves composition.
 */
@Composable
fun throttleClick(
    intervalMs: Long = DEFAULT_THROTTLE_MS,
    onClick: () -> Unit,
): () -> Unit {
    val onClickState = rememberUpdatedState(onClick)
    return remember(intervalMs) {
        var last = 0L
        {
            val now = SystemClock.elapsedRealtime()
            if (now - last >= intervalMs) {
                last = now
                onClickState.value()
            }
        }
    }
}
