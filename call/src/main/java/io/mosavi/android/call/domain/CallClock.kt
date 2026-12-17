package io.mosavi.android.call.domain

import io.mosavi.android.sdk.MossSDK
import io.mosavi.android.sdk.util.TimeUtils.TimestampHolder

/**
 * Time conventions for the call flow. All deadline comparisons go through here; call sites don't read the wall clock directly.
 *
 * **The call module doesn't sync the clock itself**: `MossSDK.getTimestamp()` is already corrected by the server interval
 * (see `TimeUtils.saveServerTime`); maintaining another offset would just add another drifting state.
 * Active snapshots (`GET /calls/active`) do not send `serverTime` either.
 *
 * But **the "not synced yet" state must be kept**: the SDK's interval lives only in memory (`MossSDK`'s initial value is 0,
 * filled in by the NTP callback or the first HTTP's TimestampInterceptor), and it may have no value when a push/cold start launches the process,
 * in which case `getTimestamp()` returns the raw device clock. A device clock a few minutes fast (auto sync off, common in production) +
 * judging expiry with it would make an incoming call go straight to missed without ringing, reproducible only on a few devices; so never judge expiry before sync.
 *
 * SDK timestamps are in **seconds**, while API deadlines are always in **milliseconds**, so multiply by 1000 here
 * and only expose milliseconds. Precision is therefore one second, which doesn't matter for deadlines like 45s ringing or 25s joining.
 */
object CallClock {

    /**
     * Corrected current time in milliseconds; **null when not yet synced with the server**.
     *
     * The check uses `TimestampHolder.interval` and the value uses `MossSDK.getTimestamp()`, relying on the invariant that both intervals
     * are always written together (`TimeUtils.saveServerTime` and the app's NTP callback both set both).
     * `MossSDK`'s copy is a `private var` with initial value 0, which can't distinguish "not synced" from "offset is exactly 0", so the
     * nullable one serves as the check. **If only one is ever written in future, this becomes inaccurate**; always write both.
     */
    fun now(): Long? =
        TimestampHolder.interval?.let { MossSDK.getTimestamp() * MILLIS_PER_SECOND }

    /** A null deadline, or no clock sync yet, always counts as "not expired". */
    fun isExpired(deadlineAt: Long?): Boolean {
        val deadline = deadlineAt ?: return false
        val now = now() ?: return false
        return now > deadline
    }

    /**
     * Remaining milliseconds until the deadline, 0 if expired; null when not synced yet, in which case the caller falls back to its own local limit.
     *
     * Callers must count from `SystemClock.elapsedRealtime()` and not read the wall clock again: the user changing the time or a time zone jump
     * would make timers fire early or never.
     */
    fun remaining(deadlineAt: Long): Long? = now()?.let { (deadlineAt - it).coerceAtLeast(0) }
}

private const val MILLIS_PER_SECOND = 1_000L
